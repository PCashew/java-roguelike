package com.roguelike.core.shop;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.strategy.InscriptionSelection;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomEventType;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponKind;
import com.roguelike.core.weapon.WeaponPanel;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** 每局在同一逻辑线程使用一份。D 不保存金币余额、真实武器或面板缓存。 */
public final class ShopAndSmithService implements IShopAndSmithService {
    public interface GoldAccount {
        int getGold();

        /** A 先验余额，足够才同步调用一次。仅回调成功后一次扣费并返回 true。 */
        boolean trySpendGold(int amount, BooleanSupplier commitAction);
    }

    public interface WeaponUpgrades {
        int getUpgradeCount(WeaponKind kind, String optionId);

        WeaponPanel getWeaponPanel(WeaponKind kind);

        /** C 只读校验整单并提供四维预览。 */
        UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests);

        /** C 再次校验并一次写入，返回 false 时武器必须完全不变。 */
        boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests);
    }

    public interface MerchantResources {
        PlayerResourceSnapshot getResourceSnapshot();
        void restoreHp(BigDecimal amount);
        void restoreMana(BigDecimal amount);
    }

    private static final int REFORGE_COST = 20;
    private final InscriptionSelection.Slots slots;
    private final StrategyOfferGenerator strategies;
    private ReforgePreview quote;
    private final MerchantService merchant;
    private final DungeonRuntime dungeon;
    private final UpgradeCatalog catalog;
    private final GoldAccount gold;
    private final WeaponUpgrades weapons;
    private final Runnable rebuildBakedStats;

    private RoomRef room;
    private long visitAtOpen;
    private boolean completedAtOpen;
    private WeaponKind target;
    private List<UpgradeRequest> cart = List.of();
    private boolean busy;
    private boolean outcomeUnknown;

    public ShopAndSmithService(DungeonRuntime dungeon, UpgradeCatalog catalog, GoldAccount gold,
                               WeaponUpgrades weapons, Runnable rebuildBakedStats) {
        this(dungeon, catalog, gold, weapons, rebuildBakedStats, null, null, null, null);
    }

    public ShopAndSmithService(DungeonRuntime dungeon, UpgradeCatalog catalog, GoldAccount gold,
                               WeaponUpgrades weapons, Runnable rebuildBakedStats, MerchantCatalog items,
                               MerchantResources resources, StrategyOfferGenerator strategies,
                               MerchantEncounter encounter) {
        this(dungeon, catalog, gold, weapons, rebuildBakedStats, items, resources, strategies, encounter, null);
    }

    public ShopAndSmithService(DungeonRuntime dungeon, UpgradeCatalog catalog, GoldAccount gold,
                               WeaponUpgrades weapons, Runnable rebuildBakedStats, MerchantCatalog items,
                               MerchantResources resources, StrategyOfferGenerator strategies,
                               MerchantEncounter encounter, InscriptionSelection.Slots slots) {
        if (slots != null) {
            strategies.requireSameRun(dungeon);
            if (!strategies.inscriptions().usesSlots(slots)) throw new IllegalArgumentException("Different slots");
        }
        this.slots = slots;
        this.strategies = strategies;
        merchant = items == null ? null : new MerchantService(dungeon, gold, items, resources, strategies, encounter);
        this.dungeon = Objects.requireNonNull(dungeon);
        this.catalog = Objects.requireNonNull(catalog);
        this.gold = Objects.requireNonNull(gold);
        this.weapons = Objects.requireNonNull(weapons);
        this.rebuildBakedStats = Objects.requireNonNull(rebuildBakedStats);
    }

    private boolean active() {
        // 同一房间离开再返回属于新的访问，旧购物车和付款回调均失效。
        return room != null && room.equals(dungeon.getCurrentRoomRef()) && !dungeon.isActCompleted()
            && dungeon.getRoomVisitId() == visitAtOpen
            && dungeon.getState(room).eventCompleted() == completedAtOpen;
    }

    private boolean available() {
        return active() && !busy && !outcomeUnknown && (merchant == null || !merchant.blocked());
    }

    @Override
    public ActionResult openBlacksmith(WeaponKind targetWeapon) {
        if (busy || outcomeUnknown || (merchant != null && merchant.blocked())
            || targetWeapon == null || dungeon.getCurrentRoom().type() != RoomType.SMITH) {
            return failure("Blacksmith unavailable");
        }
        if (active()) {
            return target == targetWeapon ? success() : failure("Finish the current interaction first");
        }
        RoomRef here = dungeon.getCurrentRoomRef();
        long visit = dungeon.getRoomVisitId();
        busy = true;
        try {
            if (weapons.getWeaponPanel(targetWeapon) == null) {
                return failure("Weapon unavailable");
            }
            if (dungeon.getRoomVisitId() != visit) return failure("Blacksmith room changed");
            ActionResult opened = dungeon.onRoomEventOpened(here, RoomEventType.SMITH);
            if (opened.success()) {
                room = here;
                visitAtOpen = visit;
                completedAtOpen = dungeon.getState(here).eventCompleted();
                quote = null;
                target = targetWeapon;
                cart = List.of();
            }
            return opened;
        } finally {
            busy = false;
        }
    }

    @Override
    public List<UpgradeRequest> getCartItems() {
        return active() ? cart : List.of();
    }

    @Override
    public int getGold() {
        return gold.getGold();
    }

    @Override
    public int getCartTotalCost() {
        return active() ? catalog.totalCost(target, cart) : 0;
    }

    @Override
    public ActionResult previewAddUpgrade(String id) {
        return previewAddUpgrade(id, 1);
    }

    public ActionResult previewAddUpgrade(String id, int quantity) {
        return changeQuantity(id, quantity, true);
    }

    @Override
    public ActionResult previewRemoveUpgrade(String id) {
        return previewRemoveUpgrade(id, 1);
    }

    public ActionResult previewRemoveUpgrade(String id, int quantity) {
        return changeQuantity(id, quantity, false);
    }

    private ActionResult changeQuantity(String id, int quantity, boolean add) {
        if (!available() || id == null || id.isBlank() || quantity <= 0) {
            return failure("Invalid cart operation");
        }
        // 在副本上校验，溢出、商品不符或 C 拒绝时保留原购物车。
        List<UpgradeRequest> next = new ArrayList<>(cart);
        int index = 0;
        while (index < next.size() && !next.get(index).optionId().equals(id)) {
            index++;
        }
        int current = index < next.size() ? next.get(index).quantity() : 0;
        if (!add && quantity > current) {
            return failure("Quantity cannot be negative");
        }
        List<UpgradeRequest> proposed;
        try {
            int count = add ? Math.addExact(current, quantity) : current - quantity;
            if (count == 0) {
                next.remove(index);
            } else if (index == next.size()) {
                next.add(new UpgradeRequest(id, count));
            } else {
                next.set(index, new UpgradeRequest(id, count));
            }
            proposed = List.copyOf(next);
            catalog.totalCost(target, proposed);
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return failure(invalid.getMessage());
        }

        busy = true;
        try {
            if (!proposed.isEmpty()) {
                // 减购可以分步修复超限订单。恢复限额后仍须通过 C 的整单校验。
                if (withinLimits(proposed)) {
                    UpgradePreview preview = previewByWeapon(proposed);
                    if (!preview.valid()) return failure(preview.reason());
                } else if (add) {
                    return failure("强化次数超限");
                }
            }
            if (!active()) return failure("Blacksmith interaction ended");
            quote = null;
            cart = proposed;
            return success();
        } finally {
            busy = false;
        }
    }

    @Override
    public List<UpgradeCatalog.Entry> getUpgradeOptions() {
        if (!available()) return List.of();
        busy = true;
        try {
            List<UpgradeCatalog.Entry> entries = new ArrayList<>();
            for (var option : catalog.optionsFor(target)) {
                int owned = weapons.getUpgradeCount(target, option.optionId());
                int selected = 0;
                for (var line : cart) {
                    if (line.optionId().equals(option.optionId())) selected = line.quantity();
                }
                int left = owned < 0 || owned >= option.limit() ? 0 : Math.max(0, option.limit() - owned - selected);
                String reason = "";
                if (owned < 0 || owned > option.limit()) reason = "强化次数异常";
                else if (owned == option.limit()) reason = option.limit() == 1 ? "已改装" : "已满级";
                else if (left == 0) reason = "购物车已达上限";
                entries.add(new UpgradeCatalog.Entry(option, owned, selected, left, reason));
            }
            return active() ? List.copyOf(entries) : List.of();
        } finally {
            busy = false;
        }
    }

    private boolean withinLimits(List<UpgradeRequest> requests) {
        var seen = new java.util.HashSet<String>();
        for (var request : requests) {
            String id = request.optionId();
            var option = catalog.find(id);
            if (!seen.add(id) || option == null || !option.supports(target) || request.quantity() <= 0) return false;
            int count = weapons.getUpgradeCount(target, id);
            if (count < 0 || request.quantity() > option.limit() - count) return false;
        }
        return true;
    }

    private UpgradePreview preview(List<UpgradeRequest> requests) {
        if (!withinLimits(requests)) return new UpgradePreview(false, "强化次数超限", null, null);
        return previewByWeapon(requests);
    }

    private UpgradePreview previewByWeapon(List<UpgradeRequest> requests) {
        UpgradePreview result = weapons.previewUpgrades(target, requests);
        if (result == null || (result.valid() && (result.before() == null || result.after() == null))) {
            return new UpgradePreview(false, "Incomplete weapon preview", null, null);
        }
        return result;
    }

    /** 未打开、忙碌或交易结果不明时没有可用预览。每次查询都读取最新状态。 */
    @Override
    public SmithPreview getBlacksmithPreview() {
        if (!available()) return null;
        busy = true;
        try {
            if (cart.isEmpty()) {
                WeaponPanel panel = weapons.getWeaponPanel(target);
                if (!active()) return null;
                UpgradePreview empty = new UpgradePreview(panel != null, panel == null ? "Weapon unavailable" : "",
                    panel, panel);
                return new SmithPreview(target, empty, 0, false, "Empty cart");
            }
            int total = getCartTotalCost();
            UpgradePreview result = preview(cart);
            if (!active()) return null;
            boolean affordable = getGold() >= total;
            if (!active()) return null;
            String reason = !result.valid() ? result.reason() : affordable ? "" : "Insufficient gold";
            return new SmithPreview(target, result, total, result.valid() && affordable, reason);
        } finally {
            busy = false;
        }
    }

    @Override
    public ActionResult commitBlacksmithCart() {
        if (!available() || cart.isEmpty()) return failure("No available order");
        return dungeon.duringSmithCommit(this::commitOrder);
    }

    private ActionResult commitOrder() {
        busy = true;
        try {
            List<UpgradeRequest> order = cart;
            int total = catalog.totalCost(target, order);
            UpgradePreview result = preview(order);
            if (!result.valid()) return failure(result.reason());
            if (!active()) return failure("Blacksmith room changed");

            return pay(total, new Payment(order, null));
        } finally {
            busy = false;
        }
    }

    @Override
    public void cancelReforge() {
        if (!busy) quote = null;
    }

    @Override
    public ReforgePreview previewReforge(int slot, ElementType replacement) {
        if (!available() || slots == null) return null;
        busy = true;
        try {
            quote = null;
            var preview = calculateReforge(slot, replacement);
            if (!active()) return null;
            quote = preview;
            return preview;
        } finally {
            busy = false;
        }
    }

    private ReforgePreview calculateReforge(int slot, ElementType replacement) {
        var flow = strategies.inscriptions();
        int balance = gold.getGold();
        var primary = slots.getInscription(target, 0);
        var secondary = slots.getInscription(target, 1);
        var owned = strategies.getOwnedSynergies();
        var before = ReforgePreview.Pair.of(primary, secondary, owned);
        boolean unlocked = room.stage() >= 2 && flow.completedSlots() == 4;
        var choices = before.alternatives(slot, unlocked);
        boolean legal = replacement != null && choices.contains(replacement);
        var after = !legal ? before : ReforgePreview.Pair.of(slot == 0 ? replacement : primary,
            slot == 1 ? replacement : secondary, owned);
        String reason = "";
        if (!cart.isEmpty()) reason = "请先结算或清空购物车";
        else if (!flow.readyForBattle() || choices.isEmpty()) reason = "槽位未解锁或为空";
        else if (!legal) reason = "请选择不同的新属性";
        else if (balance < REFORGE_COST) reason = "金币不足";
        return new ReforgePreview(target, slot, replacement, before, after, choices, REFORGE_COST, balance, reason);
    }

    private boolean stillValid(ReforgePreview preview) {
        if (!active() || target != preview.target() || !cart.isEmpty()) return false;
        var current = calculateReforge(preview.slot(), preview.replacement());
        return active() && current.canCommit() && current.before().equals(preview.before())
            && current.after().equals(preview.after());
    }

    @Override
    public ActionResult confirmReforge(ReforgePreview preview) {
        if (!available() || preview == null || preview != quote || !preview.canCommit()) {
            return failure("请重新预览重铸");
        }
        return dungeon.duringSmithCommit(() -> {
            busy = true;
            quote = null;
            try {
                if (!stillValid(preview)) return failure("重铸条件已变化，请重新预览");
                return pay(REFORGE_COST, new Payment(List.of(), preview));
            } finally {
                busy = false;
            }
        });
    }

    private ActionResult pay(int total, Payment payment) {
        boolean paid;
        try {
            paid = gold.trySpendGold(total, payment);
        } finally {
            payment.closed = true;
        }
        if (paid != payment.applied || (outcomeUnknown && !paid)) {
            outcomeUnknown = true;
            throw new IllegalStateException("Inconsistent payment and weapon result; stop this transaction");
        }
        if (!paid) return failure("Payment or upgrade rejected");

        // 到此 A、C 已经成功。先消费本单，再刷新，绝不把刷新失败变成可重试的订单。
        cart = List.of();
        outcomeUnknown = false;
        try {
            rebuildBakedStats.run();
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Order committed; stat refresh failed", failure);
        }
        return success();
    }

    /** 仅供本次同步扣费使用，重复及延迟回调不再执行 C。 */
    private final class Payment implements BooleanSupplier {
        private final List<UpgradeRequest> order;
        private final ReforgePreview reforge;
        private boolean closed;
        private boolean applied;

        Payment(List<UpgradeRequest> order, ReforgePreview reforge) {
            this.reforge = reforge;
            this.order = order;
        }

        @Override
        public boolean getAsBoolean() {
            if (closed) return false;
            closed = true;
            if (reforge != null) {
                if (!stillValid(reforge)) return false;
            } else if (!active() || !withinLimits(order) || !active()) {
                return false;
            }
            // C 抛异常或 C 成功后 A 抛异常时无法推断真实状态，禁止自动重试。
            outcomeUnknown = true;
            applied = reforge == null ? weapons.applyUpgrades(target, order)
                : slots.equipInscription(target, reforge.slot(), reforge.replacement());
            outcomeUnknown = applied;
            return applied;
        }
    }

    /** 清空未提交的选择，仍停留在铁匠交互中。 */
    @Override
    public void cancelBlacksmithCart() {
        if (available()) cart = List.of();
    }

    @Override
    public ActionResult finishBlacksmith() {
        if (!available()) return failure("Cannot finish blacksmith interaction");
        if (!completedAtOpen) {
            ActionResult ended = dungeon.onRoomEventCompleted(room, RoomEventType.SMITH);
            if (!ended.success()) return ended;
        }
        cart = List.of();
        room = null;
        target = null;
        return success();
    }

    private boolean merchantConnected() {
        return merchant != null && !busy && !outcomeUnknown;
    }

    @Override
    public ActionResult openMerchant(RoomRef room) {
        return merchantConnected() ? merchant.open(room) : failure("Merchant unavailable");
    }

    @Override
    public int getPotionCount(MerchantCatalog.Kind kind) {
        return merchant == null ? 0 : merchant.potionCount(kind);
    }

    @Override
    public ActionResult usePotion(MerchantCatalog.Kind kind) {
        return merchantConnected() ? merchant.usePotion(kind) : failure("Potion unavailable");
    }

    @Override
    public List<MerchantSlot> getMerchantShelf() {
        return merchantConnected() ? merchant.shelf() : List.of();
    }

    @Override
    public MerchantStatus getMerchantStatus() {
        return merchant == null ? new MerchantStatus(null, MerchantState.CLOSED, 0, false, false, null)
            : merchant.status();
    }

    @Override
    public PurchaseState tryBuyMerchantItem(String itemId) {
        return merchantConnected() ? merchant.buy(itemId, null, true) : PurchaseState.UNAVAILABLE;
    }

    @Override
    public PurchaseState tryBuyMerchantItem(String itemId, String requestId) {
        return merchant != null && requestId != null
            ? merchant.buy(itemId, requestId, merchantConnected()) : PurchaseState.UNAVAILABLE;
    }

    @Override
    public PurchaseState buyMerchantSlot(MerchantSlot slot, String requestId) {
        if (merchant == null || requestId == null || slot == null || slot.item() == null) return PurchaseState.UNAVAILABLE;
        return merchant.buy(slot.item().itemId(), requestId, merchantConnected() && merchant.matches(slot));
    }

    @Override
    public void closeMerchant() {
        if (merchantConnected()) merchant.close();
    }

    @Override
    public ActionResult finishMerchant() {
        return merchantConnected() ? merchant.finish() : failure("Merchant unavailable");
    }

    @Override
    public void onMerchantRoomLeft(RoomRef room) {
        if (merchantConnected()) merchant.left(room);
    }

    @Override
    public ActionResult triggerMerchantBossFight() {
        return merchantConnected() ? merchant.trigger() : failure("Merchant unavailable");
    }

    @Override
    public ActionResult cancelMerchantBossPrompt() {
        return merchantConnected() ? merchant.cancelPrompt() : failure("Merchant unavailable");
    }

    @Override
    public MerchantDropBundle onMerchantBossDefeated(String encounterId, PlayerResourceSnapshot snapshot) {
        return merchantConnected() ? merchant.defeated(encounterId, snapshot) : null;
    }

    @Override
    public boolean retryMerchantDrops(String encounterId) {
        return merchantConnected() && merchant.retryDrops(encounterId);
    }

    @Override
    public ActionResult onMerchantBattleCleared(String encounterId) {
        return merchantConnected() ? merchant.cleared(encounterId) : failure("Merchant unavailable");
    }

    @Override
    public StrategyOffer onMerchantStrategyOrbPickedUp(String encounterId) {
        return merchantConnected() ? merchant.orb(encounterId) : null;
    }

    private static ActionResult success() {
        return new ActionResult(true, "");
    }

    private static ActionResult failure(String reason) {
        return new ActionResult(false, reason);
    }
}
