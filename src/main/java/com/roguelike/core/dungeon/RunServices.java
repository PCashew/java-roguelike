package com.roguelike.core.dungeon;

import com.roguelike.core.common.SynergyType;
import com.roguelike.core.shop.*;
import com.roguelike.core.strategy.*;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** 每局只创建一次。调用方随后将 C 的刻印通知接到 cards::onInscriptionsChanged。 */
public final class RunServices {
    public final DungeonService map;
    public final StrategyOfferGenerator cards;
    public final ShopAndSmithService shop;
    public final RestRoomService rest;

    public RunServices(int act, long seed, ShopAndSmithService.GoldAccount gold, IntConsumer addGold,
                       ShopAndSmithService.MerchantResources resources, MerchantEncounter.World world,
                       Supplier<WeaponKind> currentWeapon, InscriptionSelection.Slots slots,
                       ShopAndSmithService.WeaponUpgrades upgrades, StrategyBatchPreparer prepareB,
                       StrategyBatchPreparer prepareC, BiConsumer<WeaponKind, Set<SynergyType>> syncActive,
                       Runnable rebuildBakedStats) {
        map = new DungeonService("route-a", seed);
        map.initAct(act);
        var run = map.runtime();
        var catalog = StrategyCatalog.standard();
        var encounter = new MerchantEncounter(run, world);
        Runnable refresh = () -> {
            syncWeapons(syncActive);
            rebuildBakedStats.run();
        };
        cards = new StrategyOfferGenerator(catalog, run, currentWeapon, encounter::canPickUpOrb,
            new Random(seed), slots, prepareB, prepareC, refresh);
        map.bindRewards(addGold, cards);
        shop = new ShopAndSmithService(run, UpgradeCatalog.standard(), gold, upgrades, refresh,
            MerchantCatalog.standard(catalog, new Random(seed + 1)), resources, cards, encounter, slots);
        rest = new RestRoomService(run, resources, addGold, slots, cards, refresh);
    }

    private void syncWeapons(BiConsumer<WeaponKind, Set<SynergyType>> syncActive) {
        for (WeaponKind kind : WeaponKind.values()) {
            var active = cards.getActiveSynergy(kind);
            syncActive.accept(kind, active == null ? Set.of() : Set.of(active));
        }
    }
}
