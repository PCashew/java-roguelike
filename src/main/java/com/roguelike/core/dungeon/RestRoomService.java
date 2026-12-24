package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.shop.ReforgePreview.Pair;
import com.roguelike.core.shop.ShopAndSmithService.MerchantResources;
import com.roguelike.core.strategy.InscriptionSelection;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import com.roguelike.core.weapon.WeaponKind;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** 每局一个实例，在游戏逻辑线程调用。首次进房回蓝由 A 协调 C。 */
public final class RestRoomService {
    public record Meditation(WeaponKind weapon, int slot, ElementType replacement,
                             Pair before, Pair after, Set<ElementType> choices) {
        public Meditation {
            choices = Set.copyOf(choices);
        }

        public boolean canConfirm() {
            return replacement != null && choices.contains(replacement);
        }
    }

    private final DungeonRuntime dungeon;
    private final MerchantResources resources;
    private final IntConsumer addGold;
    private final InscriptionSelection.Slots slots;
    private final StrategyOfferGenerator strategies;
    private final Runnable refresh;
    private RoomRef room;
    private long visit;
    private Meditation quote;
    private boolean busy;
    private boolean finishing;

    public RestRoomService(DungeonRuntime dungeon, MerchantResources resources, IntConsumer addGold,
                           InscriptionSelection.Slots slots, StrategyOfferGenerator strategies, Runnable refresh) {
        this.dungeon = Objects.requireNonNull(dungeon);
        this.resources = Objects.requireNonNull(resources);
        this.addGold = Objects.requireNonNull(addGold);
        this.slots = Objects.requireNonNull(slots);
        this.strategies = Objects.requireNonNull(strategies);
        this.refresh = Objects.requireNonNull(refresh);
        strategies.requireSameRun(dungeon);
        if (!strategies.inscriptions().usesSlots(slots)) throw new IllegalArgumentException("Different slots");
        dungeon.bindRest(() -> finishing);
    }

    public ActionResult open(RoomRef here) {
        if (busy || !dungeon.getCurrentRoomRef().equals(here) || dungeon.getCurrentRoom().type() != RoomType.REST) {
            return reject("当前不是可交互的休息房");
        }
        ActionResult opened = dungeon.onRoomEventOpened(here, RoomEventType.REST);
        if (!opened.success()) return opened;
        quote = null;
        room = here;
        visit = dungeon.getRoomVisitId();
        RoomState state = dungeon.getState(room);
        if (state.rewardGranted() && !state.eventCompleted()) return finish();
        return opened;
    }

    private boolean available() {
        if (room == null || dungeon.getRoomVisitId() != visit || !room.equals(dungeon.getCurrentRoomRef())
            || dungeon.rewardFailure() != null || dungeon.isActCompleted()) return false;
        RoomState state = dungeon.getState(room);
        return state.eventOpened() && !state.completed() && !state.rewardGranted();
    }

    public boolean canChoose() {
        return !busy && available();
    }

    public ActionResult rest() {
        if (!canChoose()) return reject("休息房不可用");
        busy = true;
        try {
            var snapshot = resources.getResourceSnapshot();
            BigDecimal missing = snapshot.maxHp().subtract(snapshot.hp());
            if (missing.signum() == 0) return reject("生命已满");
            BigDecimal amount = snapshot.maxHp().multiply(new BigDecimal("0.40")).min(missing);
            return settle(() -> {
                resources.restoreHp(amount);
                return true;
            }, false);
        } finally {
            busy = false;
        }
    }

    public ActionResult searchSupplies() {
        if (!canChoose()) return reject("休息房不可用");
        busy = true;
        try {
            return settle(() -> {
                addGold.accept(30);
                return true;
            }, false);
        } finally {
            busy = false;
        }
    }

    public void cancelMeditation() {
        if (!busy) quote = null;
    }

    public Meditation previewMeditation(WeaponKind weapon, int slot, ElementType replacement) {
        if (!canChoose()) return null;
        busy = true;
        try {
            quote = null;
            Meditation next = calculate(weapon, slot, replacement);
            if (available()) quote = next;
            return quote;
        } finally {
            busy = false;
        }
    }

    private Meditation calculate(WeaponKind weapon, int slot, ElementType replacement) {
        var flow = strategies.inscriptions();
        if (weapon == null || !flow.readyForBattle() || (slot != 0 && slot != 1)) return null;
        var first = slots.getInscription(weapon, 0);
        var second = slots.getInscription(weapon, 1);
        var owned = strategies.getOwnedSynergies();
        var before = Pair.of(first, second, owned);
        var options = before.alternatives(slot, room.stage() >= 2 && flow.completedSlots() == 4);
        if (options.isEmpty()) return null;
        boolean valid = replacement != null && options.contains(replacement);
        var after = !valid ? before : Pair.of(slot == 0 ? replacement : first,
            slot == 1 ? replacement : second, owned);
        return new Meditation(weapon, slot, replacement, before, after, options);
    }

    public ActionResult confirmMeditation(Meditation preview) {
        if (!canChoose() || preview == null || preview != quote || !preview.canConfirm()) {
            return reject("请重新预览冥想");
        }
        busy = true;
        quote = null;
        try {
            if (!preview.equals(calculate(preview.weapon(), preview.slot(), preview.replacement()))) {
                return reject("刻印或联动已变化");
            }
            return settle(() -> slots.equipInscription(preview.weapon(), preview.slot(), preview.replacement()), true);
        } finally {
            busy = false;
        }
    }

    private ActionResult settle(BooleanSupplier grant, boolean rebuild) {
        if (!available()) return reject("交互已失效");
        quote = null;
        try {
            if (!grant.getAsBoolean()) return reject("刻印写入被拒绝");
            dungeon.recordRestReward(room);
            if (rebuild) refresh.run();
        } catch (RuntimeException | Error failure) {
            dungeon.stopAfterRewardFailure(failure);
            throw failure;
        }
        return finish();
    }

    private ActionResult finish() {
        finishing = true;
        try {
            return dungeon.onRoomEventCompleted(room, RoomEventType.REST);
        } finally {
            finishing = false;
        }
    }

    private static ActionResult reject(String reason) {
        return new ActionResult(false, reason);
    }
}
