package com.roguelike.core.shop;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.*;
import com.roguelike.core.strategy.*;
import com.roguelike.core.weapon.*;
import java.util.*;
import java.util.function.BooleanSupplier;

import static com.roguelike.core.common.ElementType.*;
import static com.roguelike.core.common.SynergyType.*;
import static com.roguelike.core.weapon.WeaponKind.*;

/** 只在测试里模拟 A 的余额、B 的刷新和 C 的武器。 */
final class StandardSmithTest implements ShopAndSmithService.GoldAccount, ShopAndSmithService.WeaponUpgrades,
    InscriptionSelection.Slots {
    private static int checks;
    private final DungeonRuntime dungeon;
    private final StrategyOfferGenerator strategies;
    private final ShopAndSmithService shop;
    private final Map<WeaponKind, Map<String, Integer>> levels = Map.of(SWORD, new HashMap<>(), BOW, new HashMap<>());
    private final Map<WeaponKind, ElementType[]> slots = Map.of(SWORD, new ElementType[2], BOW, new ElementType[2]);
    private int gold = 2000;
    private int debits;
    private int refreshes;
    private int writes;
    private int upgrades;
    private boolean reject;
    private boolean rejectPreview;
    private boolean throwWrite;
    private boolean throwPayment;
    private boolean throwRefresh;
    private BooleanSupplier saved;
    private Runnable onPay = () -> {};

    static void run() throws Exception {
        var map = new DungeonGenerator().generate(RoomGraph.loadPreset("route-a"), new Random(750));
        new StandardSmithTest(map).limits();
        new StandardSmithTest(map).repairExcess(false);
        new StandardSmithTest(map).repairExcess(true);
        new StandardSmithTest(map).removeLine("SM01", 5, "SM02", 4);
        new StandardSmithTest(map).removeLine("SM02", 4, "SM01", 5);
        new StandardSmithTest(map).reforge();
        new StandardSmithTest(map).synergies();
        for (int mode = 0; mode < 3; mode++) new StandardSmithTest(map).exceptions(mode);
        System.out.println("PASS: formal smith and reforge, " + checks + " checks.");
    }

    private StandardSmithTest(DungeonMap map) {
        dungeon = new DungeonRuntime(map);
        // 缩小普通池，确保重铸前能抽到四张毒火属性卡。
        var all = StrategyCatalog.standard().findByCategory(StrategyCategory.ATTRIBUTE);
        var ids = all.stream().filter(card -> card.synergyType() == null).map(StrategyCard::id).toList();
        var definitions = new ArrayList<>(all);
        definitions.addAll(StrategyCatalog.standard().findByCategory(StrategyCategory.CHALLENGE));
        var cards = new StrategyCatalog(definitions, ids, List.of());
        StrategyBatchPreparer mock = selected -> new StrategyPreparation(true, "", new PreparedStrategyBatch() {
            @Override public ActionResult apply() { return new ActionResult(true, ""); }
            @Override public void rollback() { /* mock has no state */ }
        });
        strategies = new StrategyOfferGenerator(cards, dungeon, () -> SWORD, id -> false, new Random(85),
            this, mock, mock, this::refresh);
        shop = new ShopAndSmithService(dungeon, UpgradeCatalog.standard(), this, this, this::refresh,
            null, null, strategies, null, this);
        choose(0, POISON);
        check(strategies.selectStartingChallenges(strategies.openStartingChallengeOffer().offerId(), Set.of()).success());
        clear();
        check(shop.previewReforge(0, FIRE) == null);
        move(1, 3);
        check(shop.openBlacksmith(SWORD).success());
    }

    private void choose(int slot, ElementType element) {
        for (var kind : WeaponKind.values()) check(strategies.inscriptions().select(kind, slot, element).success());
    }

    private void setupExcess(boolean multi) {
        check(shop.previewAddUpgrade("SM01", 5).success());
        if (multi) check(shop.previewAddUpgrade("SM02", 4).success());
        levels.get(SWORD).put("SM01", 2);
        if (multi) levels.get(SWORD).put("SM02", 1);
        check(!shop.commitBlacksmithCart().success());
    }

    private void repairExcess(boolean multi) {
        int panels = refreshes;
        setupExcess(multi);
        var initial = shop.getCartItems();
        for (int n : List.of(-1, 0, 6)) check(!shop.previewRemoveUpgrade("SM01", n).success());
        check(!shop.previewRemoveUpgrade("SM03").success() && !shop.previewAddUpgrade("SM03").success()
            && initial.equals(shop.getCartItems()));
        boolean first = shop.previewRemoveUpgrade("SM01").success();
        check(first && shop.getCartItems().getFirst().quantity() == 4);
        check(!shop.getBlacksmithPreview().canCommit() && !shop.commitBlacksmithCart().success());
        if (multi) {
            check(shop.previewRemoveUpgrade("SM02").success() && shop.getCartItems().getLast().quantity() == 3);
            check(!shop.getBlacksmithPreview().canCommit() && !shop.commitBlacksmithCart().success());
        }
        rejectPreview = true;
        check(!shop.previewRemoveUpgrade("SM01").success() && shop.getCartItems().getFirst().quantity() == 4);
        rejectPreview = false;
        boolean second = shop.previewRemoveUpgrade("SM01").success();
        check(second && shop.getBlacksmithPreview().canCommit());
        System.out.println("FIX-23 multi=" + multi + " SM01 minus1=" + first + " minus2=" + second
            + " gold=" + gold + " debit=" + debits + " apply=" + upgrades);
        check(gold == 2000 && debits == 0 && upgrades == 0 && refreshes == panels
            && getUpgradeCount(SWORD, "SM01") == 2 && getUpgradeCount(SWORD, "SM02") == (multi ? 1 : 0));
        check(shop.commitBlacksmithCart().success() && !shop.commitBlacksmithCart().success());
        check(gold == (multi ? 1850 : 1925) && debits == 1 && upgrades == 1 && refreshes == panels + 1
            && getUpgradeCount(SWORD, "SM01") == 5 && getUpgradeCount(SWORD, "SM02") == (multi ? 4 : 0));
    }

    private void removeLine(String id, int quantity, String other, int remaining) {
        setupExcess(true);
        boolean removed = shop.previewRemoveUpgrade(id, quantity).success();
        System.out.println("FIX-23 " + id + " fullRemove=" + removed);
        check(removed && shop.getCartItems().equals(List.of(new UpgradeRequest(other, remaining))));
        check(!shop.getBlacksmithPreview().canCommit() && !shop.commitBlacksmithCart().success());
        check(!shop.previewRemoveUpgrade(id).success() && gold == 2000 && debits == 0 && upgrades == 0);
    }

    private void limits() {
        var options = shop.getUpgradeOptions();
        check(options.size() == 5 && options.stream().map(e -> e.option().unitPrice()).toList()
            .equals(List.of(25, 25, 30, 20, 80)));
        levels.get(SWORD).put("SM01", -1);
        check(!shop.getUpgradeOptions().getFirst().canAdd() && !shop.previewAddUpgrade("SM01").success());
        levels.get(SWORD).put("SM01", Integer.MAX_VALUE);
        check(!shop.previewAddUpgrade("SM01").success());
        levels.get(SWORD).put("SM01", 3);
        check(shop.previewAddUpgrade("SM01").success() && shop.getUpgradeOptions().getFirst().remaining() == 1
            && !shop.previewAddUpgrade("SM01", 2).success());
        shop.cancelBlacksmithCart();
        levels.get(SWORD).clear();
        check(!shop.previewAddUpgrade("SM06").success() && shop.previewAddUpgrade("SM05").success());
        check(!shop.previewAddUpgrade("SM05").success());
        int[] max = {5, 4, 4, 3};
        for (int n = 0; n < 4; n++) {
            String id = "SM0" + (n + 1);
            check(shop.previewAddUpgrade(id, max[n]).success() && !shop.previewAddUpgrade(id).success());
            var line = shop.getUpgradeOptions().get(n);
            check(line.inCart() == max[n] && line.remaining() == 0 && !line.canAdd());
        }
        gold = 484;
        var preview = shop.getBlacksmithPreview();
        var after = preview.weaponPreview().after();
        check(after.attack() == 34 && after.attackSpeed() == 1.4 && after.range() == 2.6
            && after.criticalChance() == 0.2 && preview.totalCost() == 485 && !preview.canCommit());
        check(!shop.commitBlacksmithCart().success() && upgrades == 0 && getWeaponPanel(SWORD).attack() == 19);
        gold = 485;
        levels.get(SWORD).put("SM01", 1);
        check(!shop.commitBlacksmithCart().success() && upgrades == 0);
        levels.get(SWORD).clear();
        onPay = () -> levels.get(SWORD).put("SM02", 1);
        check(!shop.commitBlacksmithCart().success() && upgrades == 0 && gold == 485);
        levels.get(SWORD).clear();
        onPay = () -> {};
        reject = true;
        check(!shop.commitBlacksmithCart().success() && levels.get(SWORD).isEmpty() && gold == 485);
        reject = false;
        int before = refreshes;
        check(shop.commitBlacksmithCart().success() && gold == 0 && debits == 1 && refreshes == before + 1);
        check(upgrades == 1 && shop.getCartItems().isEmpty() && getWeaponPanel(SWORD).equals(after));
        check(shop.getUpgradeOptions().stream().allMatch(e -> !e.canAdd() && e.purchased() == e.option().limit()));
        check(!shop.previewAddUpgrade("SM05").success() && !shop.previewAddUpgrade("SM01").success());
        check(shop.finishBlacksmith().success() && shop.openBlacksmith(BOW).success());
        var bow = shop.getUpgradeOptions();
        check(bow.size() == 5 && bow.getLast().option().optionId().equals("SM06")
            && bow.getLast().option().unitPrice() == 80 && bow.stream().allMatch(e -> e.purchased() == 0));
        gold = 205;
        check(!shop.previewAddUpgrade("SM05").success() && shop.previewAddUpgrade("SM01", 5).success());
        check(shop.commitBlacksmithCart().success() && getWeaponPanel(BOW).attack() == 32);
        check(shop.previewAddUpgrade("SM06").success() && shop.commitBlacksmithCart().success());
        check(!shop.previewAddUpgrade("SM06").success() && getWeaponPanel(BOW).attack() == 32
            && getInscription(BOW, 0) == POISON);
    }

    private void reforge() {
        int initial = writes;
        int panels = refreshes;
        for (int slot : List.of(-1, 1, 2)) check(!shop.previewReforge(slot, FIRE).canCommit());
        check(!shop.previewReforge(0, null).canCommit() && !shop.previewReforge(0, POISON).canCommit());
        slots.get(SWORD)[0] = null;
        check(!shop.previewReforge(0, FIRE).canCommit());
        slots.get(SWORD)[0] = POISON;
        gold = 19;
        check(!shop.previewReforge(0, FIRE).canCommit());
        gold = 20;
        var cancelled = shop.previewReforge(0, FIRE);
        check(cancelled.canCommit());
        shop.cancelReforge();
        check(!shop.confirmReforge(cancelled).success() && writes == initial && gold == 20);
        var superseded = shop.previewReforge(0, FIRE);
        var balanceChanged = shop.previewReforge(0, FIRE);
        check(!shop.confirmReforge(superseded).success());
        gold = 19;
        check(!shop.confirmReforge(balanceChanged).success() && writes == initial);
        gold = 20;
        var old = shop.previewReforge(0, FIRE);
        check(old.choices().size() == 3 && old.cost() == 20 && old.gold() == 20 && old.after().primary() == FIRE);
        check(shop.previewAddUpgrade("SM01").success() && !shop.confirmReforge(old).success());
        check(!shop.previewReforge(0, FIRE).canCommit() && shop.getCartItems().size() == 1);
        shop.cancelBlacksmithCart();
        var stale = shop.previewReforge(0, FIRE);
        slots.get(SWORD)[0] = ELECTRIC;
        check(!shop.confirmReforge(stale).success());
        var changed = shop.previewReforge(0, FIRE);
        onPay = () -> slots.get(SWORD)[0] = POISON;
        check(!shop.confirmReforge(changed).success());
        check(writes == initial && refreshes == panels && gold == 20);
        onPay = () -> {};
        reject = true;
        check(!shop.confirmReforge(shop.previewReforge(0, FIRE)).success() && gold == 20
            && getInscription(SWORD, 0) == POISON);
        reject = false;
        var valid = shop.previewReforge(0, FIRE);
        onPay = () -> {
            check(!shop.confirmReforge(valid).success() && !shop.finishBlacksmith().success());
            check(!dungeon.onRoomEventCompleted(dungeon.getCurrentRoomRef(), RoomEventType.SMITH).success());
        };
        check(shop.confirmReforge(valid).success() && !shop.confirmReforge(valid).success() && !saved.getAsBoolean());
        check(gold == 0 && writes == initial + 1 && debits == 1 && refreshes == panels + 1);
        gold = 20;
        check(shop.finishBlacksmith().success() && shop.openBlacksmith(SWORD).success());
        var expired = shop.previewReforge(0, POISON);
        move(1, 1);
        move(1, 3);
        check(!shop.confirmReforge(expired).success() && shop.openBlacksmith(SWORD).success()
            && !shop.confirmReforge(expired).success() && gold == 20);
    }

    private void synergies() {
        check(shop.finishBlacksmith().success());
        move(1, 5);
        clear();
        move(1, 6);
        String first = elite();
        portal();
        choose(1, FIRE);
        clear();
        move(2, 2);
        clear();
        move(2, 4);
        String second = elite();
        var original = strategies.drawPentagramFive(first);
        var other = strategies.drawPentagramFive(second);
        check(strategies.selectStrategyCard(other.offerId(), "L01").success());
        move(2, 6);
        var rest = dungeon.getCurrentRoomRef();
        check(dungeon.onRoomEventOpened(rest, RoomEventType.REST).success()
            && dungeon.onRoomEventCompleted(rest, RoomEventType.REST).success());
        portal();
        clear();
        move(3, 3);
        clear();
        move(3, 4);
        check(shop.openBlacksmith(SWORD).success());
        check(shop.previewAddUpgrade("SM05").success() && shop.commitBlacksmithCart().success());
        check(getInscription(SWORD, 0) == POISON && getInscription(SWORD, 1) == FIRE);
        check(!shop.previewReforge(1, POISON).canCommit());
        var preview = shop.previewReforge(1, ELECTRIC);
        check(preview.before().active() == POISON_FIRE && preview.after().pending() == POISON_ELECTRIC
            && preview.choices().size() == 2 && strategies.getActiveSynergy(SWORD) == POISON_FIRE);
        check(shop.confirmReforge(preview).success() && strategies.getActiveSynergy(SWORD) == null
            && strategies.getOwnedSynergies().equals(Set.of(POISON_FIRE))
            && strategies.getPendingSynergy(SWORD) == POISON_ELECTRIC && strategies.getActiveSynergy(BOW) == POISON_FIRE);
        check(shop.confirmReforge(shop.previewReforge(1, FIRE)).success()
            && strategies.getActiveSynergy(SWORD) == POISON_FIRE);
        for (var kind : WeaponKind.values()) {
            check(shop.openBlacksmith(kind).success());
            var otherKind = kind == SWORD ? BOW : SWORD;
            var pending = strategies.getPendingSynergy(otherKind);
            check(shop.confirmReforge(shop.previewReforge(0, ELECTRIC)).success());
            check(pending == strategies.getPendingSynergy(otherKind));
            check(shop.confirmReforge(shop.previewReforge(1, PHYSICAL)).success());
            check(shop.finishBlacksmith().success());
        }
        check(strategies.drawPentagramFive(first) == original && strategies.pendingEliteRewards(dungeon).size() == 1);
        for (var card : original.cards()) check(!strategies.selectStrategyCard(original.offerId(), card.id()).success());
        var replacement = strategies.redrawPentagramFive(original.offerId());
        check(replacement.rewardId().equals(first) && replacement.guaranteedSynergy() == ELECTRIC_PHYSICAL
            && strategies.getOfferStatus(original) == OfferStatus.INVALIDATED);
    }

    private void exceptions(int mode) {
        throwWrite = mode == 0;
        throwPayment = mode == 1;
        throwRefresh = mode == 2;
        var quote = shop.previewReforge(0, FIRE);
        try {
            shop.confirmReforge(quote);
            throw new AssertionError("Expected external failure");
        } catch (IllegalStateException expected) {
            check(getInscription(SWORD, 0) == FIRE && writes == 3 && !shop.confirmReforge(quote).success());
            check(debits == (mode == 2 ? 1 : 0) && !saved.getAsBoolean());
            check((shop.previewReforge(0, ELECTRIC) != null) == (mode == 2));
        }
    }

    private void move(int stage, int room) {
        check(dungeon.enterRoom(new RoomRef(stage, room)).success());
    }

    private void portal() {
        check(dungeon.useFinalPortal(dungeon.getCurrentRoomRef()).success());
    }

    private void clear() {
        check(dungeon.onRoomCleared(dungeon.getCurrentRoomRef()).success());
    }

    private String elite() {
        clear();
        check(dungeon.claimRoomReward(dungeon.getCurrentRoomRef(), () -> true).success());
        return strategies.registerCurrentEliteReward();
    }

    private void refresh() {
        refreshes++;
        if (throwRefresh) throw new IllegalStateException("refresh");
    }

    @Override public int getGold() { return gold; }

    @Override public boolean trySpendGold(int cost, BooleanSupplier action) {
        saved = action;
        onPay.run();
        if (gold < cost || !action.getAsBoolean()) return false;
        check(!action.getAsBoolean());
        if (throwPayment) throw new IllegalStateException("payment");
        gold -= cost;
        debits++;
        return true;
    }

    @Override public ElementType getInscription(WeaponKind kind, int index) {
        return slots.get(kind)[index];
    }

    @Override public boolean equipInscription(WeaponKind kind, int index, ElementType element) {
        if (reject || element == getInscription(kind, 1 - index)) return false;
        slots.get(kind)[index] = element;
        writes++;
        strategies.onInscriptionsChanged(kind);
        if (throwWrite) throw new IllegalStateException("write");
        return true;
    }

    @Override public int getUpgradeCount(WeaponKind kind, String id) {
        return levels.get(kind).getOrDefault(id, 0);
    }

    private WeaponPanel panel(WeaponKind kind, Map<String, Integer> counts) {
        return new WeaponPanel((kind == SWORD ? 19 : 17) + 3 * counts.getOrDefault("SM01", 0),
            1 + 0.1 * counts.getOrDefault("SM02", 0), Math.min(1, 0.05 * counts.getOrDefault("SM03", 0)),
            2 * (1 + 0.1 * counts.getOrDefault("SM04", 0)));
    }

    @Override public WeaponPanel getWeaponPanel(WeaponKind kind) {
        return panel(kind, levels.get(kind));
    }

    private Map<String, Integer> next(WeaponKind kind, List<UpgradeRequest> order) {
        var result = new HashMap<>(levels.get(kind));
        for (var line : order) result.merge(line.optionId(), line.quantity(), Integer::sum);
        return result;
    }

    @Override public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> order) {
        if (rejectPreview) return new UpgradePreview(false, "Rejected by C", null, null);
        return new UpgradePreview(true, "", getWeaponPanel(kind), panel(kind, next(kind, order)));
    }

    @Override public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> order) {
        if (reject) return false;
        levels.get(kind).putAll(next(kind, order));
        upgrades++;
        return true;
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Formal smith check " + checks);
        checks++;
    }
}
