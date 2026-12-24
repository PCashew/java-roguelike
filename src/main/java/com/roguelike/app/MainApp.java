package com.roguelike.app;

import com.roguelike.core.ai.EnemyFactory;
import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.combat.CombatStrategyBatchService;
import com.roguelike.core.combat.DamagePipeline;
import com.roguelike.core.combat.StrategyEffectRules;
import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.Room;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.RunServices;
import com.roguelike.core.element.ElementRules;
import com.roguelike.core.engine.AssetCatalog;
import com.roguelike.core.engine.FloatingText;
import com.roguelike.core.engine.GameEvent;
import com.roguelike.core.engine.GameWorld;
import com.roguelike.core.entity.BossActor;
import com.roguelike.core.entity.DestructibleObstacle;
import com.roguelike.core.entity.EnemyActor;
import com.roguelike.core.entity.PlayerActor;
import com.roguelike.core.entity.ProjectileEntity;
import com.roguelike.core.entity.RecoveryParticle;
import com.roguelike.core.shop.MerchantCatalog;
import com.roguelike.core.shop.MerchantDropBundle;
import com.roguelike.core.shop.MerchantEncounter;
import com.roguelike.core.shop.MerchantState;
import com.roguelike.core.shop.PlayerResourceSnapshot;
import com.roguelike.core.shop.ShopAndSmithService;
import com.roguelike.core.skill.CasterManaPool;
import com.roguelike.core.strategy.InscriptionSelection;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponActionType;
import com.roguelike.core.weapon.WeaponController;
import com.roguelike.core.weapon.WeaponKind;
import com.roguelike.core.weapon.WeaponPanel;
import com.roguelike.ui.Expedition;
import java.math.BigDecimal;
import java.net.URL;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.media.AudioClip;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

/**
 * 星界远征四模块整合启动入口：
 * A（实体/AI/碰撞/GameWorld/素材）+ B（伤害管线/元素反应/联动）
 * + C（武器/格挡/法力/铁匠）+ D（地图/39张策略卡/商店/铁匠/篝火/Expedition UI）。
 */
public final class MainApp extends Application {
    private static final double VIEW_W = 860.0;
    private static final double VIEW_H = 520.0;

    private Stage stage;
    private RunSession session;
    private final AssetStore assets = new AssetStore();

    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        primaryStage.setTitle("星界远征 · 四模块整合版");
        primaryStage.setMinWidth(1220);
        primaryStage.setMinHeight(780);
        startNewRun();
        primaryStage.show();
    }

    @Override
    public void stop() {
        if (session != null) session.dispose();
        assets.stopBgm();
    }

    private void startNewRun() {
        if (session != null) session.dispose();
        session = new RunSession(assets, this::startNewRun);
        Scene scene = new Scene(session.root, 1280, 820);
        session.bindSceneInput(scene);
        stage.setScene(scene);
        assets.playBgm(AssetCatalog.BgmTrack.DAOZHONG);
    }

    public static void main(String[] args) {
        launch(args);
    }

    // ------------------------------------------------------------------
    // 单局四模块装配与实时战斗循环
    // ------------------------------------------------------------------

    private static final class RunSession {
        private final AssetStore assets;
        private final PlayerActor player;
        private final CasterManaPool manaPool;
        private final WeaponController weapons;
        private final DamagePipeline pipeline;
        private final CombatStrategyBatchService bBatch;
        private final RunServices run;
        private final GameWorld world;
        private final Expedition ui;
        private final StackPane root = new StackPane();

        private final Canvas canvas = new Canvas(VIEW_W, VIEW_H);
        private final StackPane arenaPane = new StackPane(canvas);
        private final Set<KeyCode> pressedKeys = new HashSet<>();
        private final Set<RoomRef> spawnedRooms = new HashSet<>();

        private AnimationTimer timer;
        private long lastNanos = -1L;
        private double animClock = 0.0;
        private double uiSyncTimer = 0.0;
        private double mouseWorldX = GameWorld.ARENA_WIDTH * 0.65;
        private double mouseWorldY = GameWorld.ARENA_HEIGHT * 0.5;
        private int playerFacingRow = 2; // 0下 1左 2右 3上
        private boolean mousePrimaryHeld = false;
        private StrategyOffer merchantOrb;
        private String activeMerchantEncounterId;
        private boolean merchantFightActive = false;
        private boolean defeatedBannerShown = false;
        private boolean bossVictoryShown = false;
        private double bossVictoryTimer = 0.0;

        RunSession(AssetStore assets, Runnable restartCallback) {
            this.assets = assets;
            this.player = new PlayerActor(160.0, GameWorld.ARENA_HEIGHT * 0.5);
            this.player.addGold(180); // 初始赠金，方便答辩直接体验商店与铁匠铺
            this.manaPool = new CasterManaPool();
            this.player.bindManaLedger(manaPool);

            this.weapons = new WeaponController(null, manaPool);
            GameWorld[] worldRef = new GameWorld[1];

            this.pipeline = new DamagePipeline(ElementRules.defaults(),
                () -> worldRef[0] == null ? List.of() : worldRef[0].targets());
            this.bBatch = new CombatStrategyBatchService(pipeline, StrategyEffectRules.defaults());

            this.weapons.setBakePolicy((kind, panel, actionMultiplier, arcaneBowMode, s0, s1) -> {
                double c0 = s0 == null ? 0.0 : 0.65;
                double c1 = s1 == null ? 0.0 : 0.50;
                Set<SynergyType> syns = pipeline.syncedSynergies(kind);
                return new BakedWeaponStats(
                    panel.attack(), actionMultiplier, arcaneBowMode, s0, c0, s1, c1,
                    0, 0, syns);
            });

            Runnable syncStats = () -> {
                pipeline.registerWeaponStats(WeaponKind.SWORD, weapons.exportBakedStats(WeaponKind.SWORD));
                pipeline.registerWeaponStats(WeaponKind.BOW, weapons.exportBakedStats(WeaponKind.BOW));
                pipeline.rebuildBakedStats();
            };

            long seed = System.currentTimeMillis() & 0xFFFFFL;
            this.run = new RunServices(
                1, seed,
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
                        merchantFightActive = true;
                        activeMerchantEncounterId = encounterId;
                        worldRef[0].prepareArena("MERCHANT_" + encounterId);
                        worldRef[0].startMerchantBoss(encounterId, 720.0, GameWorld.ARENA_HEIGHT * 0.5);
                        assets.playBgm(AssetCatalog.BgmTrack.XINGSHANG);
                        return true;
                    }
                    @Override public boolean spawnMerchantDrops(RoomRef room, String encounterId, MerchantDropBundle drops) {
                        worldRef[0].spawnMerchantDrops(encounterId, 680.0, GameWorld.ARENA_HEIGHT * 0.5);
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
                        if (ok) syncStats.run();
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
                        if (ok) syncStats.run();
                        return ok;
                    }
                },
                bBatch::prepareStrategyBatch,
                weapons::prepareStrategyBatch,
                pipeline::syncActiveSynergies,
                syncStats
            );

            this.world = new GameWorld(player, pipeline, run.map);
            worldRef[0] = this.world;
            this.world.attachWeaponService(weapons);
            this.weapons.setInscriptionChangeListener(run.cards::onInscriptionsChanged);
            syncStats.run();

            this.world.getEventBus().subscribe(this::onWorldEvent);

            arenaPane.setStyle("-fx-background-color: #0b101b; -fx-border-color: #334155; -fx-border-radius: 10; -fx-background-radius: 10;");
            arenaPane.setPadding(new Insets(4));
            setupCanvasInput();

            this.ui = new Expedition(run.map, run.cards, run.shop, run.rest, createHost(), restartCallback);
            this.root.getChildren().add(ui);
            startLoop();
        }

        private Expedition.Host createHost() {
            return new Expedition.Host() {
                @Override
                public String label() {
                    WeaponKind cur = weapons.getCurrentWeapon();
                    String aw = weapons.isEvolved(cur) ? "【已觉醒】" : "";
                    return "四模块联调运行中  ·  当前武器：" + (cur == WeaponKind.SWORD ? "剑" : "弓") + aw
                        + "  ·  攻击 " + weapons.getWeaponPanel(cur).attack()
                        + "  ·  按 Q 切换武器，1/2 喝药";
                }

                @Override public WeaponKind weapon() { return weapons.getCurrentWeapon(); }

                @Override
                public void switchTo(WeaponKind kind) {
                    if (kind != null && weapons.getCurrentWeapon() != kind) {
                        weapons.switchWeapon();
                    }
                }

                @Override
                public void entered(Room room) {
                    defeatedBannerShown = false;
                    bossVictoryShown = false;
                    bossVictoryTimer = 0.0;
                    merchantFightActive = false;
                    updateBgmForRoom(room);
                    if (room.type() == RoomType.COMBAT || room.type() == RoomType.ELITE || room.type() == RoomType.BOSS) {
                        if (run.cards.inscriptions().readyForBattle()) {
                            ensureRoomWaveSpawned(room);
                        }
                    } else {
                        world.clearArenaEntities();
                    }
                }

                @Override
                public ElementType getInscription(WeaponKind weapon, int slot) {
                    return weapons.getInscription(weapon, slot);
                }

                @Override public boolean demoBattle() { return true; }

                @Override
                public ActionResult clear(RoomRef room) {
                    if (run.shop.getMerchantStatus().state() == MerchantState.FIGHTING) {
                        world.clearArenaEntities();
                        settleMerchantVictory(activeMerchantEncounterId);
                        return ActionResult.ok();
                    }
                    world.clearArenaEntities();
                    return run.map.onRoomCleared(room);
                }

                @Override public Node battleView() { return arenaPane; }

                @Override
                public void onBattleReady(Room room) {
                    if (run.shop.getMerchantStatus().state() == MerchantState.FIGHTING) {
                        return;
                    }
                    ensureRoomWaveSpawned(room);
                }

                @Override public StrategyOffer orb() { return merchantOrb; }

                @Override
                public PlayerResourceSnapshot getResourceSnapshot() {
                    return new PlayerResourceSnapshot(
                        player.getHpDecimal(), player.getMaxHpDecimal(),
                        player.getMana(), player.getMaxMana());
                }
            };
        }

        private void ensureRoomWaveSpawned(Room room) {
            RoomRef ref = new RoomRef(room.stage(), room.roomIndex());
            if (run.map.runtime().getState(ref).completed() || !spawnedRooms.add(ref)) {
                return;
            }
            world.prepareArena("R_" + ref.stage() + "_" + ref.roomIndex());
            world.spawnObstacle(new DestructibleObstacle(440, 220, 42, 42, 60));
            world.spawnObstacle(new DestructibleObstacle(440, 380, 42, 42, 60));

            switch (room.type()) {
                case COMBAT -> {
                    world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.SLIME, 660, 210));
                    world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.SKELETON_ARCHER, 740, 310));
                    if (room.stage() >= 2) {
                        world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.ARMORED_KNIGHT, 680, 420));
                    }
                    world.lockDoorsForCombat();
                }
                case ELITE -> {
                    world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.ARMORED_KNIGHT, 650, 240));
                    world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.SKELETON_ARCHER, 760, 180));
                    world.spawnEnemy(EnemyFactory.create(EnemyFactory.EnemyKind.SLIME, 720, 400));
                    world.lockDoorsForCombat();
                }
                case BOSS -> {
                    world.startHelloBoss("HELLO_BOSS_S" + room.stage(), 740, GameWorld.ARENA_HEIGHT * 0.5);
                    assets.playBgm(AssetCatalog.BgmTrack.BOSS_HELLO);
                }
                default -> { }
            }
            world.tick(0.016); // flush spawn 队列
        }

        private void updateBgmForRoom(Room room) {
            switch (room.type()) {
                case SHOP, SMITH, REST -> assets.playBgm(AssetCatalog.BgmTrack.SHANGDIAN);
                case BOSS -> assets.playBgm(AssetCatalog.BgmTrack.BOSS_HELLO);
                default -> assets.playBgm(AssetCatalog.BgmTrack.DAOZHONG);
            }
        }

        private void settleMerchantVictory(String encounterId) {
            String eid = encounterId != null ? encounterId : activeMerchantEncounterId;
            if (eid == null) return;
            merchantFightActive = false;
            PlayerResourceSnapshot snap = new PlayerResourceSnapshot(
                player.getHpDecimal(), player.getMaxHpDecimal(), player.getMana(), player.getMaxMana());
            run.shop.onMerchantBossDefeated(eid, snap);
            run.shop.onMerchantBattleCleared(eid);
            merchantOrb = run.shop.onMerchantStrategyOrbPickedUp(eid);
        }

        private void onWorldEvent(GameEvent event) {
            AssetCatalog.SeTrack se = AssetCatalog.getSeForEvent(event.type());
            if (se != null) assets.playSe(se);

            if (event.type() == GameEvent.Type.BOSS_DEFEATED && event.payload() instanceof BossActor boss) {
                if (boss.isEnragedMerchant()) {
                    settleMerchantVictory(boss.getEncounterId());
                    ui.refresh();
                } else {
                    bossVictoryShown = true;
                    bossVictoryTimer = 1.6;
                    world.addFloatingText(boss.getX(), boss.getY() - 32, "首领已击破！远征胜利", "#facc15");
                }
            } else if (event.type() == GameEvent.Type.ROOM_CLEARED) {
                if (!merchantFightActive && run.map.getSnapshot().doorsLocked()) {
                    run.map.onRoomCleared(run.map.runtime().getCurrentRoomRef());
                    ui.refresh();
                }
            }
        }

        void bindSceneInput(Scene scene) {
            scene.setOnKeyPressed(e -> {
                KeyCode code = e.getCode();
                pressedKeys.add(code);
                if (code == KeyCode.DIGIT1) {
                    ui.usePotion(MerchantCatalog.Kind.HP);
                } else if (code == KeyCode.DIGIT2) {
                    ui.usePotion(MerchantCatalog.Kind.MANA);
                } else if (code == KeyCode.Q) {
                    weapons.switchWeapon();
                    ui.refresh();
                } else if (code == KeyCode.SPACE && isCombatActive()) {
                    double[] dir = moveDirection();
                    if (dir[0] == 0 && dir[1] == 0) {
                        dir[0] = mouseWorldX - player.getX();
                        dir[1] = mouseWorldY - player.getY();
                    }
                    if (player.tryDash(dir[0], dir[1])) {
                        world.addFloatingText(player.getX(), player.getY() - 24, "冲刺!", "#38bdf8");
                    }
                } else if (code == KeyCode.R && !player.isAlive()) {
                    // 阵亡后按 R 立即原地满血复活，确保 5 分钟答辩不中断
                    player.reviveFull();
                    weapons.restoreFullMana();
                    defeatedBannerShown = false;
                    world.addFloatingText(player.getX(), player.getY() - 28, "重新振作!", "#4ade80");
                    ui.refresh();
                }
            });
            scene.setOnKeyReleased(e -> pressedKeys.remove(e.getCode()));
        }

        private void setupCanvasInput() {
            canvas.setOnMouseMoved(e -> updateMouseWorld(e.getX(), e.getY()));
            canvas.setOnMouseDragged(e -> updateMouseWorld(e.getX(), e.getY()));
            canvas.setOnMousePressed(e -> {
                updateMouseWorld(e.getX(), e.getY());
                if (!isCombatActive() || !player.isAlive()) return;
                if (e.getButton() == MouseButton.PRIMARY) {
                    mousePrimaryHeld = true;
                    weapons.performPrimaryAttack(mouseWorldX, mouseWorldY);
                } else if (e.getButton() == MouseButton.SECONDARY) {
                    weapons.performRightClickBlockAndSkill(mouseWorldX, mouseWorldY);
                }
            });
            canvas.setOnMouseReleased(e -> {
                if (e.getButton() == MouseButton.PRIMARY) mousePrimaryHeld = false;
            });
        }

        private void updateMouseWorld(double sx, double sy) {
            mouseWorldX = sx * (GameWorld.ARENA_WIDTH / VIEW_W);
            mouseWorldY = sy * (GameWorld.ARENA_HEIGHT / VIEW_H);
        }

        private boolean isCombatActive() {
            return run.cards.inscriptions().readyForBattle() && run.map.getSnapshot().doorsLocked();
        }

        private double[] moveDirection() {
            double dx = 0, dy = 0;
            if (pressedKeys.contains(KeyCode.W) || pressedKeys.contains(KeyCode.UP)) dy -= 1;
            if (pressedKeys.contains(KeyCode.S) || pressedKeys.contains(KeyCode.DOWN)) dy += 1;
            if (pressedKeys.contains(KeyCode.A) || pressedKeys.contains(KeyCode.LEFT)) dx -= 1;
            if (pressedKeys.contains(KeyCode.D) || pressedKeys.contains(KeyCode.RIGHT)) dx += 1;
            return new double[] { dx, dy };
        }

        private void startLoop() {
            timer = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    if (lastNanos < 0) {
                        lastNanos = now;
                        return;
                    }
                    double dt = Math.min(0.05, (now - lastNanos) / 1_000_000_000.0);
                    lastNanos = now;
                    animClock += dt;

                    if (isCombatActive()) {
                        updateCombat(dt);
                        renderArena();
                        if (bossVictoryShown && bossVictoryTimer > 0) {
                            bossVictoryTimer = Math.max(0.0, bossVictoryTimer - dt);
                            if (bossVictoryTimer <= 0 && !merchantFightActive && run.map.getSnapshot().doorsLocked()) {
                                run.map.onRoomCleared(run.map.runtime().getCurrentRoomRef());
                                ui.refresh();
                            }
                        }
                        uiSyncTimer += dt;
                        if (uiSyncTimer >= 0.25) {
                            uiSyncTimer = 0.0;
                            if (!run.map.getSnapshot().doorsLocked()) {
                                ui.refresh();
                            }
                        }
                    }
                }
            };
            timer.start();
        }

        private void updateCombat(double dt) {
            if (player.isAlive()) {
                double[] dir = moveDirection();
                if (dir[0] != 0 || dir[1] != 0) {
                    player.move(dir[0], dir[1], dt);
                    if (Math.abs(dir[0]) >= Math.abs(dir[1])) {
                        playerFacingRow = dir[0] < 0 ? 1 : 2;
                    } else {
                        playerFacingRow = dir[1] < 0 ? 3 : 0;
                    }
                }
                if (mousePrimaryHeld) {
                    weapons.performPrimaryAttack(mouseWorldX, mouseWorldY);
                }
            } else if (!defeatedBannerShown) {
                defeatedBannerShown = true;
                world.addFloatingText(player.getX(), player.getY() - 32, "按 R 原地复活", "#facc15");
            }
            world.tick(dt);
        }

        private void renderArena() {
            GraphicsContext g = canvas.getGraphicsContext2D();
            double sx = VIEW_W / GameWorld.ARENA_WIDTH;
            double sy = VIEW_H / GameWorld.ARENA_HEIGHT;

            // 背景与星界地砖网格
            g.setFill(Color.web("#0f172a"));
            g.fillRect(0, 0, VIEW_W, VIEW_H);
            g.setStroke(Color.web("#1e293b"));
            g.setLineWidth(1.0);
            for (int x = 0; x < VIEW_W; x += 48) g.strokeLine(x, 0, x, VIEW_H);
            for (int y = 0; y < VIEW_H; y += 48) g.strokeLine(0, y, VIEW_W, y);
            g.setStroke(Color.web("#38bdf8", 0.35));
            g.setLineWidth(2.0);
            g.strokeRect(8, 8, VIEW_W - 16, VIEW_H - 16);

            // 可破坏木箱障碍
            Image boxImg = assets.sprite(AssetCatalog.OBSTACLE_SPRITE);
            for (DestructibleObstacle obs : world.getObstacles()) {
                double ox = obs.getX() * sx, oy = obs.getY() * sy;
                if (boxImg != null) {
                    g.drawImage(boxImg, ox - 20, oy - 20, 40, 40);
                } else {
                    g.setFill(Color.web("#92400e"));
                    g.fillRoundRect(ox - 18, oy - 18, 36, 36, 6, 6);
                }
                drawMiniBar(g, ox - 18, oy - 26, 36, 4, obs.getHp(), obs.getMaxHp(), Color.web("#f59e0b"));
            }

            // 掉落回复粒子
            for (RecoveryParticle pt : world.getParticles()) {
                double px = pt.getX() * sx, py = pt.getY() * sy;
                g.setFill(pt.getKind() == RecoveryParticle.Kind.HP ? Color.web("#f43f5e") : Color.web("#38bdf8"));
                g.fillOval(px - 6, py - 6, 12, 12);
            }

            // 斩击弧光与奥术障壁特效
            for (GameWorld.SlashVisual v : world.getSlashVisuals()) {
                double alpha = Math.max(0.0, Math.min(1.0, v.ttl() / v.maxTtl()));
                double vx = v.x() * sx, vy = v.y() * sy, vr = v.radius() * sx;
                if (v.type() == WeaponActionType.ARCANE_BARRIER) {
                    g.setStroke(Color.web("#a855f7", alpha * 0.85));
                    g.setLineWidth(4.0);
                    g.strokeOval(vx - vr, vy - vr, vr * 2, vr * 2);
                } else {
                    Color c = v.type() == WeaponActionType.CROSS_SLASH
                        ? Color.web("#f43f5e", alpha) : Color.web("#38bdf8", alpha);
                    g.setStroke(c);
                    g.setLineWidth(v.type() == WeaponActionType.CROSS_SLASH ? 5.0 : 3.0);
                    double deg = -Math.toDegrees(v.angleRad());
                    g.strokeArc(vx - vr, vy - vr, vr * 2, vr * 2, deg - 55, 110, javafx.scene.shape.ArcType.OPEN);
                }
            }

            // 敌人绘制（3x4 精灵帧动画 + 血条 + 韧性/蓄力状态）
            int frameCol = ((int) (animClock * 6)) % 3;
            for (EnemyActor e : world.getEnemies()) {
                double ex = e.getX() * sx, ey = e.getY() * sy;
                boolean boss = e.isBoss();
                double size = boss ? 68.0 : 44.0;
                AssetCatalog.SpriteSpec spec = resolveEnemySprite(e);
                Image img = assets.sprite(spec);
                int row = Math.abs(player.getX() - e.getX()) >= Math.abs(player.getY() - e.getY())
                    ? (player.getX() < e.getX() ? 1 : 2)
                    : (player.getY() < e.getY() ? 3 : 0);

                if (img != null && spec.cols() > 0 && spec.rows() > 0) {
                    double fw = img.getWidth() / spec.cols();
                    double fh = img.getHeight() / spec.rows();
                    g.drawImage(img, frameCol * fw, row * fh, fw, fh, ex - size / 2, ey - size / 2, size, size);
                } else {
                    g.setFill(boss ? Color.web("#dc2626") : Color.web("#f97316"));
                    g.fillOval(ex - size / 2, ey - size / 2, size, size);
                }

                if (e.isCharging()) {
                    g.setStroke(Color.web("#facc15"));
                    g.setLineWidth(2.5);
                    g.strokeOval(ex - size * 0.58, ey - size * 0.58, size * 1.16, size * 1.16);
                } else if (e.isStaggered()) {
                    g.setStroke(Color.web("#38bdf8"));
                    g.setLineWidth(2.5);
                    g.strokeOval(ex - size * 0.55, ey - size * 0.55, size * 1.1, size * 1.1);
                }

                double barW = boss ? 74 : 44;
                drawMiniBar(g, ex - barW / 2, ey - size / 2 - 12, barW, 5, e.getHp(), e.getMaxHp(),
                    boss ? Color.web("#ef4444") : Color.web("#f97316"));
                if (boss) {
                    g.setFill(Color.web("#fef08a"));
                    g.setFont(Font.font("Microsoft YaHei", FontWeight.BOLD, 12));
                    g.fillText(e.getName() + "  " + e.getHp() + "/" + e.getMaxHp(), ex - 50, ey - size / 2 - 18);
                }
            }

            // 玩家绘制
            double px = player.getX() * sx, py = player.getY() * sy;
            Image pImg = assets.sprite(AssetCatalog.PLAYER_SPRITE);
            if (pImg != null) {
                double fw = pImg.getWidth();
                double fh = pImg.getHeight() / 4.0;
                g.drawImage(pImg, 0, playerFacingRow * fh, fw, fh, px - 22, py - 24, 44, 48);
            } else {
                g.setFill(Color.web("#38bdf8"));
                g.fillOval(px - 16, py - 16, 32, 32);
            }
            if (weapons.isBlockActive()) {
                g.setStroke(Color.web("#4ade80"));
                g.setLineWidth(3.0);
                g.strokeOval(px - 26, py - 26, 52, 52);
            }
            drawMiniBar(g, px - 22, py - 32, 44, 5, player.getHp(), player.getMaxHp(), Color.web("#22c55e"));

            // 投射物绘制
            for (ProjectileEntity pr : world.getProjectiles()) {
                double bx = pr.getX() * sx, by = pr.getY() * sy;
                if (!pr.isFromPlayer()) {
                    g.setFill(Color.web("#fb7185"));
                    g.fillOval(bx - 5, by - 5, 10, 10);
                } else if (pr.getActionType() == WeaponActionType.DIMENSIONAL_SLASH) {
                    g.setFill(Color.web("#38bdf8"));
                    g.fillOval(bx - 10, by - 5, 20, 10);
                } else if (pr.getActionType() == WeaponActionType.ARCANE_ARROW) {
                    g.setFill(Color.web("#c084fc"));
                    g.fillOval(bx - 6, by - 6, 12, 12);
                } else {
                    g.setFill(Color.web("#fde047"));
                    g.fillOval(bx - 5, by - 5, 10, 10);
                }
            }

            // 战斗飘字
            g.setFont(Font.font("Microsoft YaHei", FontWeight.BOLD, 13));
            for (FloatingText ft : world.getFloatingTexts()) {
                g.setFill(Color.web(ft.getColorHex()));
                g.fillText(ft.getText(), ft.getX() * sx - 16, ft.getY() * sy);
            }

            // 顶部实时战斗 HUD（与单一数据源同步）
            g.setFill(Color.web("#020617", 0.72));
            g.fillRoundRect(14, 14, 430, 52, 8, 8);
            g.setFont(Font.font("Microsoft YaHei", FontWeight.BOLD, 13));
            g.setFill(Color.web("#f87171"));
            g.fillText("HP " + player.getHp() + "/" + player.getMaxHp(), 26, 35);
            g.setFill(Color.web("#60a5fa"));
            g.fillText("MP " + player.getMana().intValue() + "/" + player.getMaxMana().intValue(), 132, 35);
            g.setFill(Color.web("#fbbf24"));
            g.fillText("武器: " + (weapons.getCurrentWeapon() == WeaponKind.SWORD ? "剑" : "弓")
                + (weapons.isEvolved(weapons.getCurrentWeapon()) ? "(觉醒)" : ""), 242, 35);
            g.setFill(Color.web("#cbd5e1"));
            g.setFont(Font.font("Microsoft YaHei", 11));
            g.fillText("剩余敌人: " + world.getEnemies().size() + "   |   金币: " + player.getGold()
                + (bossVictoryShown ? "   |   首领已击破·即将结算" : (player.isAlive() ? "" : "   |   已阵亡(按R复活)")), 26, 55);
        }

        private static void drawMiniBar(GraphicsContext g, double x, double y, double w, double h,
                                        int cur, int max, Color fill) {
            double ratio = max <= 0 ? 0.0 : Math.max(0.0, Math.min(1.0, (double) cur / max));
            g.setFill(Color.web("#0f172a", 0.85));
            g.fillRect(x, y, w, h);
            g.setFill(fill);
            g.fillRect(x, y, w * ratio, h);
        }

        private static AssetCatalog.SpriteSpec resolveEnemySprite(EnemyActor e) {
            if (e instanceof BossActor boss) {
                return boss.isEnragedMerchant() ? AssetCatalog.MERCHANT_BOSS_SPRITE : AssetCatalog.HELLO_BOSS_SPRITE;
            }
            String n = e.getName() == null ? "" : e.getName();
            if (n.contains("骷髅") || n.contains("弓")) return AssetCatalog.getEnemySprite(EnemyFactory.EnemyKind.SKELETON_ARCHER);
            if (n.contains("骑士") || n.contains("重甲")) return AssetCatalog.getEnemySprite(EnemyFactory.EnemyKind.ARMORED_KNIGHT);
            return AssetCatalog.getEnemySprite(EnemyFactory.EnemyKind.SLIME);
        }

        void dispose() {
            if (timer != null) timer.stop();
        }
    }

    // ------------------------------------------------------------------
    // 精灵图与音频缓存（无声卡/缺失资源静默降级，不崩溃）
    // ------------------------------------------------------------------

    private static final class AssetStore {
        private final Map<String, Image> sprites = new HashMap<>();
        private final Map<AssetCatalog.SeTrack, AudioClip> seClips = new EnumMap<>(AssetCatalog.SeTrack.class);
        private final Map<AssetCatalog.SeTrack, Long> seLastPlay = new EnumMap<>(AssetCatalog.SeTrack.class);
        private AssetCatalog.BgmTrack currentBgm;
        private MediaPlayer bgmPlayer;

        Image sprite(AssetCatalog.SpriteSpec spec) {
            if (spec == null) return null;
            return sprites.computeIfAbsent(spec.resourcePath(), path -> {
                try {
                    URL url = AssetCatalog.resolveResource(path);
                    return url == null ? null : new Image(url.toExternalForm());
                } catch (Exception ignored) {
                    return null;
                }
            });
        }

        void playBgm(AssetCatalog.BgmTrack track) {
            if (track == null || track == currentBgm) return;
            stopBgm();
            currentBgm = track;
            try {
                URL url = AssetCatalog.resolveResource(track.getResourcePath());
                if (url == null) return;
                MediaPlayer mp = new MediaPlayer(new Media(url.toExternalForm()));
                mp.setCycleCount(MediaPlayer.INDEFINITE);
                mp.setVolume(0.28);
                mp.play();
                bgmPlayer = mp;
            } catch (Exception ignored) {
                bgmPlayer = null;
            }
        }

        void stopBgm() {
            if (bgmPlayer != null) {
                try { bgmPlayer.stop(); bgmPlayer.dispose(); } catch (Exception ignored) {}
                bgmPlayer = null;
            }
            currentBgm = null;
        }

        void playSe(AssetCatalog.SeTrack track) {
            long now = System.currentTimeMillis();
            long last = seLastPlay.getOrDefault(track, 0L);
            if (now - last < track.getCooldownMs()) return;
            seLastPlay.put(track, now);
            try {
                AudioClip clip = seClips.computeIfAbsent(track, t -> {
                    URL url = AssetCatalog.resolveResource(t.getResourcePath());
                    return url == null ? null : new AudioClip(url.toExternalForm());
                });
                if (clip != null) clip.play(0.45);
            } catch (Exception ignored) {
            }
        }
    }
}
