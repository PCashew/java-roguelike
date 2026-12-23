package com.roguelike.core.shop;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomEventType;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.shop.MerchantCatalog.Item;
import com.roguelike.core.shop.MerchantCatalog.Kind;
import com.roguelike.core.shop.ShopAndSmithService.GoldAccount;
import com.roguelike.core.shop.ShopAndSmithService.MerchantResources;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** 每局一份。只保存交易及交互状态，不持有真实玩家资源。 */
final class MerchantService {
    private final DungeonRuntime dungeon;
    private final GoldAccount gold;
    private final MerchantCatalog catalog;
    private final MerchantResources resources;
    private final StrategyOfferGenerator strategies;
    private final Map<String, Receipt> receipts = new HashMap<>();
    private final MerchantEncounter encounter;
    private final Map<RoomRef, Item[]> shelves = new HashMap<>();
    private final Map<RoomRef, Map<String, Integer>> sold = new HashMap<>();
    private final Map<Kind, Integer> bag = new EnumMap<>(Kind.class);
    private int failures;
    private RoomRef room;
    private long visit;
    private boolean completedAtOpen;
    private boolean visible;
    private boolean busy;
    private boolean finishing;
    private boolean starting;
    private boolean uncertain;
    private MerchantState state = MerchantState.CLOSED;

    private record Receipt(String itemId, PurchaseState result) {}

    MerchantService(DungeonRuntime dungeon, GoldAccount gold, MerchantCatalog catalog,
                    MerchantResources resources, StrategyOfferGenerator strategies, MerchantEncounter encounter) {
        this.encounter = Objects.requireNonNull(encounter);
        if (!encounter.belongsTo(dungeon)) throw new IllegalArgumentException("Encounter belongs to another run");
        this.dungeon = dungeon;
        this.gold = gold;
        this.catalog = Objects.requireNonNull(catalog);
        this.resources = Objects.requireNonNull(resources);
        this.strategies = Objects.requireNonNull(strategies);
        strategies.requireSameRun(dungeon);
        catalog.verify(strategies);
        dungeon.bindMerchant(encounter::started, () -> finishing, () -> starting);
    }

    boolean blocked() {
        return busy || uncertain;
    }

    private boolean active() {
        return room != null && room.equals(dungeon.getCurrentRoomRef()) && visit == dungeon.getRoomVisitId()
            && !dungeon.isActCompleted() && completedAtOpen == dungeon.getState(room).eventCompleted();
    }

    private void forgetVisit() {
        if (visit != dungeon.getRoomVisitId()) failures = 0;
        room = null;
        visible = false;
        state = MerchantState.CLOSED;
    }

    void left(RoomRef previous) {
        if (!busy && room != null && room.equals(previous) && !active()) forgetVisit();
    }

    MerchantStatus status() {
        if (!busy && !active()) forgetVisit();
        return new MerchantStatus(room, state, failures, encounter.started(), visible, encounter.id());
    }

    ActionResult open(RoomRef here) {
        if (blocked() || !dungeon.getCurrentRoomRef().equals(here)
            || dungeon.getCurrentRoom().type() != RoomType.SHOP) return failure("Not an available shop");
        if (active()) {
            if (state == MerchantState.FIGHTING || state == MerchantState.DEFEATED) return failure("Shop closed");
            visible = true;
            return success();
        }
        forgetVisit();
        RoomEventType type = encounter.started() ? RoomEventType.EMPTY_SHOP : RoomEventType.SHOP;
        long openingVisit = dungeon.getRoomVisitId();
        Item[] generated = null;
        if (type == RoomEventType.SHOP && !shelves.containsKey(here)) {
            busy = true;
            try {
                generated = catalog.generate(strategies);
            } finally {
                busy = false;
            }
            if (openingVisit != dungeon.getRoomVisitId() || !here.equals(dungeon.getCurrentRoomRef())
                || encounter.started()) return failure("Shop changed during generation");
        }
        ActionResult opened = dungeon.onRoomEventOpened(here, type);
        if (opened.success()) {
            if (generated != null) {
                shelves.put(here, generated);
                sold.put(here, new HashMap<>());
            }
            room = here;
            visit = dungeon.getRoomVisitId();
            completedAtOpen = dungeon.getState(room).eventCompleted();
            state = encounter.started() ? MerchantState.CLOSED : MerchantState.TRADING;
            visible = true;
        }
        return opened;
    }

    void close() {
        if (!busy) visible = false;
    }

    ActionResult finish() {
        if (blocked() || !active() || state == MerchantState.AWAITING_CONFIRMATION
            || state == MerchantState.FIGHTING || (state == MerchantState.DEFEATED && !encounter.cleared())) {
            return failure("Merchant interaction cannot finish");
        }
        if (!completedAtOpen) {
            RoomEventType type = state == MerchantState.CLOSED ? RoomEventType.EMPTY_SHOP : RoomEventType.SHOP;
            finishing = true;
            try {
                ActionResult result = dungeon.onRoomEventCompleted(room, type);
                if (!result.success()) return result;
            } finally {
                finishing = false;
            }
        }
        forgetVisit();
        return success();
    }

    PurchaseState buy(String itemId, String requestId, boolean connected) {
        if (requestId == null) return connected ? click(itemId) : PurchaseState.UNAVAILABLE;
        if (requestId.isBlank()) return PurchaseState.UNAVAILABLE;

        // 在任何状态检查或外部回调前占用编号。重入只能读取占位结果，不能覆盖外层订单。
        Receipt previous = receipts.putIfAbsent(requestId, new Receipt(itemId, PurchaseState.UNAVAILABLE));
        if (previous != null) {
            return Objects.equals(previous.itemId(), itemId) ? previous.result() : PurchaseState.UNAVAILABLE;
        }
        PurchaseState result = connected ? click(itemId) : PurchaseState.UNAVAILABLE;
        if (result != PurchaseState.PROMPT_PROVOKE_BOSS) {
            receipts.put(requestId, new Receipt(itemId, result));
        }
        return result;
    }

    private Item find(String id) {
        for (Item item : shelves.get(room)) {
            if (item != null && item.itemId().equals(id)) return item;
        }
        return null;
    }

    boolean matches(MerchantSlot slot) {
        return trading() && room.equals(slot.room()) && visit == slot.visit() && find(slot.item().itemId()) == slot.item();
    }

    private boolean trading() {
        return active() && visible && state == MerchantState.TRADING && !encounter.started();
    }

    List<MerchantSlot> shelf() {
        if (blocked() || !active() || !visible || encounter.started()) return List.of();
        busy = true;
        try {
            int balance = gold.getGold();
            List<MerchantSlot> result = new ArrayList<>();
            for (Item item : shelves.get(room)) {
                int pos = result.size() + 1;
                if (item == null) {
                    result.add(new MerchantSlot(room, visit, pos, null, "", null, 0, "空位"));
                    continue;
                }
                var card = catalog.card(item);
                String name = card != null ? card.name() : item.kind() == Kind.HP ? "红色生命药水" : "蓝色法力药水";
                String reason = "";
                if (!trading()) reason = "暂停交易";
                else if (remaining(item) == 0) reason = "售罄";
                else if (potionCount(item.kind()) >= 2) reason = "背包已满";
                else if (card != null && !strategies.canSell(card)) reason = "策略已达上限或刻印不适用";
                boolean canAttempt = reason.isEmpty();
                if (canAttempt && balance < item.price()) reason = "金币不足";
                result.add(new MerchantSlot(room, visit, pos, item, name, card, remaining(item), reason, canAttempt));
            }
            return active() ? List.copyOf(result) : List.of();
        } finally {
            busy = false;
        }
    }

    private int remaining(Item item) {
        int limit = item.kind() == Kind.STRATEGY ? 1 : 2;
        return limit - sold.get(room).getOrDefault(item.itemId(), 0);
    }

    private boolean available(Item item) {
        return trading() && find(item.itemId()) == item && remaining(item) > 0 && potionCount(item.kind()) < 2;
    }

    private PurchaseState click(String itemId) {
        if (blocked() || !active()) return PurchaseState.UNAVAILABLE;
        if (state == MerchantState.AWAITING_CONFIRMATION) return PurchaseState.AWAITING_CONFIRMATION;
        if (state != MerchantState.TRADING) return PurchaseState.SHOP_CLOSED;
        if (!visible) return PurchaseState.UNAVAILABLE;
        Item item = find(itemId);
        if (item == null) return PurchaseState.INVALID_ITEM;
        if (!available(item)) return PurchaseState.UNAVAILABLE;
        busy = true;
        try {
            PurchaseState result = purchase(item);
            if (result == PurchaseState.SUCCESS) {
                failures = 0;
            } else if (result == PurchaseState.INSUFFICIENT_GOLD) {
                failures++;
                if (failures == 5) {
                    state = MerchantState.AWAITING_CONFIRMATION;
                    result = PurchaseState.PROMPT_PROVOKE_BOSS;
                }
            }
            return result;
        } finally {
            busy = false;
        }
    }

    ActionResult cancelPrompt() {
        if (blocked() || !active() || state != MerchantState.AWAITING_CONFIRMATION) {
            return failure("No pending prompt");
        }
        failures = 0;
        state = MerchantState.TRADING;
        return success();
    }

    ActionResult trigger() {
        if (blocked() || !active() || !visible || state != MerchantState.AWAITING_CONFIRMATION) {
            return failure("No active prompt");
        }
        busy = true;
        try {
            starting = true;
            if (!encounter.start(dungeon, room)) return failure("Boss did not start");
            state = MerchantState.FIGHTING;
            visible = false;
            return success();
        } finally {
            starting = false;
            busy = false;
        }
    }

    MerchantDropBundle defeated(String id, PlayerResourceSnapshot snapshot) {
        MerchantDropBundle cached = encounter.cached(id);
        if (cached != null) return cached;
        if (blocked() || !active() || state != MerchantState.FIGHTING) return null;
        busy = true;
        try {
            MerchantDropBundle drops = encounter.recordDeath(id, snapshot);
            if (drops == null) return null;
            // 先缓存，再请求 A 生成。生成失败只重试实体，不重新结算死亡。
            state = MerchantState.DEFEATED;
            encounter.spawn(id);
            return drops;
        } finally {
            busy = false;
        }
    }

    boolean retryDrops(String id) {
        if (blocked()) return false;
        busy = true;
        try {
            if (!encounter.spawn(id)) return false;
            if (encounter.finishIfReady()) completedAtOpen = true;
            return true;
        } finally {
            busy = false;
        }
    }

    ActionResult cleared(String id) {
        if (blocked() || !active() || state != MerchantState.DEFEATED || !encounter.clear(id)) {
            return failure("Not a defeated encounter awaiting clearance");
        }
        completedAtOpen = true;
        return success();
    }

    StrategyOffer orb(String id) {
        if (blocked() || !encounter.canPickUpOrb(id)) return null;
        busy = true;
        try {
            return strategies.onMerchantStrategyOrbPickedUp(id);
        } finally {
            busy = false;
        }
    }

    private PurchaseState purchase(Item item) {
        StrategyApplication selection = null;
        if (item.kind() == Kind.STRATEGY) {
            selection = strategies.merchantSelection(catalog.card(item));
            if (selection == null) return PurchaseState.UNAVAILABLE;
        }
        int balance = gold.getGold();
        if (!available(item)) return PurchaseState.UNAVAILABLE;
        if (balance < item.price()) return insufficientGold(selection);

        Payment payment = new Payment(item, selection);
        boolean paid;
        boolean called;
        try {
            paid = gold.trySpendGold(item.price(), payment);
            called = payment.closed;
        } finally {
            payment.closed = true;
        }
        if (paid != payment.applied || (!paid && uncertain)) {
            uncertain = true;
            throw new IllegalStateException("Inconsistent merchant payment; stop this run");
        }
        uncertain = false;
        if (paid) {
            if (item.kind() != Kind.STRATEGY) bag.merge(item.kind(), 1, Integer::sum);
            sold.get(room).merge(item.itemId(), 1, Integer::sum);
            return PurchaseState.SUCCESS;
        }
        // A 最终验资时余额可能已变化。回调执行过的失败属于业务拒绝。
        if (!called && gold.getGold() < item.price() && active()) return insufficientGold(selection);
        return PurchaseState.UNAVAILABLE;
    }

    // 验资期间可能已从精英奖励取得最后一份策略，或失去所需刻印。
    private PurchaseState insufficientGold(StrategyApplication selection) {
        if (selection != null && !strategies.isMerchantSelectionEligible(selection)) return PurchaseState.UNAVAILABLE;
        return active() ? PurchaseState.INSUFFICIENT_GOLD : PurchaseState.UNAVAILABLE;
    }

    /** 同步、单次。A 返回后凭证立即失效。 */
    private final class Payment implements BooleanSupplier {
        private final Item item;
        private final StrategyApplication selection;
        private boolean closed;
        private boolean applied;

        Payment(Item item, StrategyApplication selection) {
            this.item = item;
            this.selection = selection;
        }

        @Override
        public boolean getAsBoolean() {
            if (closed) return false;
            closed = true;
            if (gold.getGold() < item.price() || !available(item)) return false;
            if (item.kind() == Kind.STRATEGY) {
                applied = strategies.submitMerchantStrategy(new MerchantCatalog.StrategySale(selection)).success();
            } else {
                // 药水在 A 确认扣款成功后与库存一起结算。
                applied = true;
            }
            uncertain = applied;
            return applied;
        }
    }

    int potionCount(Kind kind) {
        return bag.getOrDefault(kind, 0);
    }

    ActionResult usePotion(Kind kind) {
        if (blocked() || potionCount(kind) == 0) return failure("Potion unavailable");
        busy = true;
        try {
            PlayerResourceSnapshot snapshot = resources.getResourceSnapshot();
            boolean red = kind == Kind.HP;
            BigDecimal max = red ? snapshot.maxHp() : snapshot.maxMana();
            BigDecimal missing = max.subtract(red ? snapshot.hp() : snapshot.mana());
            if (missing.signum() == 0) return failure("Resource full");
            BigDecimal amount = max.multiply(red ? MerchantCatalog.HP_RATE : MerchantCatalog.MANA_RATE).min(missing);
            // void 恢复抛错时写入结果未知，保持锁定，交给 A 停局核对。
            uncertain = true;
            if (red) resources.restoreHp(amount);
            else resources.restoreMana(amount);
            bag.put(kind, potionCount(kind) - 1);
            uncertain = false;
            return success();
        } finally {
            busy = false;
        }
    }

    private static ActionResult success() {
        return new ActionResult(true, "");
    }

    private static ActionResult failure(String reason) {
        return new ActionResult(false, reason);
    }
}
