package com.roguelike.core.dungeon;

import com.roguelike.core.common.*;
import com.roguelike.core.shop.PlayerResourceSnapshot;
import com.roguelike.core.shop.ShopAndSmithService.MerchantResources;
import com.roguelike.core.strategy.*;
import com.roguelike.core.weapon.WeaponKind;
import java.math.BigDecimal;
import java.util.*;
import static com.roguelike.core.common.ElementType.*;
import static com.roguelike.core.weapon.WeaponKind.*;

public final class RestRoomTest implements MerchantResources, InscriptionSelection.Slots {
    private static final RoomRef FIRST = new RoomRef(1, 3);
    private static final RoomRef SECOND = new RoomRef(2, 2);
    private static int checks;
    private final DungeonRuntime dungeon;
    private final StrategyOfferGenerator strategies;
    private final RestRoomService rest;
    private final Map<WeaponKind, ElementType[]> slots = Map.of(SWORD, new ElementType[2], BOW, new ElementType[2]);
    private final Set<RoomRef> manaVisits = new HashSet<>(); // 模拟 A 的本局记录
    private BigDecimal hp = BigDecimal.ZERO;
    private final BigDecimal max = new BigDecimal("10.125");
    private int gold, heals, refills, writes, notices, panels;
    private boolean reject;
    private Runnable callback = () -> {};
    private Runnable refresh = () -> {};

    public static void main(String[] args) throws Exception {
        var graphs = RoomGraph.loadPreset("route-a");
        var generator = new DungeonGenerator();
        DungeonMap map = null;
        for (int seed = 0; seed < 10000; seed++) {
            var candidate = generator.generate(graphs, new Random(seed));
            if (candidate.getRoom(1, 3).type() == RoomType.REST && candidate.getRoom(2, 2).type() == RoomType.REST
                && candidate.getRoom(2, 3).type() == RoomType.SMITH
                && candidate.getRoom(1, 5).type() == RoomType.COMBAT && candidate.getRoom(1, 6).type() == RoomType.COMBAT) {
                map = candidate;
                break;
            }
        }
        Objects.requireNonNull(map);
        new RestRoomTest(map).twoRooms();
        new RestRoomTest(map).capped();
        new RestRoomTest(map).smithBoundary();
        new RestRoomTest(map).credentials(new RestRoomTest(map));
        new RestRoomTest(map).secondary();
        new RestRoomTest(map).completionFailure();
        new RestRoomTest(map).retryFinish();
        for (int mode = 0; mode < 4; mode++) new RestRoomTest(map).exception(mode);
        System.out.println("PASS: rest room, " + checks + " checks.");
    }

    private RestRoomTest(DungeonMap map) {
        dungeon = new DungeonRuntime(map);
        StrategyBatchPreparer unused = cards -> { throw new AssertionError("Unexpected batch"); };
        strategies = new StrategyOfferGenerator(StrategyCatalog.standard(), dungeon, () -> SWORD,
            id -> false, new Random(86), this, unused, unused, () -> {});
        rest = connect();
        choose(0, POISON);
        check(strategies.selectStartingChallenges(strategies.openStartingChallengeOffer().offerId(), Set.of()).success());
        clear();
        check(!rest.open(FIRST).success() && !rest.searchSupplies().success());
        enter(FIRST);
    }

    private RestRoomService connect() {
        return new RestRoomService(dungeon, this, amount -> {
            gold += amount;
            callback.run();
        }, this, strategies, () -> {
            panels++;
            refresh.run();
        });
    }

    private void enter(RoomRef room) {
        check(dungeon.enterRoom(room).success());
        if (dungeon.getCurrentRoom().type() == RoomType.REST && manaVisits.add(room)) refills++;
    }

    private void clear() {
        check(dungeon.onRoomCleared(dungeon.getCurrentRoomRef()).success());
    }

    private void choose(int index, ElementType element) {
        for (var kind : WeaponKind.values()) check(strategies.inscriptions().select(kind, index, element).success());
    }

    private void next() {
        enter(new RoomRef(1, 5));
        clear();
        enter(new RoomRef(1, 6));
        clear();
        check(dungeon.useFinalPortal(dungeon.getCurrentRoomRef()).success());
        for (var kind : WeaponKind.values()) {
            var element = getInscription(kind, 0) == FIRE ? ELECTRIC : FIRE;
            check(strategies.inscriptions().select(kind, 1, element).success());
        }
        clear();
        enter(SECOND);
        check(rest.open(SECOND).success());
    }

    private void reenter() {
        check(!rest.rest().success() && !rest.searchSupplies().success());
        check(!rest.open(dungeon.getCurrentRoomRef()).success());
        check(!dungeon.onRoomEventCompleted(dungeon.getCurrentRoomRef(), RoomEventType.REST).success());
    }

    private void twoRooms() {
        check(refills == 1 && !rest.canChoose());
        check(rest.open(FIRST).success() && rest.open(FIRST).success() && refills == 1);
        try {
            connect();
            throw new AssertionError("Duplicate service");
        } catch (IllegalStateException expected) {
            check(!dungeon.onRoomEventCompleted(FIRST, RoomEventType.REST).success());
        }
        hp = max;
        check(!rest.rest().success() && rest.canChoose() && heals == 0);
        hp = BigDecimal.ZERO;
        callback = this::reenter;
        check(rest.rest().success() && hp.compareTo(new BigDecimal("4.05")) == 0 && heals == 1);
        check(dungeon.getState(FIRST).rewardGranted() && dungeon.getState(FIRST).eventCompleted());
        check(!dungeon.claimRoomReward(FIRST, () -> true).success());
        enter(new RoomRef(1, 1));
        enter(FIRST);
        check(refills == 1 && rest.open(FIRST).success() && !rest.canChoose() && !rest.searchSupplies().success());
        next();
        check(refills == 2 && rest.searchSupplies().success() && gold == 30);
        check(!rest.searchSupplies().success() && !rest.rest().success() && gold == 30);
    }

    private void smithBoundary() {
        check(rest.open(FIRST).success());
        var unused = rest.previewMeditation(SWORD, 0, FIRE);
        rest.cancelMeditation();
        check(rest.searchSupplies().success() && gold == 30);
        next();
        check(rest.searchSupplies().success() && gold == 60);
        enter(new RoomRef(2, 1));
        enter(new RoomRef(2, 3));
        check(dungeon.getCurrentRoom().type() == RoomType.SMITH);
        check(!rest.open(dungeon.getCurrentRoomRef()).success());
        check(rest.previewMeditation(SWORD, 0, ELECTRIC) == null && !rest.confirmMeditation(unused).success()
            && writes == 4 && gold == 60);
    }

    private void capped() {
        check(rest.open(FIRST).success());
        hp = new BigDecimal("10.124");
        check(rest.rest().success() && hp.compareTo(max) == 0);
    }

    private void credentials(RestRoomTest other) {
        check(rest.open(FIRST).success() && other.rest.open(FIRST).success());
        check(rest.previewMeditation(SWORD, 1, FIRE) == null && rest.previewMeditation(BOW, -1, FIRE) == null);
        check(!rest.previewMeditation(SWORD, 0, POISON).canConfirm());
        var old = rest.previewMeditation(BOW, 0, FIRE);
        check(rest.previewMeditation(SWORD, -1, null) == null && !rest.confirmMeditation(old).success());
        old = rest.previewMeditation(BOW, 0, FIRE);
        rest.cancelMeditation();
        check(!rest.confirmMeditation(old).success() && rest.canChoose());
        var first = rest.previewMeditation(BOW, 0, FIRE);
        var latest = rest.previewMeditation(BOW, 0, FIRE);
        var foreign = other.rest.previewMeditation(BOW, 0, FIRE);
        var fake = new RestRoomService.Meditation(BOW, 0, FIRE, latest.before(), latest.after(), latest.choices());
        check(!rest.confirmMeditation(first).success() && !rest.confirmMeditation(foreign).success()
            && !rest.confirmMeditation(fake).success());
        slots.get(BOW)[0] = ELECTRIC;
        check(!rest.confirmMeditation(latest).success() && writes == 2 && gold == 0);
        reject = true;
        check(!rest.confirmMeditation(rest.previewMeditation(BOW, 0, FIRE)).success() && rest.canChoose());
        reject = false;
        var valid = rest.previewMeditation(BOW, 0, FIRE);
        callback = this::reenter;
        check(rest.confirmMeditation(valid).success() && writes == 3 && notices == 3 && panels == 1);
        check(getInscription(BOW, 0) == FIRE && getInscription(SWORD, 0) == POISON && gold == 0);
        enter(new RoomRef(1, 1));
        enter(FIRST);
        check(rest.open(FIRST).success() && !rest.confirmMeditation(valid).success());
        callback = () -> {};
        next();
        check(!rest.confirmMeditation(valid).success() && rest.canChoose());
    }

    private void secondary() {
        check(rest.open(FIRST).success() && rest.searchSupplies().success());
        next();
        check(!rest.previewMeditation(BOW, 1, POISON).canConfirm());
        var preview = rest.previewMeditation(SWORD, 1, ELECTRIC);
        check(preview.after().pending() == SynergyType.POISON_ELECTRIC && preview.choices().size() == 2);
        check(writes == 4 && panels == 0 && gold == 30 && strategies.getOwnedSynergies().isEmpty());
        check(rest.confirmMeditation(preview).success() && gold == 30 && panels == 1 && notices == 5);
        check(strategies.getPendingSynergy(SWORD) == SynergyType.POISON_ELECTRIC
            && strategies.getPendingSynergy(BOW) == SynergyType.POISON_FIRE);
    }

    private void completionFailure() {
        check(rest.open(FIRST).success());
        callback = () -> dungeon.stopAfterRewardFailure(new IllegalStateException("Map unavailable"));
        check(!rest.searchSupplies().success() && gold == 30);
        check(dungeon.getState(FIRST).rewardGranted() && !dungeon.getState(FIRST).eventCompleted());
        check(!rest.searchSupplies().success() && gold == 30);
    }

    private void retryFinish() {
        check(rest.open(FIRST).success());
        dungeon.recordRestReward(FIRST); // 模拟写入已成功但地图事件尚未完成
        check(!rest.canChoose() && !rest.searchSupplies().success());
        check(rest.open(FIRST).success() && dungeon.getState(FIRST).eventCompleted() && gold == 0);
    }

    private void exception(int mode) {
        check(rest.open(FIRST).success());
        var error = new IllegalStateException("External write");
        Runnable fail = () -> { throw error; };
        if (mode == 3) refresh = fail;
        else callback = fail;
        var preview = rest.previewMeditation(SWORD, 0, FIRE);
        try {
            if (mode == 0) rest.rest();
            else if (mode == 1) rest.searchSupplies();
            else rest.confirmMeditation(preview);
            throw new AssertionError("Expected failure");
        } catch (IllegalStateException actual) {
            check(actual == error && dungeon.rewardFailure() == error && dungeon.isDoorsLocked());
            check(!rest.canChoose() && !rest.confirmMeditation(preview).success() && !rest.searchSupplies().success());
            check(writes == (mode >= 2 ? 3 : 2) && panels == (mode == 3 ? 1 : 0));
            check(dungeon.getState(FIRST).rewardGranted() == (mode == 3));
        }
    }

    @Override public ElementType getInscription(WeaponKind kind, int slot) {
        return slots.get(kind)[slot];
    }

    @Override public boolean equipInscription(WeaponKind kind, int slot, ElementType element) {
        if (reject) return false;
        slots.get(kind)[slot] = element;
        writes++;
        strategies.onInscriptionsChanged(kind);
        notices++;
        callback.run();
        return true;
    }

    @Override public PlayerResourceSnapshot getResourceSnapshot() {
        return new PlayerResourceSnapshot(hp, max, BigDecimal.ZERO, BigDecimal.TEN);
    }

    @Override public void restoreHp(BigDecimal amount) {
        hp = hp.add(amount);
        heals++;
        callback.run();
    }

    @Override public void restoreMana(BigDecimal amount) {
        throw new AssertionError("Mana is coordinated by A");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Rest check " + checks);
        checks++;
    }
}
