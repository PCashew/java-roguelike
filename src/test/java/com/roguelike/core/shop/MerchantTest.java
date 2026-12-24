package com.roguelike.core.shop;

import static com.roguelike.core.shop.PurchaseState.*;
import static com.roguelike.core.weapon.WeaponKind.SWORD;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.DungeonGenerator;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.MerchantTestMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomEventType;
import com.roguelike.core.dungeon.RoomGraph;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.shop.MerchantCatalog.Item;
import com.roguelike.core.shop.MerchantCatalog.Kind;
import com.roguelike.core.strategy.EffectOwner;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.PreparedStrategyBatch;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyCatalog;
import com.roguelike.core.strategy.StrategyCategory;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import com.roguelike.core.strategy.StrategyPreparation;
import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponKind;
import com.roguelike.core.weapon.WeaponPanel;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/** 仅测试使用的商品和 A/B/C 替身。走真实的地图、策略及行商入口。 */
public final class MerchantTest implements ShopAndSmithService.GoldAccount,
    ShopAndSmithService.MerchantResources, ShopAndSmithService.WeaponUpgrades, MerchantEncounter.World {
    private static final RoomRef ELITE = new RoomRef(1, 2);
    private static final RoomRef SHOP = new RoomRef(1, 3);
    private static final RoomRef FINAL = new RoomRef(1, 6);
    private static int checks;
    private final DungeonRuntime dungeon;
    private final StrategyOfferGenerator strategies;
    private final IShopAndSmithService shop;
    private final StrategyCatalog cards;
    private final List<String> effects = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();
    private int gold = 10;
    private int debits;
    private int refreshes;
    private BigDecimal maxHp = BigDecimal.TEN;
    private BigDecimal maxMana = BigDecimal.TEN;
    private BigDecimal hp = BigDecimal.ZERO;
    private BigDecimal mana = BigDecimal.ZERO;
    private BooleanSupplier savedAction;
    private Runnable onBalance = () -> {};
    private Runnable beforeSpend = () -> {};
    private Runnable afterSpend = () -> {};
    private Runnable onHeal = () -> {};
    private Runnable onApply = () -> {};
    private boolean repeat;
    private boolean secondary = true;
    private boolean rejectC;
    private boolean failRefresh;
    private StrategyOffer eliteOffer;
    private boolean failWeapon;
    private boolean spawnOk = true;
    private int spawns;
    private int spawnedGroups;
    private MerchantDropBundle sent;
    private Runnable duringSpawn = () -> {};
    private boolean startOk = true;
    private int starts;
    private String fightId;
    private Runnable duringStart = () -> {};

    public static void main(String[] args) throws Exception {
        List<RoomGraph> layouts = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            layouts.add(RoomGraph.load(Path.of(args[0], "src/test/resources/dungeon/preview/stage-" + i + ".properties")));
        }
        DungeonMap map = testMap(layouts);
        DungeonMap twoShops = MerchantTestMap.withFinalShop(map);
        new MerchantTest(map, true).testStrategies();
        new MerchantTest(map, false, true).testLimits();
        new MerchantTest(map, false, true).testLimitDuringPayment();
        for (String id : List.of("U08", "F02")) {
            new MerchantTest(map, false, true).testLostEligibility(id, false);
            new MerchantTest(map, false, true).testLostEligibility(id, true);
        }
        DungeonMap route = new DungeonGenerator().generate(RoomGraph.loadPreset("route-a"), new Random(750));
        new MerchantTest(route, false, true).testStaleFive();
        new MerchantTest(map, false, true, new Random(84)).testShelf(map);
        new MerchantTest(map, false, true, new Random(84)).testFormalBattle();
        Random interrupted = new Random(84) {
            private int calls;
            @Override public int nextInt(int bound) {
                if (++calls == 2) throw new IllegalStateException("Interrupted shelf");
                return super.nextInt(bound);
            }
        };
        new MerchantTest(map, false, true, interrupted).testShelfRetry();
        new MerchantTest(map).testCatalog();
        new MerchantTest(map).testPotions();
        new MerchantTest(map).testStrategies();
        new MerchantTest(map).testPaymentGuards();
        new MerchantTest(twoShops, false, true, new Random(84)).testStock();
        new MerchantTest(twoShops).testPendingDrops();
        new MerchantTest(map).testSpawnException();
        new MerchantTest(map).testLostResponse();
        new MerchantTest(map).testPromptGuard();
        new MerchantTest(twoShops).testEmptyGuard();
        new MerchantTest(map).testPaymentGuard();
        new MerchantTest(twoShops).testClearGuard();
        new MerchantTest(map).testHiddenReplay();
        new MerchantTest(map).testPromptReplay();
        new MerchantTest(map).testNestedReplay();
        new MerchantTest(map).testUnknown();
        new MerchantTest(map).testBalanceAtPayment();
        new MerchantTest(map).testRestoreException();
        new MerchantTest(map).testStrategyUncertain();
        new MerchantTest(map).testStrategyReentry();
        new MerchantTest(map).testCounter();
        new MerchantTest(map).testVisit();
        new MerchantTest(map).testFight();
        new MerchantTest(twoShops).testPortalLock();
        new MerchantTest(twoShops).testDeathAndEmptyShop();
        new MerchantTest(twoShops).testFinalRecovery();
        new MerchantTest(twoShops).testUnfinishedFinal();
        new MerchantTest(twoShops).testFailedStartException();
        new MerchantTest(map).testDropRetryAndOrb();
        new MerchantTest(map).testRunIsolation(map);
        System.out.println("PASS: merchant, " + checks + " checks.");
    }

    private static DungeonMap testMap(List<RoomGraph> layouts) {
        DungeonGenerator generator = new DungeonGenerator();
        for (int seed = 0; seed < 10000; seed++) {
            DungeonMap map = generator.generate(layouts, new Random(seed));
            if (map.getRoom(1, 2).type() == RoomType.ELITE && map.getRoom(1, 3).type() == RoomType.SHOP) return map;
        }
        throw new AssertionError("No fixture");
    }

    private MerchantTest(DungeonMap map) {
        this(map, false);
    }

    private MerchantTest(DungeonMap map, boolean testForeign) {
        this(map, testForeign, false);
    }

    private MerchantTest(DungeonMap map, boolean testForeign, boolean standard) {
        this(map, testForeign, standard, null);
    }

    private MerchantTest(DungeonMap map, boolean testForeign, boolean standard, Random shelfRandom) {
        dungeon = new DungeonRuntime(map);
        List<StrategyCard> definitions = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            definitions.add(card("u" + i, StrategyCategory.UNIVERSAL));
            definitions.add(card("m" + i, StrategyCategory.MERCHANT_ONLY));
        }
        definitions.add(card("fire", StrategyCategory.ATTRIBUTE));
        definitions.add(card("pair", StrategyCategory.ATTRIBUTE));
        definitions.add(card("challenge", StrategyCategory.CHALLENGE));
        definitions.add(card("weapon", StrategyCategory.WEAPON));
        cards = standard ? StrategyCatalog.standard() : new StrategyCatalog(definitions, List.of("u1", "u2", "u3", "u4", "u5"),
            List.of("m3", "m1", "m4", "m5", "m2"));
        MerchantEncounter encounter = shelfRandom == null ? new MerchantEncounter(dungeon, this, 123)
            : new MerchantEncounter(dungeon, this);
        strategies = new StrategyOfferGenerator(cards, dungeon, () -> {
            if (failWeapon) throw new IllegalStateException("Weapon unavailable");
            return SWORD;
        }, encounter::canPickUpOrb, new Random(standard ? 98386 : 12),
            (kind, slot) -> slot == 0 ? ElementType.POISON : secondary ? ElementType.FIRE : null,
            list -> prepare(EffectOwner.B, list), list -> prepare(EffectOwner.C, list), () -> {
                if (failRefresh) throw new IllegalStateException("refresh");
                refreshes++;
            });
        // 仅供测试的商品集合，无正式库存逻辑。
        MerchantCatalog items = standard ? new MerchantCatalog(cards,
            List.of("U01", "U05", "U08", "P02", "F02", "E01").stream()
                .map(id -> new Item(id, 60, Kind.STRATEGY, null, id)).toList())
            : new MerchantCatalog(cards, List.of(
            new Item("red", 6, Kind.HP, MerchantCatalog.HP_RATE, null),
            new Item("blue", 4, Kind.MANA, MerchantCatalog.MANA_RATE, null),
            new Item("common", 5, Kind.STRATEGY, null, "u1"),
            new Item("attribute", 5, Kind.STRATEGY, null, "fire")));
        if (shelfRandom != null) items = MerchantCatalog.standard(cards, shelfRandom);
        if (testForeign) {
            var foreign = new StrategyOfferGenerator(cards, new DungeonRuntime(map), () -> SWORD,
                id -> false, new Random(12));
            try {
                new ShopAndSmithService(dungeon, new UpgradeCatalog(List.of()), this, this,
                    () -> {}, items, this, foreign, encounter);
                throw new AssertionError("Accepted foreign generator");
            } catch (IllegalArgumentException expected) {
                check(gold == 10 && effects.isEmpty(), "Foreign assembly changed state");
            }
        }
        shop = new ShopAndSmithService(dungeon, new UpgradeCatalog(List.of()), this, this,
            () -> {}, items, this, strategies, encounter);
    }

    private StrategyCard card(String id, StrategyCategory type) {
        boolean weapon = id.equals("u1") || type == StrategyCategory.WEAPON;
        return new StrategyCard(id, id, type, 1, "TEST", id.equals("fire") ? ElementType.FIRE : null,
            id.equals("pair") ? SynergyType.POISON_FIRE : null, null,
            weapon ? EffectOwner.C : EffectOwner.B, weapon ? EffectScope.WEAPON : EffectScope.PLAYER);
    }

    private void enterShop() {
        check(dungeon.onRoomCleared(dungeon.getCurrentRoomRef()).success(), "Entry");
        check(dungeon.enterRoom(ELITE).success() && dungeon.onRoomCleared(ELITE).success(), "Elite");
        check(dungeon.claimRoomReward(ELITE, () -> true).success(), "Elite reward");
        eliteOffer = strategies.drawPentagramFive(strategies.registerCurrentEliteReward());
        check(dungeon.enterRoom(SHOP).success() && shop.openMerchant(SHOP).success(), "Open shop");
    }

    private PurchaseState buy(String id) {
        return shop.tryBuyMerchantItem(id);
    }

    private void testShelfRetry() {
        throwsState(this::enterShop);
        var failed = dungeon.getState(SHOP);
        System.out.println("FIX-21 opened=" + failed.eventOpened() + " visible=" + shop.getMerchantStatus().visible()
            + " shelf=" + shop.getMerchantShelf().size() + " completed=" + failed.eventCompleted());
        check(!failed.eventOpened() && !failed.eventCompleted() && !shop.getMerchantStatus().visible(),
            "Failed generation opened map event");
        check(shop.getMerchantShelf().isEmpty() && buy("HP01") == UNAVAILABLE, "Partial shelf published");
        check(shop.openMerchant(SHOP).success() && shop.getMerchantShelf().size() == 6, "Retry generation");
        check(dungeon.getState(SHOP).eventOpened() && !dungeon.getState(SHOP).eventCompleted()
            && shop.getMerchantStatus().visible() && shop.getMerchantShelf().getFirst().remaining() == 2,
            "Retry should open once with full stock");
    }

    private void testFormalBattle() {
        enterShop();
        gold = 20;
        var red = shop.getMerchantShelf().getFirst();
        check(red.canBuy() && red.canAttemptPurchase(), "Affordable");
        check(shop.buyMerchantSlot(red, "carry") == SUCCESS, "Carry one");
        var poor = shop.getMerchantShelf();
        check(poor.size() == 6 && poor.stream().allMatch(slot -> !slot.canBuy() && slot.canAttemptPurchase()),
            "Only gold missing");
        gold = 20;
        check(shop.getMerchantShelf().getFirst().canBuy() && !poor.getFirst().canBuy(), "Balance refresh");
        gold = 0;
        for (int n = 1; n <= 5; n++) {
            var result = shop.buyMerchantSlot(poor.get(1), "poor-" + n);
            check(result == (n == 5 ? PROMPT_PROVOKE_BOSS : INSUFFICIENT_GOLD) && count() == n, "Valid click");
        }
        System.out.println("FIX-22 affordable=" + poor.stream().filter(MerchantSlot::canBuy).count()
            + " clickable=" + poor.stream().filter(MerchantSlot::canAttemptPurchase).count() + " count=" + count());
        check(shop.getMerchantShelf().stream().noneMatch(MerchantSlot::canAttemptPurchase), "Prompt paused");
        check(shop.triggerMerchantBossFight().success(), "Fight");
        var drops = shop.onMerchantBossDefeated(fightId, SNAPSHOT);
        check(drops.goldAmount() == 100 && shop.getPotionCount(Kind.HP) == 1
            && shop.getPotionCount(Kind.MANA) == 0, "Formal drops");
    }

    private void testStock() {
        enterShop();
        gold = 300;
        var first = shop.getMerchantShelf();
        var strategy = first.get(2);
        rejectC = true;
        check(shop.buyMerchantSlot(strategy, "reject") == UNAVAILABLE
            && shop.getMerchantShelf().get(2).remaining() == 1 && gold == 300, "Failed sale");
        rejectC = false;
        check(shop.buyMerchantSlot(strategy, "accepted") == SUCCESS && buy(strategy.item().itemId()) == UNAVAILABLE
            && shop.getMerchantShelf().get(2).remaining() == 0, "Single strategy");
        hp = maxHp;
        mana = maxMana;
        check(buy("HP01") == SUCCESS && buy("HP01") == SUCCESS && buy("MP01") == SUCCESS, "Full reserves");
        check(!shop.usePotion(Kind.HP).success() && !shop.usePotion(Kind.MANA).success()
            && shop.getPotionCount(Kind.HP) == 2 && shop.getPotionCount(Kind.MANA) == 1, "Full resources");
        mana = new BigDecimal("9.99");
        check(shop.usePotion(Kind.MANA).success() && mana.compareTo(maxMana) == 0, "Blue cap");
        int saved = gold;
        check(buy("HP01") == UNAVAILABLE && gold == saved && count() == 0, "Sold out");
        check(!shop.getMerchantShelf().getFirst().canAttemptPurchase()
            && shop.buyMerchantSlot(first.getFirst(), "sold") == UNAVAILABLE && count() == 0, "Old enabled slot");
        mana = BigDecimal.ZERO;
        check(buy("MP01") == SUCCESS && shop.usePotion(Kind.MANA).success()
            && buy("MP01") == UNAVAILABLE && shop.getMerchantShelf().get(1).remaining() == 0, "No restock");
        saved = gold;
        check(shop.finishMerchant().success(), "Finish");
        roundTrip();
        check(shop.openMerchant(SHOP).success() && shop.getMerchantShelf().get(0).remaining() == 0
            && shop.getMerchantShelf().get(2).item().equals(strategy.item()), "Visit preserves shelf");
        check(shop.buyMerchantSlot(first.get(1), "stale") == UNAVAILABLE && gold == saved, "Old visit");
        check(shop.finishMerchant().success() && dungeon.enterRoom(FINAL).success()
            && shop.openMerchant(FINAL).success() && shop.getMerchantShelf().get(0).remaining() == 2,
            "Independent second stock");
        check(buy("HP01") == UNAVAILABLE && gold == saved && count() == 0
            && shop.getMerchantShelf().get(0).reason().equals("背包已满"), "Bag capacity");
        check(!shop.getMerchantShelf().getFirst().canAttemptPurchase(), "Bag full still clickable");
        hp = new BigDecimal("9.999");
        check(shop.usePotion(Kind.HP).success() && hp.compareTo(maxHp) == 0
            && shop.getPotionCount(Kind.HP) == 1, "Red cap");
        check(buy("HP01") == SUCCESS && shop.getPotionCount(Kind.HP) == 2
            && shop.getMerchantShelf().get(0).remaining() == 1, "Second store refill");
    }

    private void testShelf(DungeonMap map) {
        gold = 200;
        enterShop();
        var shelf = shop.getMerchantShelf();
        check(shelf.size() == 6 && shelf.get(0).item().itemId().equals("HP01")
            && shelf.get(0).item().price() == 20 && shelf.get(1).item().itemId().equals("MP01")
            && shelf.get(1).item().price() == 15, "Potion slots");
        check(shelf.stream().map(slot -> slot.item().itemId()).distinct().count() == 6, "Unique shelf");
        for (int n = 2; n < 6; n++) {
            var slot = shelf.get(n);
            var card = slot.card();
            check(slot.position() == n + 1 && card.category() == (n < 4
                ? StrategyCategory.UNIVERSAL : StrategyCategory.ATTRIBUTE) && card.synergyType() == null
                && slot.item().price() == List.of(0, 25, 40, 60).get(card.rarity()), "Category and price");
            check(card.elementType() == null || card.elementType() == ElementType.POISON
                || card.elementType() == ElementType.FIRE, "Actual element");
        }
        shop.closeMerchant();
        check(shop.openMerchant(SHOP).success() && shop.getMerchantShelf().equals(shelf), "Hidden reroll");
        check(shop.openMerchant(SHOP).success() && shop.getMerchantShelf().equals(shelf), "Reopen");
        check(buy("E02") == INVALID_ITEM && count() == 0, "Not stocked");
        var fresh = new MerchantTest(map, false, true, new Random(84));
        fresh.gold = gold;
        fresh.enterShop();
        check(fresh.shop.getMerchantShelf().equals(shelf), "Seed replay");
        try {
            shelf.clear();
            throw new AssertionError("Mutable shelf");
        } catch (UnsupportedOperationException expected) {
            check(shelf.size() == 6, "Snapshot");
        }
        check(buy("HP01") == SUCCESS && fresh.shop.getPotionCount(Kind.HP) == 0
            && fresh.shop.getMerchantShelf().get(0).remaining() == 2 && shelf.get(0).remaining() == 2, "Run isolation");
        secondary = false;
        check(shop.getMerchantShelf().stream().map(MerchantSlot::item).toList()
            .equals(shelf.stream().map(MerchantSlot::item).toList()), "Changed inscriptions rerolled shelf");
        secondary = true;
        var empty = new StrategyCatalog(List.of(), List.of(), List.of());
        check(MerchantCatalog.standard(empty, new Random(1)).generate(strategies)[2] == null, "Empty slot");
        var blank = new MerchantSlot(SHOP, dungeon.getRoomVisitId(), 3, null, "", null, 0, "空位");
        check(!blank.canBuy() && !blank.canAttemptPurchase() && shop.buyMerchantSlot(blank, "blank") == UNAVAILABLE
            && count() == 0, "Blank slot clickable");
        var noSlots = new StrategyOfferGenerator(cards, new DungeonRuntime(map), () -> SWORD,
            id -> false, new Random(1));
        var fallback = MerchantCatalog.standard(cards, new Random(1)).generate(noSlots);
        check(fallback[4].cardId().startsWith("U") && fallback[5].cardId().startsWith("U")
            && !fallback[4].equals(fallback[5]), "Common fallback");
    }

    private void testCatalog() {
        for (String id : List.of("weapon", "pair", "challenge", "m1", "missing")) {
            try {
                new MerchantCatalog(cards, List.of(new Item("bad", 1, Kind.STRATEGY, null, id)));
                throw new AssertionError("Illegal sale " + id);
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains(id), "Wrong validation");
            }
        }
        check(!shop.openMerchant(SHOP).success() && buy("red") == UNAVAILABLE, "Wrong room");
        enterShop();
        check(buy(null) == INVALID_ITEM && buy("missing") == INVALID_ITEM, "Unknown item");
        check(!dungeon.getState(SHOP).completed() && shop.finishMerchant().success(), "No-purchase exit");
        check(gold == 10 && debits == 0, "Charged invalid sale");
    }

    private void testPotions() {
        enterShop();
        check(shop.tryBuyMerchantItem("red", "click1") == SUCCESS, "Red");
        check(shop.tryBuyMerchantItem("red", "click1") == SUCCESS && debits == 1, "Duplicate");
        check(shop.tryBuyMerchantItem("blue", "click1") == UNAVAILABLE, "Conflicting request");
        check(buy("blue") == SUCCESS && gold == 0 && debits == 2, "Exact payment");
        check(buy("blue") == INSUFFICIENT_GOLD && debits == 2, "Insufficient");
        check(hp.signum() == 0 && mana.signum() == 0 && shop.getPotionCount(Kind.HP) == 1
            && shop.getPotionCount(Kind.MANA) == 1, "Only stored");
        maxHp = new BigDecimal("10.25");
        maxMana = new BigDecimal("11.75");
        onHeal = () -> check(!shop.usePotion(Kind.HP).success() && !shop.usePotion(Kind.MANA).success(),
            "Nested use");
        check(shop.usePotion(Kind.HP).success() && hp.compareTo(new BigDecimal("3.075")) == 0, "Red precision");
        check(shop.usePotion(Kind.MANA).success() && mana.compareTo(new BigDecimal("5.875")) == 0, "Blue precision");
        check(!shop.usePotion(Kind.HP).success() && !shop.usePotion(Kind.MANA).success(), "Empty bag");
    }

    private void testLimits() {
        enterShop();
        gold = 600;
        check(buy("E01") == UNAVAILABLE && gold == 600, "Missing electric");
        rejectC = true;
        check(buy("U01") == UNAVAILABLE && strategies.getAcquiredCount("U01") == 0, "Rejected batch");
        rejectC = false;
        failRefresh = true;
        throwsState(() -> buy("U05"));
        check(strategies.getAcquiredCount("U05") == 0 && gold == 600, "Refresh failure");
        failRefresh = false;
        for (String id : List.of("U01", "U05", "U08")) {
            int cap = id.equals("U01") ? 3 : id.equals("U05") ? 2 : 1;
            for (int n = 1; n <= cap; n++) {
                // 先模拟其他来源的成功提交，最后一份走实际单店付款。
                boolean acquired = n == cap ? buy(id) == SUCCESS
                    : strategies.submitMerchantStrategy(new MerchantCatalog.StrategySale(
                        strategies.merchantSelection(cards.getById(id)))).success();
                check(acquired && strategies.getAcquiredCount(id) == n
                    && strategies.getRemainingCount(id) == cap - n, "Count " + id);
            }
            int before = gold;
            check(buy(id) == UNAVAILABLE && gold == before, "Max paid");
        }
        gold = 0;
        check(buy("U08") == UNAVAILABLE && count() == 0, "Capped item counted as insufficient");
        check(!strategies.selectStrategyCard(eliteOffer.offerId(), "U08").success(), "Shop then elite");
        check(strategies.selectStrategyCard(eliteOffer.offerId(), "P02").success()
            && buy("P02") == UNAVAILABLE && count() == 0, "Elite then shop");
        var capped = shop.getMerchantShelf().stream().filter(slot -> slot.item().itemId().equals("P02"))
            .findFirst().orElseThrow();
        check(!capped.canBuy() && !capped.canAttemptPurchase() && capped.remaining() == 1, "Global cap");
        check(buy("F02") == INSUFFICIENT_GOLD && strategies.getAcquiredCount("F02") == 0, "Poor");
    }

    private void testLostEligibility(String id, boolean initialRead) {
        enterShop();
        gold = 0;
        for (int i = 1; i <= 4; i++) {
            check(buy(id) == INSUFFICIENT_GOLD && count() == i, "Valid failure " + i);
        }
        gold = 60;
        Runnable change = () -> {
            if (id.equals("U08")) {
                check(strategies.selectStrategyCard(eliteOffer.offerId(), id).success(), "Elite takes last copy");
            } else {
                secondary = false;
                for (WeaponKind kind : WeaponKind.values()) strategies.onInscriptionsChanged(kind);
            }
            gold = 0;
            failWeapon = true; // A recheck must not request another target.
        };
        if (initialRead) onBalance = change;
        else beforeSpend = change;
        PurchaseState result = shop.tryBuyMerchantItem(id, "fifth");
        System.out.println("FIX-19 " + id + (initialRead ? " balance" : " payment") + " result=" + result
            + " count=" + count() + " remaining=" + strategies.getRemainingCount(id) + " debits=" + debits);
        check(result == UNAVAILABLE && count() == 4 && debits == 0 && gold == 0, "Invalid fifth failure");
        check(effects.equals(id.equals("U08") ? List.of("U08") : List.of()), "Unexpected effects");
        check(initialRead ? savedAction == null : !savedAction.getAsBoolean(), "Stale payment");
        onBalance = () -> {};
        beforeSpend = () -> {};
        failWeapon = false;
        secondary = true;
        check(shop.tryBuyMerchantItem(id, "fifth") == UNAVAILABLE && count() == 4, "Replay");
        check(buy("U01") == PROMPT_PROVOKE_BOSS && count() == 5, "Next valid failure");
    }

    private void testLimitDuringPayment() {
        enterShop();
        gold = 60;
        beforeSpend = () -> check(strategies.selectStrategyCard(eliteOffer.offerId(), "U08").success(), "Race");
        check(buy("U08") == UNAVAILABLE && gold == 60 && debits == 0 && effects.equals(List.of("U08"))
            && strategies.getAcquiredCount("U08") == 1, "Revalidate before applying sale");
    }

    private String clearElite(int stage, int index) {
        RoomRef room = new RoomRef(stage, index);
        check(dungeon.enterRoom(room).success() && dungeon.onRoomCleared(room).success()
            && dungeon.claimRoomReward(room, () -> true).success(), "Elite " + room);
        return strategies.registerCurrentEliteReward();
    }

    private void testStaleFive() {
        // Route-A 第 1 层 1-3-5-6，第 2 层 1-2-4-6，第 3 层 1-3-5。
        secondary = false;
        check(dungeon.onRoomCleared(new RoomRef(1, 1)).success(), "Start");
        event(1, 3, RoomEventType.SMITH);
        combat(1, 5);
        String saved = clearElite(1, 6);
        check(dungeon.useFinalPortal(FINAL).success(), "Portal 1");
        secondary = true;
        for (WeaponKind kind : WeaponKind.values()) strategies.onInscriptionsChanged(kind);
        check(dungeon.onRoomCleared(new RoomRef(2, 1)).success(), "Stage 2");
        StrategyOffer first = strategies.drawPentagramFive(saved);
        check(first.cards().stream().map(StrategyCard::id).toList()
            .equals(List.of("L01", "F02", "U08", "S03", "P02")), "Expected five");
        combat(2, 2);
        StrategyOffer second = strategies.drawPentagramFive(clearElite(2, 4));
        check(strategies.selectStrategyCard(second.offerId(), "S03").success(), "Sword cap");
        event(2, 6, RoomEventType.REST);
        check(dungeon.useFinalPortal(new RoomRef(2, 6)).success(), "Portal 2");
        check(dungeon.onRoomCleared(new RoomRef(3, 1)).success(), "Stage 3");
        StrategyOffer third = strategies.drawPentagramFive(clearElite(3, 3));
        check(third.cards().stream().noneMatch(card -> card.id().equals("S03"))
            && strategies.selectStrategyCard(third.offerId(), "L01").success(), "Pair cap");
        RoomRef store = new RoomRef(3, 5);
        check(dungeon.enterRoom(store).success() && shop.openMerchant(store).success(), "Third shop");
        gold = 180;
        check(buy("U08") == SUCCESS && buy("F02") == SUCCESS && strategies.getOfferFailure(saved) == null,
            "One option left");
        check(strategies.redrawPentagramFive(first.offerId()) == null
            && strategies.drawPentagramFive(saved) == first, "Four stale cards cannot trigger redraw");
        check(buy("P02") == SUCCESS && gold == 0 && strategies.getOfferFailure(saved).contains(first.offerId()),
            "All choices stale");
        for (StrategyCard card : first.cards()) {
            check(!strategies.selectStrategyCard(first.offerId(), card.id()).success(), "Stale " + card.id());
        }
        check(strategies.drawPentagramFive(saved) == first && strategies.pendingEliteRewards(dungeon).containsValue(saved),
            "Do not discard or reroll");
        failWeapon = true;
        StrategyOffer replacement = strategies.redrawPentagramFive(first.offerId());
        check(replacement != null && replacement.guaranteedSynergy() == null && gold == 0
            && replacement.cards().stream().noneMatch(first.cards()::contains), "Free redraw after caps");
    }

    private void event(int stage, int number, RoomEventType type) {
        RoomRef room = new RoomRef(stage, number);
        check(dungeon.enterRoom(room).success() && dungeon.onRoomEventOpened(room, type).success()
            && dungeon.onRoomEventCompleted(room, type).success(), "Event " + room);
    }

    private void combat(int stage, int number) {
        RoomRef room = new RoomRef(stage, number);
        check(dungeon.enterRoom(room).success() && dungeon.onRoomCleared(room).success(), "Combat " + room);
    }

    private void testStrategies() {
        enterShop();
        rejectC = true;
        check(buy("attribute") == UNAVAILABLE && effects.isEmpty() && gold == 10, "Partial effect");
        check(calls.equals(List.of("B", "C", "undoC", "undoB")), "Rollback order");
        rejectC = false;
        failRefresh = true;
        throwsState(() -> buy("common"));
        check(gold == 10 && effects.isEmpty(), "Refresh leaked effect");
        failRefresh = false;
        beforeSpend = () -> secondary = false;
        check(buy("attribute") == UNAVAILABLE && gold == 10 && count() == 0
            && shop.getMerchantShelf().get(3).remaining() == 1, "Lost fire before callback");
        var lost = shop.getMerchantShelf().get(3);
        check(!lost.canBuy() && !lost.canAttemptPurchase() && shop.buyMerchantSlot(lost, "lost") == UNAVAILABLE
            && count() == 0, "Invalid element clickable");
        secondary = true;
        beforeSpend = () -> {};
        check(buy("attribute") == SUCCESS && buy("common") == SUCCESS, "Strategy purchase");
        check(effects.equals(List.of("fire", "u1")) && gold == 0 && refreshes == 2, "Wrong effects");
        check(strategies.drawPentagramFive(eliteOffer.rewardId()) == eliteOffer, "Lost elite offer");
        check(strategies.getPendingSynergy(SWORD) == SynergyType.POISON_FIRE
            && strategies.getOwnedSynergies().isEmpty(), "Changed pity");
    }

    private void testPaymentGuards() {
        enterShop();
        repeat = true;
        beforeSpend = () -> {
            check(buy("blue") == UNAVAILABLE && !shop.finishMerchant().success(), "Nested purchase");
            shop.closeMerchant();
        };
        check(buy("red") == SUCCESS && debits == 1 && shop.getMerchantStatus().visible(), "Outer payment");
        check(!savedAction.getAsBoolean() && mana.signum() == 0, "Delayed callback");
        check(shop.finishMerchant().success() && shop.openMerchant(SHOP).success(), "Reopen");
        beforeSpend = this::roundTrip;
        check(buy("blue") == UNAVAILABLE && debits == 1, "Stale credential");
    }

    private void roundTrip() {
        check(dungeon.enterRoom(ELITE).success() && dungeon.enterRoom(SHOP).success(), "Round trip");
    }

    private void testPendingDrops() {
        enterCompletedFinal();
        prompt();
        check(shop.triggerMerchantBossFight().success(), "Start");
        spawnOk = false;
        MerchantDropBundle first = shop.onMerchantBossDefeated(fightId, SNAPSHOT);
        check(!shop.onMerchantBattleCleared(fightId).success() && !dungeon.useFinalPortal(FINAL).success(),
            "Crossed before drops");
        check(!shop.retryMerchantDrops(fightId) && dungeon.isDoorsLocked(), "Failed retry unlocked");
        spawnOk = true;
        check(shop.retryMerchantDrops(fightId) && first == sent && dungeon.isPortalOpen(), "Lost clearance");
        check(dungeon.useFinalPortal(FINAL).success(), "Portal stuck");
        check(shop.retryMerchantDrops(fightId) && spawns == 3 && spawnedGroups == 1, "Respawn after transition");
    }

    private void testSpawnException() {
        fight();
        spawnOk = false;
        duringSpawn = () -> { throw new IllegalStateException("spawn failed"); };
        throwsState(() -> shop.onMerchantBossDefeated(fightId, SNAPSHOT));
        MerchantDropBundle first = sent;
        check(spawnedGroups == 0 && dungeon.isDoorsLocked(), "Failed spawn released gate");
        duringSpawn = () -> {};
        spawnOk = true;
        check(shop.retryMerchantDrops(fightId) && sent == first && dungeon.isDoorsLocked(), "Retry without clearance");
        check(shop.onMerchantBattleCleared(fightId).success() && !dungeon.isDoorsLocked(), "Clear after retry");
    }

    private void testLostResponse() {
        fight();
        duringSpawn = () -> { throw new IllegalStateException("lost"); };
        throwsState(() -> shop.onMerchantBossDefeated(fightId, SNAPSHOT));
        check(!shop.onMerchantBattleCleared(fightId).success() && dungeon.isDoorsLocked(), "Lost response unlocked");
        duringSpawn = () -> {};
        check(shop.retryMerchantDrops(fightId) && spawnedGroups == 1 && dungeon.getState(SHOP).completed(),
            "Lost pending clearance");
    }

    private void testPromptGuard() {
        enterShop();
        prompt();
        check(!dungeon.onRoomEventCompleted(SHOP, RoomEventType.SHOP).success(), "Map bypassed prompt");
        check(shop.openMerchant(SHOP).success() && buy("red") == AWAITING_CONFIRMATION && count() == 5, "Sixth failure");
        check(shop.cancelMerchantBossPrompt().success() && shop.finishMerchant().success(), "Zero spend");
    }

    private void testEmptyGuard() {
        enterShop();
        check(shop.finishMerchant().success() && dungeon.enterRoom(FINAL).success(), "Final");
        check(!dungeon.onRoomEventOpened(FINAL, RoomEventType.EMPTY_SHOP).success(), "Fake empty shop");
        check(shop.openMerchant(FINAL).success(), "Normal shop unavailable");
    }

    private void testPaymentGuard() {
        enterShop();
        beforeSpend = () -> check(!dungeon.onRoomEventCompleted(SHOP, RoomEventType.SHOP).success(), "Map bypassed payment");
        check(buy("red") == SUCCESS && shop.finishMerchant().success(), "Payment");
    }

    private void testClearGuard() {
        fight();
        shop.onMerchantBossDefeated(fightId, SNAPSHOT);
        check(!dungeon.finishMerchantBattle(SHOP, fightId).success(), "Map bypassed clearance");
        check(shop.onMerchantBattleCleared(fightId).success(), "Official clearance failed");
        check(dungeon.enterRoom(FINAL).success() && !dungeon.onRoomEventOpened(FINAL, RoomEventType.SHOP).success(),
            "Closed shop accepted trading");
    }

    private void testHiddenReplay() {
        enterShop();
        shop.closeMerchant();
        check(shop.tryBuyMerchantItem("red", "delayed") == UNAVAILABLE, "Hidden");
        shop.openMerchant(SHOP);
        check(shop.tryBuyMerchantItem("red", "delayed") == UNAVAILABLE && gold == 10 && hp.signum() == 0, "Hidden replay");
        check(shop.tryBuyMerchantItem("blue", "delayed") == UNAVAILABLE, "Changed item");
        check(shop.tryBuyMerchantItem("red", "new") == SUCCESS, "New request blocked");
    }

    private void testPromptReplay() {
        enterShop();
        prompt();
        check(shop.tryBuyMerchantItem("red", "ignored") == AWAITING_CONFIRMATION, "Prompt click");
        shop.cancelMerchantBossPrompt();
        shop.tryBuyMerchantItem("red", "ignored");
        check(count() == 0, "Prompt replay counted");
    }

    private void testNestedReplay() {
        enterShop();
        beforeSpend = () -> {
            check(shop.tryBuyMerchantItem("red", "outer") == UNAVAILABLE, "Same request reentry");
            check(shop.tryBuyMerchantItem("blue", "nested") == UNAVAILABLE, "Nested request");
        };
        check(shop.tryBuyMerchantItem("red", "outer") == SUCCESS, "Outer failed");
        check(shop.tryBuyMerchantItem("blue", "nested") == UNAVAILABLE && debits == 1, "Nested replay");
        check(shop.tryBuyMerchantItem("red", "outer") == SUCCESS && debits == 1, "Outer receipt lost");
    }

    private void testUnknown() {
        enterShop();
        afterSpend = () -> { throw new IllegalStateException("uncertain"); };
        throwsState(() -> buy("red"));
        check(buy("red") == UNAVAILABLE && !shop.finishMerchant().success(), "Uncertain payment replay");
        check(hp.signum() == 0 && shop.getPotionCount(Kind.HP) == 0 && !savedAction.getAsBoolean(), "Double grant");
    }

    private void testBalanceAtPayment() {
        enterShop();
        beforeSpend = () -> gold = 0;
        check(buy("red") == INSUFFICIENT_GOLD && count() == 1, "A rejected changed balance");
        check(debits == 0 && hp.signum() == 0 && !savedAction.getAsBoolean(), "Late callback after shortage");
    }

    private void testRestoreException() {
        enterShop();
        onHeal = () -> { throw new IllegalStateException("after restore"); };
        check(buy("red") == SUCCESS, "Buy before use");
        throwsState(() -> shop.usePotion(Kind.HP));
        check(!shop.usePotion(Kind.HP).success() && buy("blue") == UNAVAILABLE && gold == 4
            && hp.compareTo(new BigDecimal("3")) == 0, "Restore replay");
        check(count() == 0 && !shop.finishMerchant().success(), "Unknown restore treated as a normal failure");
    }

    private void testStrategyUncertain() {
        enterShop();
        afterSpend = () -> { throw new IllegalStateException("settlement lost"); };
        throwsState(() -> buy("common"));
        check(buy("common") == UNAVAILABLE && effects.equals(List.of("u1")) && refreshes == 1,
            "Strategy reapplied without confirmed charge");
    }

    private void testStrategyReentry() {
        enterShop();
        repeat = true;
        onApply = () -> check(buy("common") == UNAVAILABLE && !shop.finishMerchant().success(), "Batch reentry");
        check(shop.tryBuyMerchantItem("attribute", "a") == SUCCESS, "Outer strategy rejected");
        check(shop.tryBuyMerchantItem("attribute", "a") == SUCCESS && effects.size() == 1 && debits == 1,
            "Strategy payment replayed");
    }

    private int count() {
        return shop.getMerchantStatus().insufficientGoldCount();
    }

    private void prompt() {
        gold = 0;
        for (int i = 1; i <= 4; i++) {
            check(buy("red") == INSUFFICIENT_GOLD && count() == i, "Incorrect failure count");
        }
        check(buy("blue") == PROMPT_PROVOKE_BOSS && count() == 5, "Fifth click");
        check(shop.getMerchantStatus().state() == MerchantState.AWAITING_CONFIRMATION && starts == 0, "Auto battle");
    }

    private void testCounter() {
        enterShop();
        gold = 0;
        check(shop.tryBuyMerchantItem("red", "r") == INSUFFICIENT_GOLD, "First attempt");
        check(shop.tryBuyMerchantItem("red", "r") == INSUFFICIENT_GOLD && count() == 1, "Retry counted twice");
        check(buy("missing") == INVALID_ITEM && count() == 1, "Invalid click counted");
        shop.closeMerchant();
        check(buy("red") == UNAVAILABLE && count() == 1, "Closing reset count");
        check(shop.openMerchant(SHOP).success() && count() == 1, "Reopen reset count");
        gold = 10;
        rejectC = true;
        check(buy("common") == UNAVAILABLE && count() == 1, "Failed effect counted");
        check(buy("red") == SUCCESS && count() == 0, "Success did not reset");
        prompt();
        check(buy("red") == AWAITING_CONFIRMATION && count() == 5, "Repeat prompt");
        shop.closeMerchant();
        check(!shop.finishMerchant().success() && !shop.triggerMerchantBossFight().success(), "Hidden prompt");
        check(shop.openMerchant(SHOP).success() && buy("blue") == AWAITING_CONFIRMATION, "Lost prompt");
        check(shop.cancelMerchantBossPrompt().success() && count() == 0, "Cancel");
        check(!shop.triggerMerchantBossFight().success() && buy("red") == INSUFFICIENT_GOLD, "Canceled prompt");
    }

    private void testVisit() {
        enterShop();
        check(shop.finishMerchant().success() && shop.openMerchant(SHOP).success(), "Completed shop");
        gold = 0;
        check(buy("red") == INSUFFICIENT_GOLD, "Count setup");
        roundTrip();
        check(buy("red") == UNAVAILABLE && count() == 0, "Old visit survived");
        check(shop.openMerchant(SHOP).success(), "New visit");
        prompt();
        roundTrip();
        check(!shop.triggerMerchantBossFight().success(), "Old confirmation accepted");
        check(shop.openMerchant(SHOP).success() && count() == 0, "Prompt leaked");
        buy("red");
        check(dungeon.enterRoom(ELITE).success(), "Leave");
        shop.onMerchantRoomLeft(SHOP);
        check(count() == 0 && shop.getMerchantStatus().room() == null, "Explicit leave");
    }

    private void testFight() {
        enterShop();
        prompt();
        startOk = false;
        check(!shop.triggerMerchantBossFight().success() && !dungeon.isDoorsLocked(), "Failed start locked");
        check(!shop.getMerchantStatus().shopsClosed() && count() == 5, "False closure");
        startOk = true;
        duringStart = () -> check(!shop.triggerMerchantBossFight().success()
            && !shop.cancelMerchantBossPrompt().success(), "Nested start");
        check(shop.triggerMerchantBossFight().success() && starts == 2, "Start retry");
        check(!shop.triggerMerchantBossFight().success() && starts == 2, "Duplicate start");
        check(shop.getMerchantStatus().shopsClosed() && shop.getMerchantStatus().encounterId().equals(fightId),
            "Encounter ID");
        check(dungeon.isDoorsLocked() && dungeon.getCurrentRoom().type() == RoomType.SHOP, "Door/type");
        check(!shop.finishMerchant().success() && buy("blue") == SHOP_CLOSED, "Fight allowed trade");
        check(!dungeon.onRoomCleared(SHOP).success() && !dungeon.enterRoom(ELITE).success(), "Premature clear");
    }

    private void enterCompletedFinal() {
        enterShop();
        check(shop.finishMerchant().success() && dungeon.enterRoom(FINAL).success(), "Final shop");
        check(shop.openMerchant(FINAL).success() && shop.finishMerchant().success(), "Complete final");
        check(dungeon.isPortalOpen() && shop.openMerchant(FINAL).success(), "Reopen final");
    }

    private void testPortalLock() {
        enterCompletedFinal();
        prompt();
        startOk = false;
        check(!shop.triggerMerchantBossFight().success() && dungeon.isPortalOpen(), "Portal not restored");
        startOk = true;
        duringStart = () -> check(!dungeon.useFinalPortal(FINAL).success(), "Portal during start");
        check(shop.triggerMerchantBossFight().success(), "Final fight");
        check(dungeon.isDoorsLocked() && !dungeon.isPortalOpen() && dungeon.getState(FINAL).completed(), "Lost state");
        check(!dungeon.useFinalPortal(FINAL).success() && !dungeon.enterRoom(SHOP).success(), "Escaped fight");
        check(!dungeon.claimRoomReward(FINAL, () -> true).success(), "Ordinary reward during battle");
    }

    @Override public boolean startMerchantBoss(RoomRef room, String id) {
        starts++;
        duringStart.run();
        if (startOk) fightId = id;
        return startOk;
    }

    private static final PlayerResourceSnapshot SNAPSHOT = new PlayerResourceSnapshot(
        new BigDecimal("77"), new BigDecimal("100"), new BigDecimal("7.891"), new BigDecimal("21.03"));

    private void fight() {
        enterShop();
        prompt();
        check(shop.triggerMerchantBossFight().success(), "Start");
    }

    private void testDeathAndEmptyShop() {
        fight();
        check(shop.onMerchantBossDefeated("wrong", SNAPSHOT) == null && shop.onMerchantBossDefeated(fightId, null)
            == null && spawns == 0, "Invalid death");
        check(!shop.onMerchantBattleCleared(fightId).success()
            && !dungeon.finishMerchantBattle(SHOP, fightId).success(), "Cleared before death");
        check(shop.onMerchantStrategyOrbPickedUp(fightId) == null, "Early orb");
        duringSpawn = () -> {
            check(!shop.retryMerchantDrops(fightId) && !shop.onMerchantBattleCleared(fightId).success(), "Reentry");
            check(shop.onMerchantBossDefeated(fightId, null) == sent, "Death reentry changed bundle");
        };
        MerchantDropBundle drops = shop.onMerchantBossDefeated(fightId, SNAPSHOT);
        check(shop.getPotionCount(Kind.HP) == 0 && shop.getPotionCount(Kind.MANA) == 0, "Drops entered bag");
        check(drops == sent && drops.goldAmount() == 123 && spawns == 1, "Incorrect drop");
        check(drops.healPerRedOrb().compareTo(new BigDecimal("2.3")) == 0, "Red precision");
        check(drops.manaPerBlueOrb().compareTo(new BigDecimal("1.3139")) == 0, "Blue precision");
        check(drops.healPerRedOrb().multiply(BigDecimal.valueOf(MerchantDropBundle.RED_ORBS))
            .compareTo(new BigDecimal("11.5")) == 0, "Total red");
        check(drops.manaPerBlueOrb().multiply(BigDecimal.valueOf(MerchantDropBundle.BLUE_ORBS))
            .compareTo(new BigDecimal("6.5695")) == 0, "Total blue");
        check(shop.getMerchantStatus().state() == MerchantState.DEFEATED && dungeon.isDoorsLocked()
            && !dungeon.getState(SHOP).completed(), "Death unlocked early");
        check(!shop.finishMerchant().success() && !shop.onMerchantBattleCleared("wrong").success(), "Early finish");
        check(shop.onMerchantBattleCleared(fightId).success() && !dungeon.isDoorsLocked(), "Battle clear");
        check(dungeon.getState(SHOP).completed() && dungeon.getState(SHOP).eventCompleted()
            && !dungeon.getState(SHOP).rewardGranted() && gold == 0, "Wrong reward/room state");
        check(!shop.onMerchantBattleCleared(fightId).success(), "Duplicate clear");
        check(dungeon.enterRoom(FINAL).success() && shop.openMerchant(FINAL).success(), "Enter closed final");
        check(shop.getMerchantShelf().isEmpty(), "Empty store has no shelf");
        check(shop.getMerchantStatus().shopsClosed() && count() == 0 && buy("blue") == SHOP_CLOSED, "Closed sale");
        check(dungeon.getState(FINAL).eventType() == RoomEventType.EMPTY_SHOP && !dungeon.isPortalOpen(),
            "Empty opening finished event");
        shop.closeMerchant();
        check(!dungeon.isPortalOpen() && shop.finishMerchant().success() && dungeon.isPortalOpen(), "Empty exit");
        check(dungeon.useFinalPortal(FINAL).success(), "Stuck in empty shop");
        check(shop.onMerchantBossDefeated(fightId, SNAPSHOT) == drops && spawns == 1, "Repeated death in next room");
    }

    private void testFinalRecovery() {
        enterCompletedFinal();
        prompt();
        check(shop.triggerMerchantBossFight().success(), "Start final");
        PlayerResourceSnapshot full = new PlayerResourceSnapshot(BigDecimal.ONE, BigDecimal.ONE,
            BigDecimal.ZERO, BigDecimal.ZERO);
        MerchantDropBundle drops = shop.onMerchantBossDefeated(fightId, full);
        check(drops.healPerRedOrb().signum() == 0 && drops.manaPerBlueOrb().signum() == 0, "Full resources");
        check(!dungeon.isPortalOpen() && !dungeon.useFinalPortal(FINAL).success(), "Death opened portal");
        check(shop.onMerchantBattleCleared(fightId).success() && dungeon.isPortalOpen(), "Restore portal");
        check(dungeon.useFinalPortal(FINAL).success() && dungeon.isDoorsLocked(), "Next stage combat");
    }

    private void testUnfinishedFinal() {
        enterShop();
        check(shop.finishMerchant().success() && dungeon.enterRoom(FINAL).success()
            && shop.openMerchant(FINAL).success(), "Unfinished final setup");
        prompt();
        check(shop.triggerMerchantBossFight().success(), "Unfinished final start");
        check(shop.onMerchantBossDefeated(fightId, SNAPSHOT) != null && !dungeon.isPortalOpen(),
            "Death completed unfinished final");
        check(shop.onMerchantBattleCleared(fightId).success() && dungeon.getState(FINAL).eventCompleted()
            && dungeon.isPortalOpen(), "Unfinished final portal blocked");
        check(dungeon.useFinalPortal(FINAL).success(), "Unfinished final exit");
    }

    private void testFailedStartException() {
        enterCompletedFinal();
        prompt();
        duringStart = () -> { throw new IllegalStateException("world refused before creating boss"); };
        throwsState(() -> shop.triggerMerchantBossFight());
        check(dungeon.isPortalOpen() && !shop.getMerchantStatus().shopsClosed()
            && shop.getMerchantStatus().state() == MerchantState.AWAITING_CONFIRMATION, "Start exception leaked");
        check(shop.cancelMerchantBossPrompt().success() && count() == 0, "Prompt stuck after failed start");
    }

    private void testDropRetryAndOrb() {
        fight();
        spawnOk = false;
        MerchantDropBundle original = shop.onMerchantBossDefeated(fightId, SNAPSHOT);
        check(original == sent && spawns == 1 && shop.onMerchantStrategyOrbPickedUp(fightId) == null, "Spawn failure");
        PlayerResourceSnapshot later = new PlayerResourceSnapshot(BigDecimal.ONE, BigDecimal.TEN,
            BigDecimal.ZERO, BigDecimal.TEN);
        check(shop.onMerchantBossDefeated(fightId, later) == original && spawns == 1, "Death recalculated");
        check(!shop.retryMerchantDrops("bad") && !shop.retryMerchantDrops(fightId) && spawns == 2, "Failed retry");
        spawnOk = true;
        check(shop.retryMerchantDrops(fightId) && sent == original && spawns == 3, "Retry changed bundle");
        check(shop.retryMerchantDrops(fightId) && spawns == 3 && spawnedGroups == 1, "Duplicate drops");
        check(shop.onMerchantStrategyOrbPickedUp("wrong") == null, "Forged orb");
        failWeapon = true;
        throwsState(() -> shop.onMerchantStrategyOrbPickedUp(fightId));
        failWeapon = false;
        StrategyOffer offer = shop.onMerchantStrategyOrbPickedUp(fightId);
        check(offer != null && shop.onMerchantStrategyOrbPickedUp(fightId) == offer
            && strategies.onMerchantStrategyOrbPickedUp(fightId) == offer, "Orb not cached");
        check(offer.guaranteedSynergy() == null && offer.cards().stream().map(StrategyCard::id).toList()
            .equals(List.of("m3", "m1", "m4", "m5", "m2")), "Wrong exclusive five");
        check(strategies.selectStrategyCard(offer.offerId(), "m1").success() && effects.equals(List.of("m1")),
            "Orb submission");
        check(shop.onMerchantStrategyOrbPickedUp(fightId) == null
            && !strategies.selectStrategyCard(offer.offerId(), "m1").success(), "Repeated grant");
        check(strategies.drawPentagramFive(eliteOffer.rewardId()) == eliteOffer
            && strategies.getPendingSynergy(SWORD) == SynergyType.POISON_FIRE, "Orb affected ordinary offer");
    }

    private void testRunIsolation(DungeonMap map) {
        fight();
        duringSpawn = () -> { throw new IllegalStateException("response lost"); };
        throwsState(() -> shop.onMerchantBossDefeated(fightId, SNAPSHOT));
        MerchantDropBundle original = sent;
        duringSpawn = () -> {};
        check(shop.retryMerchantDrops(fightId) && sent == original && spawnedGroups == 1, "Ambiguous spawn");
        MerchantTest fresh = new MerchantTest(map);
        fresh.enterShop();
        check(!fresh.shop.getMerchantStatus().shopsClosed() && fresh.count() == 0
            && !fresh.dungeon.isDoorsLocked(), "State leaked to fresh run");
        check(fresh.shop.onMerchantBossDefeated(fightId, SNAPSHOT) == null
            && !fresh.shop.retryMerchantDrops(fightId) && fresh.shop.onMerchantStrategyOrbPickedUp(fightId) == null
            && fresh.strategies.onMerchantStrategyOrbPickedUp(fightId) == null, "Foreign encounter");
        fresh.prompt();
        check(fresh.shop.triggerMerchantBossFight().success() && !fresh.fightId.equals(fightId), "ID reused");
        check(fresh.shop.onMerchantBossDefeated(fightId, SNAPSHOT) == null && fresh.spawns == 0, "Old ID accepted");
    }

    @Override public boolean spawnMerchantDrops(RoomRef room, String id, MerchantDropBundle drops) {
        check(id.equals(fightId) && room.equals(dungeon.getCurrentRoomRef()), "Wrong spawn target");
        spawns++;
        sent = drops;
        if (spawnOk && spawnedGroups == 0) spawnedGroups++;
        duringSpawn.run();
        return spawnOk;
    }

    private StrategyPreparation prepare(EffectOwner owner, List<StrategyApplication> list) {
        int before = effects.size();
        return new StrategyPreparation(true, "", new PreparedStrategyBatch() {
            @Override public ActionResult apply() {
                calls.add(owner.name());
                onApply.run();
                for (StrategyApplication app : list) {
                    if (app.card().effectOwner() == owner) effects.add(app.card().id());
                }
                return new ActionResult(owner != EffectOwner.C || !rejectC, "test");
            }

            @Override public void rollback() {
                calls.add("undo" + owner);
                while (effects.size() > before) effects.removeLast();
            }
        });
    }

    @Override public int getGold() { onBalance.run(); return gold; }

    @Override public boolean trySpendGold(int amount, BooleanSupplier action) {
        savedAction = action;
        beforeSpend.run();
        if (gold < amount || !action.getAsBoolean()) return false;
        if (repeat) check(!action.getAsBoolean(), "Callback reused");
        afterSpend.run();
        gold -= amount;
        debits++;
        return true;
    }

    @Override public PlayerResourceSnapshot getResourceSnapshot() {
        return new PlayerResourceSnapshot(hp, maxHp, mana, maxMana);
    }

    @Override public void restoreHp(BigDecimal amount) { hp = hp.add(amount); onHeal.run(); }
    @Override public void restoreMana(BigDecimal amount) { mana = mana.add(amount); }
    @Override public int getUpgradeCount(WeaponKind kind, String id) { throw new AssertionError(); }
    @Override public WeaponPanel getWeaponPanel(WeaponKind kind) { throw new AssertionError(); }
    @Override public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> items) {
        throw new AssertionError();
    }
    @Override public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> items) {
        throw new AssertionError();
    }

    private static void throwsState(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Missing exception");
        } catch (IllegalStateException expected) {
            checks++;
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
}
