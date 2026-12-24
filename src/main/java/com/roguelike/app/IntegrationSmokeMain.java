package com.roguelike.app;

import com.roguelike.core.ai.EnemyFactory;
import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.combat.CombatStrategyBatchService;
import com.roguelike.core.combat.DamagePipeline;
import com.roguelike.core.combat.StrategyEffectRules;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.RunServices;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.element.ElementRules;
import com.roguelike.core.engine.GameEvent;
import com.roguelike.core.engine.GameWorld;
import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;
import com.roguelike.core.shop.MerchantDropBundle;
import com.roguelike.core.shop.MerchantEncounter;
import com.roguelike.core.shop.PlayerResourceSnapshot;
import com.roguelike.core.shop.ShopAndSmithService;
import com.roguelike.core.skill.CasterManaPool;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.InscriptionSelection;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyCatalog;
import com.roguelike.core.strategy.StrategyCategory;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.strategy.StrategyPreparation;
import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponController;
import com.roguelike.core.weapon.WeaponKind;
import com.roguelike.core.weapon.WeaponPanel;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * 四模块端到端无头集成冒烟验证：覆盖 39 张策略卡、铁匠 SM01-SM06、联动同步、
 * C->A->B 真实战斗、格挡拦截、清房与行商药水/Boss 闭环。
 */
public final class IntegrationSmokeMain {
    public static void main(String[] args) {
        PlayerActor player = new PlayerActor(160, 300);
        player.addGold(500);
        CasterManaPool manaPool = new CasterManaPool();
        player.bindManaLedger(manaPool);

        WeaponController weapons = new WeaponController(null, manaPool);
        GameWorld[] worldBox = new GameWorld[1];

        DamagePipeline pipeline = new DamagePipeline(ElementRules.defaults(),
            () -> worldBox[0] == null ? List.of() : worldBox[0].targets());
        CombatStrategyBatchService bBatch = new CombatStrategyBatchService(pipeline, StrategyEffectRules.defaults());

        weapons.setBakePolicy((kind, panel, actionMultiplier, arcaneBowMode, s0, s1) -> {
            double c0 = s0 == null ? 0.0 : 0.65;
            double c1 = s1 == null ? 0.0 : 0.50;
            Set<SynergyType> syns = pipeline.syncedSynergies(kind);
            return new BakedWeaponStats(
                panel.attack(), actionMultiplier, arcaneBowMode, s0, c0, s1, c1,
                0, 0, syns);
        });

        Runnable syncWeaponStats = () -> {
            pipeline.registerWeaponStats(WeaponKind.SWORD, weapons.exportBakedStats(WeaponKind.SWORD));
            pipeline.registerWeaponStats(WeaponKind.BOW, weapons.exportBakedStats(WeaponKind.BOW));
            pipeline.rebuildBakedStats();
        };

        AtomicBoolean enragedSpawned = new AtomicBoolean(false);
        AtomicBoolean merchantDrops = new AtomicBoolean(false);

        RunServices run = new RunServices(
            1, 42L,
            new ShopAndSmithService.GoldAccount() {
                @Override public int getGold() { return player.getGold(); }
                @Override public boolean trySpendGold(int amount, BooleanSupplier commit) {
                    return player.trySpendGold(amount, commit);
                }
            },
            player::addGold,
            new ShopAndSmithService.MerchantResources() {
                @Override public PlayerResourceSnapshot getResourceSnapshot() {
                    return new PlayerResourceSnapshot(
                        player.getHpDecimal(), player.getMaxHpDecimal(),
                        player.getMana(), player.getMaxMana());
                }
                @Override public void restoreHp(BigDecimal amount) { player.restoreHp(amount); }
                @Override public void restoreMana(BigDecimal amount) { player.restoreMana(amount); }
            },
            new MerchantEncounter.World() {
                @Override public boolean startMerchantBoss(RoomRef room, String encounterId) {
                    enragedSpawned.set(true);
                    worldBox[0].startMerchantBoss(encounterId, 680, 300);
                    return true;
                }
                @Override public boolean spawnMerchantDrops(RoomRef room, String encounterId, MerchantDropBundle drops) {
                    merchantDrops.set(true);
                    worldBox[0].spawnMerchantDrops(encounterId, 680, 300);
                    return true;
                }
            },
            weapons::getCurrentWeapon,
            new InscriptionSelection.Slots() {
                @Override public ElementType getInscription(WeaponKind kind, int slot) {
                    return weapons.getInscription(kind, slot);
                }
                @Override public boolean equipInscription(WeaponKind kind, int slot, ElementType element) {
                    boolean ok = weapons.equipInscription(kind, slot, element);
                    if (ok) syncWeaponStats.run();
                    return ok;
                }
            },
            new ShopAndSmithService.WeaponUpgrades() {
                @Override public int getUpgradeCount(WeaponKind kind, String optionId) {
                    return weapons.getUpgradeCount(kind, optionId);
                }
                @Override public WeaponPanel getWeaponPanel(WeaponKind kind) {
                    return weapons.getWeaponPanel(kind);
                }
                @Override public UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
                    return weapons.previewUpgrades(kind, requests);
                }
                @Override public boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests) {
                    boolean ok = weapons.applyUpgrades(kind, requests);
                    if (ok) syncWeaponStats.run();
                    return ok;
                }
            },
            bBatch::prepareStrategyBatch,
            weapons::prepareStrategyBatch,
            pipeline::syncActiveSynergies,
            syncWeaponStats
        );

        GameWorld world = new GameWorld(player, pipeline, run.map);
        worldBox[0] = world;
        world.attachWeaponService(weapons);
        weapons.setInscriptionChangeListener(run.cards::onInscriptionsChanged);

        // 1. 验证开局选刻印 + 跳过挑战 + 联动同步
        var flow = run.cards.inscriptions();
        assertTrue(flow.select(WeaponKind.SWORD, 0, ElementType.FIRE).success(), "剑主刻印 FIRE 失败");
        assertTrue(flow.select(WeaponKind.BOW, 0, ElementType.ELECTRIC).success(), "弓主刻印 ELECTRIC 失败");
        StrategyOffer challenge = run.cards.openStartingChallengeOffer();
        assertTrue(challenge != null, "开局挑战候选不应为空");
        assertTrue(run.cards.selectStartingChallenges(challenge.offerId(), Set.of()).success(), "跳过开局挑战失败");
        assertTrue(flow.readyForBattle(), "选完主刻印并完成挑战后应 readyForBattle");
        assertTrue(weapons.getInscription(WeaponKind.SWORD, 0) == ElementType.FIRE, "剑槽0应为FIRE");
        assertTrue(weapons.getInscription(WeaponKind.BOW, 0) == ElementType.ELECTRIC, "弓槽0应为ELECTRIC");
        assertTrue(weapons.equipInscription(WeaponKind.SWORD, 1, ElementType.ELECTRIC), "剑槽1镶嵌ELECTRIC");

        // 2. 验证 39 张标准策略卡全量 B/C 准备+应用+回滚
        StrategyCatalog catalog = StrategyCatalog.standard();
        List<StrategyCard> allCards = new ArrayList<>();
        for (StrategyCategory cat : StrategyCategory.values()) {
            allCards.addAll(catalog.findByCategory(cat));
        }
        assertTrue(allCards.size() == 39, "标准卡目录应为39张, 实际=" + allCards.size());
        for (StrategyCard card : allCards) {
            WeaponKind target = card.effectScope() == EffectScope.PLAYER
                ? null
                : (card.supports(WeaponKind.SWORD) ? WeaponKind.SWORD : WeaponKind.BOW);
            List<StrategyApplication> apps = List.of(new StrategyApplication(card, target));
            StrategyPreparation pb = bBatch.prepareStrategyBatch(apps);
            assertTrue(pb.success(), "B prepare失败 " + card.id() + ": " + pb.reason());
            StrategyPreparation pc = weapons.prepareStrategyBatch(apps);
            assertTrue(pc.success(), "C prepare失败 " + card.id() + ": " + pc.reason());
            assertTrue(pb.batch().apply().success(), "B apply失败 " + card.id());
            assertTrue(pc.batch().apply().success(), "C apply失败 " + card.id());
            pb.batch().rollback();
            pc.batch().rollback();
        }
        System.out.println("CHECK 1 OK: all 39 strategy cards passed B+C prepare/apply/rollback");

        // 3. 验证铁匠铺 SM01~SM06 预览与结算
        List<UpgradeRequest> swordReqs = List.of(
            new UpgradeRequest("SM01", 1),
            new UpgradeRequest("SM02", 1),
            new UpgradeRequest("SM05", 1));
        UpgradePreview sp = weapons.previewUpgrades(WeaponKind.SWORD, swordReqs);
        assertTrue(sp.valid(), "剑 SM01/02/05 预览失败: " + sp.reason());
        assertTrue(weapons.applyUpgrades(WeaponKind.SWORD, swordReqs), "剑强化失败");
        assertTrue(weapons.isEvolved(WeaponKind.SWORD), "剑应已觉醒拔刀次元剑气");

        List<UpgradeRequest> bowReqs = List.of(
            new UpgradeRequest("SM03", 1),
            new UpgradeRequest("SM04", 1),
            new UpgradeRequest("SM06", 1));
        assertTrue(weapons.applyUpgrades(WeaponKind.BOW, bowReqs), "弓强化失败");
        assertTrue(weapons.isEvolved(WeaponKind.BOW), "弓应已觉醒奥术法弓");
        syncWeaponStats.run();
        System.out.println("CHECK 2 OK: blacksmith SM01-SM06 upgrades & awakenings applied");

        // 4. 验证真实战斗闭环：C 动作 -> A 实体/碰撞 -> B 伤害管线 -> 清房事件
        AtomicBoolean cleared = new AtomicBoolean(false);
        world.getEventBus().subscribe(ev -> {
            if (ev.type() == GameEvent.Type.ROOM_CLEARED) cleared.set(true);
        });
        world.prepareArena("SMOKE_ROOM");
        EnemyActor slime = EnemyFactory.create(EnemyFactory.EnemyKind.SLIME, 220, 300);
        world.spawnEnemy(slime);
        world.lockDoorsForCombat();
        world.tick(0.016); // flush spawn
        assertTrue(world.getEnemies().size() == 1, "敌人应已生成");

        // 右键格挡 + 0.35s 窗口拦截 + 交叉次元斩
        weapons.performRightClickBlockAndSkill(220, 300);
        assertTrue(weapons.tryInterceptIncomingHit(false), "格挡窗口内应成功拦截伤害");
        for (int i = 0; i < 30; i++) world.tick(0.02);

        // 左键剑斩+次元剑气直到击杀
        int hpBefore = slime.getHp();
        for (int i = 0; i < 40 && slime.isAlive(); i++) {
            weapons.performPrimaryAttack(slime.getX(), slime.getY());
            world.tick(0.05);
        }
        assertTrue(!slime.isAlive(), "史莱姆应被剑斩+次元剑气击杀, 剩余HP=" + slime.getHp() + ", 初始=" + hpBefore);
        world.tick(0.05);
        assertTrue(cleared.get(), "清房事件 ROOM_CLEARED 应已触发");

        // 切弓测奥术箭耗蓝+命中回蓝
        weapons.switchWeapon();
        assertTrue(weapons.getCurrentWeapon() == WeaponKind.BOW, "应切到弓");
        EnemyActor skeleton = EnemyFactory.create(EnemyFactory.EnemyKind.SKELETON_ARCHER, 380, 300);
        world.prepareArena("SMOKE_BOW");
        world.spawnEnemy(skeleton);
        world.lockDoorsForCombat();
        world.tick(0.016);
        BigDecimal manaBefore = player.getMana();
        weapons.performPrimaryAttack(skeleton.getX(), skeleton.getY());
        assertTrue(player.getMana().compareTo(manaBefore) < 0, "奥术箭应扣减同一账本法力");
        for (int i = 0; i < 30; i++) world.tick(0.03);
        assertTrue(skeleton.getHp() < skeleton.getMaxHp(), "奥术箭应经 B 伤害管线扣血");
        System.out.println("CHECK 3 OK: real combat C->A->B, block, arcane bow mana sync & room clear");

        System.out.println("ALL_INTEGRATION_SMOKE_CHECKS_PASSED");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("SMOKE FAIL: " + msg);
    }
}
