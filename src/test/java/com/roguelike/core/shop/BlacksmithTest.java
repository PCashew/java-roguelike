package com.roguelike.core.shop;

import static com.roguelike.core.weapon.WeaponKind.BOW;
import static com.roguelike.core.weapon.WeaponKind.SWORD;

import com.roguelike.core.common.RoomType;
import com.roguelike.core.dungeon.DungeonGenerator;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomEventType;
import com.roguelike.core.dungeon.RoomGraph;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.shop.UpgradeCatalog.Option;
import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponKind;
import com.roguelike.core.weapon.WeaponPanel;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/** 虚拟商品、数值和 A/B/C 替身仅用于验证接口，均不进入游戏。 */
public final class BlacksmithTest {
    private static final RoomRef ENTRY = new RoomRef(1, 1);
    private static final RoomRef SMITH = new RoomRef(1, 2);
    private static final WeaponPanel INITIAL = new WeaponPanel(10, 1.0, 0.1, 2.0);
    private static final UpgradeCatalog CATALOG = new UpgradeCatalog(List.of(
        new Option("power", 7, null), new Option("speed", 4, SWORD), new Option("bow", 3, BOW),
        new Option("unit", 1, null), new Option("large", Integer.MAX_VALUE, null)));
    private static int checks;

    private final List<String> events = new ArrayList<>();
    private final DungeonRuntime dungeon;
    private final Account account = new Account();
    private final Weapons weapons = new Weapons();
    private final ShopAndSmithService shop;
    private Runnable refresh = () -> {};
    private int refreshes;

    private BlacksmithTest(DungeonMap map) {
        dungeon = new DungeonRuntime(map);
        shop = new ShopAndSmithService(dungeon, CATALOG, account, weapons, () -> {
            events.add("B");
            refreshes++;
            refresh.run();
        });
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length == 0 ? "." : args[0]);
        List<RoomGraph> graphs = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            graphs.add(RoomGraph.load(root.resolve("src/test/resources/dungeon/preview/stage-" + i + ".properties")));
        }
        DungeonGenerator generator = new DungeonGenerator();
        DungeonMap map = null;
        for (int seed = 0; seed < 100; seed++) {
            map = generator.generate(graphs, new Random(seed));
            if (map.getRoom(1, 2).type() == RoomType.SMITH) break;
        }
        check(map.getRoom(1, 2).type() == RoomType.SMITH, "Missing test smith");
        StandardSmithTest.run();
        new BlacksmithTest(map).testInteraction();
        new BlacksmithTest(map).testCart();
        new BlacksmithTest(map).testInvalidAndOverflow();
        new BlacksmithTest(map).testSuccess();
        new BlacksmithTest(map).testRetry();
        new BlacksmithTest(map).testReentry();
        new BlacksmithTest(map).testRefreshFailure();
        new BlacksmithTest(map).testEarlyExceptions();
        new BlacksmithTest(map).testUnknownOutcome(true);
        new BlacksmithTest(map).testUnknownOutcome(false);
        new BlacksmithTest(map).testInconsistentResult();
        new BlacksmithTest(map).testMissingCallback();
        new BlacksmithTest(map).testStaleEvent();
        new BlacksmithTest(map).testReturnInvalidatesCart();
        new BlacksmithTest(map).testReturnBeforePayment();
        new BlacksmithTest(map).testReturnDuringOpen();
        new BlacksmithTest(map).testExpiredEmptyPreview();
        new BlacksmithTest(map).testExpiredOrderPreview();
        new BlacksmithTest(map).testVisitChangeDuringBalanceQuery();
        System.out.println("PASS: blacksmith cart and transactions, " + checks + " checks.");
    }

    private void open() {
        check(dungeon.onRoomCleared(ENTRY).success() && dungeon.enterRoom(SMITH).success(), "Room setup");
        check(shop.openBlacksmith(SWORD).success(), "Open smith");
    }

    private void order() {
        open();
        check(shop.previewAddUpgrade("power", 2).success() && shop.previewAddUpgrade("speed").success(), "Order");
        check(shop.getCartTotalCost() == 18, "Total");
        events.clear();
    }

    private void testInteraction() {
        check(!shop.openBlacksmith(SWORD).success() && !shop.finishBlacksmith().success(), "Wrong room");
        check(shop.getBlacksmithPreview() == null && !shop.previewAddUpgrade("power").success(), "Closed");
        open();
        check(dungeon.getState(SMITH).eventOpened() && dungeon.getState(SMITH).eventType() == RoomEventType.SMITH,
            "Missing smith event");
        check(!dungeon.getState(SMITH).completed() && !dungeon.enterRoom(ENTRY).success(), "Opened completed room");
        check(!shop.commitBlacksmithCart().success() && !shop.getBlacksmithPreview().canCommit(), "Empty commit");
        check(shop.finishBlacksmith().success() && !shop.finishBlacksmith().success(), "Finish without purchase");
        check(dungeon.getState(SMITH).eventCompleted() && dungeon.getState(SMITH).completed(), "Completion");
        check(account.calls == 0 && weapons.calls == 0 && refreshes == 0, "Charged for leaving");
        check(dungeon.enterRoom(ENTRY).success() && dungeon.enterRoom(SMITH).success(), "Return");
        check(shop.openBlacksmith(BOW).success() && shop.previewAddUpgrade("bow").success(), "Revisit");
        check(dungeon.getState(SMITH).completed(), "Revisit reset room");
        check(dungeon.enterRoom(ENTRY).success() && !shop.commitBlacksmithCart().success(), "Stale interaction");
        check(shop.getCartItems().isEmpty() && shop.getBlacksmithPreview() == null, "Exposed stale cart");
    }

    private void testCart() {
        order();
        List<UpgradeRequest> original = shop.getCartItems();
        check(original.equals(List.of(new UpgradeRequest("power", 2), new UpgradeRequest("speed", 1))), "Snapshot");
        expect(UnsupportedOperationException.class, original::clear);
        check(shop.previewRemoveUpgrade("power").success() && shop.getCartTotalCost() == 11, "Remove one");
        check(original.getFirst().quantity() == 2, "Old snapshot changed");
        check(shop.previewRemoveUpgrade("speed").success() && shop.getCartItems().size() == 1, "Remove last");
        check(shop.previewAddUpgrade("power").success() && shop.getCartTotalCost() == 14, "Combine");
        check(shop.previewRemoveUpgrade("power", 2).success() && shop.getCartItems().isEmpty(), "Remove two");
        check(shop.previewAddUpgrade("speed").success(), "Add after removing");
        shop.cancelBlacksmithCart();
        SmithPreview empty = shop.getBlacksmithPreview();
        check(empty.totalCost() == 0 && empty.weaponPreview().after().equals(INITIAL), "Stale preview");
        check(!shop.commitBlacksmithCart().success() && !dungeon.getState(SMITH).completed(), "Cancel completed");
        check(shop.previewAddUpgrade("speed").success() && shop.finishBlacksmith().success(), "Discard and leave");
        check(shop.getCartItems().isEmpty() && account.calls == 0 && weapons.calls == 0, "Cancel debited");
    }

    private void testInvalidAndOverflow() {
        Option option = new Option("x", 1, null);
        expect(IllegalArgumentException.class, () -> new UpgradeCatalog(List.of(option, option)));
        expect(IllegalArgumentException.class, () -> new Option("", 0, null));
        expect(IllegalArgumentException.class, () -> new Option("x", -1, null));
        expect(IllegalArgumentException.class, () -> new UpgradeRequest("x", 0));
        expect(UnsupportedOperationException.class, () -> CATALOG.optionsFor(BOW).clear());
        check(CATALOG.optionsFor(BOW).stream().noneMatch(o -> o.optionId().equals("speed")), "Wrong catalog");
        open();
        check(!shop.openBlacksmith(null).success(), "Missing target");
        for (String id : new String[] { null, "", " ", "unknown", "bow" }) {
            check(!shop.previewAddUpgrade(id).success() && !shop.previewRemoveUpgrade(id).success(), "Invalid ID");
        }
        for (int quantity : new int[] {0, -1, Integer.MIN_VALUE}) {
            check(!shop.previewAddUpgrade("power", quantity).success()
                && !shop.previewRemoveUpgrade("power", quantity).success(), "Invalid quantity");
        }
        check(!shop.previewRemoveUpgrade("power").success(), "Missing item");
        check(!shop.previewAddUpgrade("large", 2).success(), "Multiply overflow");
        check(shop.previewAddUpgrade("unit", Integer.MAX_VALUE).success(), "Maximum valid quantity");
        check(!shop.previewAddUpgrade("unit").success(), "Quantity overflow");
        check(!shop.previewAddUpgrade("power").success(), "Total overflow");
        check(shop.getCartTotalCost() == Integer.MAX_VALUE && shop.getCartItems().size() == 1, "Overflow mutated");
        shop.cancelBlacksmithCart();
        weapons.rejectPreview = true;
        check(!shop.previewAddUpgrade("power").success() && shop.getCartItems().isEmpty(), "C rejected edit");
    }

    private void testSuccess() {
        order();
        weapons.current = BOW;
        check(!shop.openBlacksmith(weapons.current).success() && shop.openBlacksmith(SWORD).success(), "Retarget");
        SmithPreview view = shop.getBlacksmithPreview();
        WeaponPanel upgraded = new WeaponPanel(12, 1.25, 0.1, 2.0);
        check(view.canCommit() && view.targetWeapon() == SWORD && view.totalCost() == 18, "Wrong offer");
        check(view.weaponPreview().before().equals(INITIAL) && view.weaponPreview().after().equals(upgraded), "Panel");
        check(shop.getGold() == 18 && weapons.getWeaponPanel(SWORD).equals(INITIAL), "Preview wrote state");
        check(account.calls == 0 && weapons.calls == 0 && refreshes == 0, "Early submit");
        events.clear();
        check(shop.commitBlacksmithCart().success(), "Exact balance rejected");
        check(events.equals(List.of("preview", "check", "apply", "debit", "B")), "Order " + events);
        check(weapons.getWeaponPanel(SWORD).equals(upgraded) && weapons.getWeaponPanel(BOW).equals(INITIAL),
            "Weapon mismatch");
        check(shop.getGold() == 0 && account.debits == 1 && refreshes == 1, "Wrong debit or refresh");
        check(!shop.commitBlacksmithCart().success() && account.calls == 1 && weapons.calls == 1, "Repeated");
        check(shop.getCartItems().isEmpty() && shop.getBlacksmithPreview().weaponPreview().before().equals(upgraded),
            "Stale order");
        check(!dungeon.getState(SMITH).completed() && shop.finishBlacksmith().success(), "Finish after purchase");
    }

    private void testRetry() {
        order();
        weapons.rejectPreview = true;
        check(!shop.getBlacksmithPreview().canCommit() && !shop.commitBlacksmithCart().success(), "Stale preview");
        check(account.calls == 0, "Invalid order reached A");
        weapons.rejectPreview = false;
        account.balance = 17;
        check(!shop.getBlacksmithPreview().canCommit() && !shop.commitBlacksmithCart().success(), "Overspend");
        check(weapons.calls == 0 && shop.getCartTotalCost() == 18 && account.balance == 17, "Applied without gold");
        account.balance = 18;
        weapons.rejectApply = true;
        check(!shop.commitBlacksmithCart().success(), "C rejection");
        check(weapons.calls == 1 && weapons.getWeaponPanel(SWORD).equals(INITIAL), "Partial write");
        check(account.balance == 18 && account.debits == 0 && refreshes == 0, "Billed rejected order");
        check(shop.getCartItems().size() == 2 && shop.getCartTotalCost() == 18, "Lost order");
        weapons.rejectApply = false;
        check(shop.commitBlacksmithCart().success() && account.debits == 1 && refreshes == 1, "Retry");
    }

    private void testReentry() {
        order();
        Runnable nested = () -> {
            List<UpgradeRequest> before = shop.getCartItems();
            check(!shop.commitBlacksmithCart().success() && !shop.finishBlacksmith().success(), "Nested commit");
            check(!shop.openBlacksmith(BOW).success(), "Nested open");
            check(!shop.previewAddUpgrade("power").success() && !shop.previewRemoveUpgrade("power").success(),
                "Nested edit");
            shop.cancelBlacksmithCart();
            check(shop.getCartItems().equals(before) && shop.getBlacksmithPreview() == null, "Nested cancellation");
        };
        weapons.onPreview = nested;
        account.beforeSpend = nested;
        weapons.onApply = nested;
        refresh = nested;
        account.repeat = true;
        check(shop.commitBlacksmithCart().success(), "Outer transaction failed");
        check(!account.lastAction.getAsBoolean(), "Late callback accepted");
        check(weapons.calls == 1 && account.debits == 1 && refreshes == 1, "Nested effects");
    }

    private void testRefreshFailure() {
        order();
        account.balance = 100;
        refresh = () -> { throw new IllegalStateException("panel"); };
        IllegalStateException error = expect(IllegalStateException.class, shop::commitBlacksmithCart);
        check(error.getCause() != null && "panel".equals(error.getCause().getMessage()), "Refresh error lost");
        check(account.balance == 82 && weapons.getWeaponPanel(SWORD).attack() == 12, "Lost committed result");
        check(shop.getCartTotalCost() == 0 && !shop.commitBlacksmithCart().success(), "Retry after refresh");
        check(account.calls == 1 && weapons.calls == 1 && refreshes == 1, "Double commit after refresh");
        check(shop.finishBlacksmith().success(), "Cannot finish after refresh failure");
    }

    private void testEarlyExceptions() {
        order();
        weapons.onPreview = () -> { throw new IllegalStateException("preview"); };
        expect(IllegalStateException.class, shop::commitBlacksmithCart);
        weapons.onPreview = () -> {};
        account.beforeSpend = () -> { throw new IllegalStateException("before"); };
        expect(IllegalStateException.class, shop::commitBlacksmithCart);
        check(!account.lastAction.getAsBoolean(), "Disposed callback still usable");
        account.beforeSpend = () -> {};
        check(shop.getCartTotalCost() == 18 && weapons.calls == 0, "Lost cart on early failure");
        check(shop.commitBlacksmithCart().success(), "Early exception blocked retry");
    }

    private void testUnknownOutcome(boolean failInsideC) {
        order();
        Runnable fail = () -> { throw new IllegalStateException("after write"); };
        if (failInsideC) weapons.afterWrite = fail;
        else account.afterApply = fail;
        expect(IllegalStateException.class, shop::commitBlacksmithCart);
        check(weapons.getWeaponPanel(SWORD).attack() == 12 && account.debits == 0, "Missing ambiguous state");
        check(!shop.commitBlacksmithCart().success() && !shop.finishBlacksmith().success(), "Unknown outcome replay");
        check(!shop.openBlacksmith(SWORD).success() && !shop.previewAddUpgrade("power").success(), "Unsafe reset");
        check(weapons.calls == 1 && account.calls == 1 && refreshes == 0, "Unexpected repeat");
    }

    private void testInconsistentResult() {
        order();
        account.rejectAfterApply = true;
        expect(IllegalStateException.class, shop::commitBlacksmithCart);
        check(!shop.commitBlacksmithCart().success() && weapons.calls == 1, "Contradictory result replayed");
    }

    private void testMissingCallback() {
        order();
        account.skipCallback = true;
        expect(IllegalStateException.class, shop::commitBlacksmithCart);
        check(!account.lastAction.getAsBoolean() && !shop.commitBlacksmithCart().success(), "Missing callback replay");
        check(weapons.calls == 0 && refreshes == 0, "Reported an unconfirmed upgrade");
    }

    private void testStaleEvent() {
        order();
        account.beforeSpend = () -> {
            check(!dungeon.onRoomEventCompleted(SMITH, RoomEventType.SMITH).success(), "Early completion");
            check(!dungeon.enterRoom(ENTRY).success(), "Left during payment");
        };
        account.balance = 0;
        check(!shop.commitBlacksmithCart().success(), "Paid without gold");
        check(weapons.calls == 0 && account.debits == 0 && shop.getCartItems().size() == 2, "Lost cart");
        account.balance = 18;
        check(shop.commitBlacksmithCart().success(), "Payment should succeed");
        check(weapons.calls == 1 && account.debits == 1 && !dungeon.getState(SMITH).completed(), "Early finish");
        check(shop.finishBlacksmith().success(), "Normal finish");

        // 正式结束后重新交互不能复用旧订单。
        check(shop.openBlacksmith(BOW).success() && shop.getCartItems().isEmpty(), "Reused stale cart");
        check(shop.finishBlacksmith().success(), "Repeated room completion");
    }

    private void reopenCompletedSmith() {
        open();
        check(shop.finishBlacksmith().success(), "Finish first visit");
        leaveAndReturn();
        check(shop.openBlacksmith(SWORD).success() && shop.getCartItems().isEmpty(), "Reopen after finish");
        check(shop.previewAddUpgrade("power").success(), "Add on revisit");
    }

    private void leaveAndReturn() {
        // 离房和返回之间没有任何铁匠服务调用。
        check(dungeon.enterRoom(ENTRY).success() && dungeon.enterRoom(SMITH).success(), "Round trip");
    }

    private void testReturnInvalidatesCart() {
        reopenCompletedSmith();
        List<UpgradeRequest> original = shop.getCartItems();
        check(dungeon.enterRoom(SMITH).success(), "Repeat current room");
        check(!dungeon.enterRoom(new RoomRef(2, 1)).success(), "Invalid move succeeded");
        // 只隐藏再打开，仍在同一次访问中。
        check(shop.openBlacksmith(SWORD).success() && shop.getCartItems().equals(original), "Lost same-visit order");
        leaveAndReturn();
        check(!shop.commitBlacksmithCart().success(), "Old order committed after returning to the same room");
        check(account.calls == 0 && account.balance == 18 && weapons.calls == 0 && refreshes == 0,
            "Expired order had effects");
        check(shop.getBlacksmithPreview() == null && !shop.finishBlacksmith().success(), "Old interaction active");
        check(shop.openBlacksmith(SWORD).success() && shop.getCartItems().isEmpty(), "Same weapon restored old cart");
        check(shop.previewAddUpgrade("power").success(), "New cart unavailable");
        leaveAndReturn();
        check(shop.openBlacksmith(BOW).success() && shop.getCartItems().isEmpty(), "Old cart blocked new weapon");
        check(shop.getBlacksmithPreview().targetWeapon() == BOW, "Wrong target after returning");
    }

    private void testReturnBeforePayment() {
        reopenCompletedSmith();
        account.beforeSpend = this::leaveAndReturn;
        check(!shop.commitBlacksmithCart().success(), "Expired payment committed");
        check(account.calls == 1 && account.debits == 0 && weapons.calls == 0 && refreshes == 0,
            "Expired callback wrote state");
        check(!account.lastAction.getAsBoolean(), "Expired payment credential replayed");
        check(shop.openBlacksmith(BOW).success() && shop.getCartItems().isEmpty(), "Old payment blocked reopening");
    }

    private void testReturnDuringOpen() {
        open();
        check(shop.finishBlacksmith().success(), "Finish before reopening");
        weapons.onPanel = this::leaveAndReturn;
        check(!shop.openBlacksmith(SWORD).success(), "Lost visit during open");
        weapons.onPanel = () -> {};
        check(shop.openBlacksmith(BOW).success() && shop.getCartItems().isEmpty(), "Failed open bound weapon");
    }

    private void endEvent() {
        check(dungeon.onRoomEventCompleted(SMITH, RoomEventType.SMITH).success(), "External completion");
    }

    private void testExpiredEmptyPreview() {
        open();
        weapons.onPanel = this::endEvent;
        check(shop.getBlacksmithPreview() == null, "Empty preview escaped after event completion");
    }

    private void testExpiredOrderPreview() {
        order();
        weapons.onPreview = this::endEvent;
        check(shop.getBlacksmithPreview() == null, "Payable preview escaped after event completion");
        check(!shop.commitBlacksmithCart().success() && account.calls == 0, "Expired preview reached payment");
        check(weapons.calls == 0 && account.debits == 0, "Billed stale event");
        check(shop.openBlacksmith(BOW).success() && shop.getCartItems().isEmpty(), "Reused expired order");
        check(shop.finishBlacksmith().success(), "Finish after expired order");
    }

    private void testVisitChangeDuringBalanceQuery() {
        reopenCompletedSmith();
        account.onBalance = this::leaveAndReturn;
        check(shop.getBlacksmithPreview() == null, "Preview escaped after leaving during balance query");
        check(account.debits == 0 && weapons.calls == 0 && refreshes == 0, "Preview had transaction effects");
    }

    private final class Account implements ShopAndSmithService.GoldAccount {
        int balance = 18;
        int calls;
        int debits;
        boolean repeat;
        boolean rejectAfterApply;
        boolean skipCallback;
        BooleanSupplier lastAction;
        Runnable onBalance = () -> {};
        Runnable beforeSpend = () -> {};
        Runnable afterApply = () -> {};

        @Override
        public int getGold() {
            onBalance.run();
            return balance;
        }

        @Override
        public boolean trySpendGold(int amount, BooleanSupplier action) {
            events.add("check");
            calls++;
            lastAction = action;
            beforeSpend.run();
            if (skipCallback) return true;
            if (amount < 0 || amount > balance || !action.getAsBoolean()) return false;
            if (repeat) check(!action.getAsBoolean(), "Repeated callback accepted");
            afterApply.run();
            if (rejectAfterApply) return false;
            balance -= amount;
            debits++;
            events.add("debit");
            return true;
        }
    }

    private final class Weapons implements ShopAndSmithService.WeaponUpgrades {
        WeaponKind current = SWORD;
        final EnumMap<WeaponKind, WeaponPanel> panels = new EnumMap<>(WeaponKind.class);
        int calls;
        boolean rejectPreview;
        boolean rejectApply;
        Runnable onPanel = () -> {};
        Runnable onPreview = () -> {};
        Runnable onApply = () -> {};
        Runnable afterWrite = () -> {};

        @Override
        public int getUpgradeCount(WeaponKind kind, String id) {
            return 0; // Legacy test catalog has no historical purchases.
        }

        @Override
        public WeaponPanel getWeaponPanel(WeaponKind kind) {
            onPanel.run();
            return panels.getOrDefault(kind, INITIAL);
        }

        @Override
        public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
            events.add("preview");
            onPreview.run();
            WeaponPanel before = getWeaponPanel(kind);
            if (rejectPreview) return new UpgradePreview(false, "test rejection", before, null);
            return new UpgradePreview(true, "", before, calculate(before, requests));
        }

        @Override
        public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
            events.add("apply");
            calls++;
            onApply.run();
            expect(UnsupportedOperationException.class, requests::clear);
            WeaponPanel next = calculate(getWeaponPanel(kind), requests);
            if (rejectApply) return false;
            panels.put(kind, next);
            afterWrite.run();
            return true;
        }

        private WeaponPanel calculate(WeaponPanel before, List<UpgradeRequest> requests) {
            int attack = before.attack();
            double speed = before.attackSpeed();
            for (UpgradeRequest item : requests) {
                if (item.optionId().equals("power")) attack += item.quantity();
                if (item.optionId().equals("speed")) speed += 0.25 * item.quantity();
            }
            return new WeaponPanel(attack, speed, before.criticalChance(), before.range());
        }
    }

    private static <T extends RuntimeException> T expect(Class<T> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException error) {
            check(type.isInstance(error), "Unexpected exception " + error);
            return type.cast(error);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
