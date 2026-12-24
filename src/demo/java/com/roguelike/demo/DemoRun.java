package com.roguelike.demo;

import com.roguelike.core.common.*;
import com.roguelike.core.dungeon.*;
import com.roguelike.core.shop.*;
import com.roguelike.core.strategy.*;
import com.roguelike.core.weapon.*;
import com.roguelike.ui.Expedition;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.BooleanSupplier;

/** 仅演示使用。替代 A 的清场和资源、B/C 的策略批次及 C 的武器存储。 */
final class DemoRun implements Expedition.Host, ShopAndSmithService.GoldAccount,
        ShopAndSmithService.MerchantResources, ShopAndSmithService.WeaponUpgrades,
        InscriptionSelection.Slots, MerchantEncounter.World {
    final DungeonService map;
    final StrategyOfferGenerator cards;
    final ShopAndSmithService shop;
    final RestRoomService rest;
    private int gold = 30;
    private final BigDecimal max = new BigDecimal("100");
    private BigDecimal hp = max, mana = max;
    private WeaponKind weapon = WeaponKind.SWORD;
    private final Set<RoomRef> entered = new HashSet<>();
    private final ElementType[][] slots = new ElementType[2][2];
    private final Map<String,Integer> counts = new HashMap<>();
    private String dropId;
    private StrategyOffer orb;

    DemoRun(long seed) {
        map = new DungeonService("route-a", seed);
        map.initAct(1);
        var run = map.runtime();
        var catalog = StrategyCatalog.standard();
        var encounter = new MerchantEncounter(run, this);
        StrategyBatchPreparer mock = selections -> new StrategyPreparation(true, "", new PreparedStrategyBatch() {
            public ActionResult apply() { return new ActionResult(true, ""); }
            public void rollback() { /* 演示不写入 B/C 效果 */ }
        });
        Runnable panel = () -> { /* 面板按需读取 */ };
        cards = new StrategyOfferGenerator(catalog, run, this::weapon, encounter::canPickUpOrb,
            new Random(seed), this, mock, mock, panel);
        map.bindRewards(amount -> gold += amount, cards);
        shop = new ShopAndSmithService(run, UpgradeCatalog.standard(), this, this, panel,
            MerchantCatalog.standard(catalog, new Random(seed + 1)), this, cards, encounter, this);
        rest = new RestRoomService(run, this, amount -> gold += amount, this, cards, panel);
    }

    public String label() { return "独立演示   /   战斗、资源及武器为模拟，策略效果未接入"; }
    public WeaponKind weapon() { return weapon; }
    public void switchTo(WeaponKind kind) { weapon = kind; }
    public void entered(Room room) {
        if (entered.add(new RoomRef(room.stage(), room.roomIndex()))
                && (room.type() == RoomType.REST || room.type() == RoomType.SHOP)) mana = max;
    }
    public boolean demoBattle() { return true; }
    public ActionResult clear(RoomRef here) {
        var merchant = shop.getMerchantStatus();
        if (merchant.state() == MerchantState.FIGHTING) {
            String id = merchant.encounterId();
            shop.onMerchantBossDefeated(id, getResourceSnapshot());
            var result = shop.onMerchantBattleCleared(id);
            if (result.success()) orb = shop.onMerchantStrategyOrbPickedUp(id);
            return result;
        }
        var result = map.onRoomCleared(here);
        if (result.success()) {
            hp = hp.subtract(BigDecimal.valueOf(16)).max(BigDecimal.ONE);
            mana = mana.subtract(BigDecimal.valueOf(24)).max(BigDecimal.ZERO);
        }
        return result;
    }
    public boolean startMerchantBoss(RoomRef room, String id) { return true; }
    public boolean spawnMerchantDrops(RoomRef room, String id, MerchantDropBundle drops) {
        if (!id.equals(dropId)) {
            gold += drops.goldAmount();
            restoreHp(drops.healPerRedOrb().multiply(BigDecimal.valueOf(MerchantDropBundle.RED_ORBS)));
            restoreMana(drops.manaPerBlueOrb().multiply(BigDecimal.valueOf(MerchantDropBundle.BLUE_ORBS)));
            dropId = id;
        }
        return true;
    }
    public StrategyOffer orb() { return orb; }
    public int getGold() { return gold; }
    public boolean trySpendGold(int amount, BooleanSupplier action) {
        if (gold < amount || !action.getAsBoolean()) return false;
        gold -= amount;
        return true;
    }
    public PlayerResourceSnapshot getResourceSnapshot() { return new PlayerResourceSnapshot(hp,max,mana,max); }
    public void restoreHp(BigDecimal amount) { hp = hp.add(amount).min(max); }
    public void restoreMana(BigDecimal amount) { mana = mana.add(amount).min(max); }
    public ElementType getInscription(WeaponKind kind, int index) { return slots[kind.ordinal()][index]; }
    public boolean equipInscription(WeaponKind kind, int index, ElementType element) {
        if (element == null || getInscription(kind, 1-index) == element) return false;
        slots[kind.ordinal()][index] = element;
        cards.onInscriptionsChanged(kind);
        return true;
    }
    public int getUpgradeCount(WeaponKind kind, String id) { return counts.getOrDefault(kind + id, 0); }
    private WeaponPanel panel(WeaponKind kind, Map<String,Integer> data) {
        int base = kind == WeaponKind.SWORD ? 19 : 17;
        return new WeaponPanel(base + 3 * data.getOrDefault(kind+"SM01",0),
            1 + .1 * data.getOrDefault(kind+"SM02",0), .05 * data.getOrDefault(kind+"SM03",0),
            1 + .1 * data.getOrDefault(kind+"SM04",0));
    }
    public WeaponPanel getWeaponPanel(WeaponKind kind) { return panel(kind, counts); }
    private Map<String,Integer> proposed(WeaponKind kind, List<UpgradeRequest> requests) {
        var next = new HashMap<>(counts);
        for (var r : requests) next.merge(kind + r.optionId(), r.quantity(), Integer::sum);
        return next;
    }
    public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
        return new UpgradePreview(true, "", getWeaponPanel(kind), panel(kind, proposed(kind, requests)));
    }
    public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
        counts.putAll(proposed(kind, requests));
        return true;
    }
}
