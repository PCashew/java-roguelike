package com.roguelike.core.engine;

import com.roguelike.core.ai.IEnemyState;
import com.roguelike.core.ai.PatrolState;
import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.combat.CombatWorld;
import com.roguelike.core.combat.DamagePipeline;
import com.roguelike.core.combat.DamageResult;
import com.roguelike.core.combat.HitContext;
import com.roguelike.core.combat.IDamagePipeline;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.IDungeonService;
import com.roguelike.core.entity.*;
import com.roguelike.core.weapon.IWeaponService;
import com.roguelike.core.weapon.WeaponActionEvent;
import com.roguelike.core.weapon.WeaponActionType;
import com.roguelike.core.weapon.WeaponKind;
import java.math.BigDecimal;
import java.util.*;

public class GameWorld implements CombatWorld {
    public record SlashVisual(double x, double y, double angleRad, double radius,
                              WeaponActionType type, double ttl, double maxTtl) {
        public SlashVisual tick(double dt) {
            return new SlashVisual(x, y, angleRad, radius, type, ttl - dt, maxTtl);
        }
    }

    public static final double ARENA_WIDTH = 960.0;
    public static final double ARENA_HEIGHT = 600.0;

    private final PlayerActor player;
    private final List<EnemyActor> enemies = new ArrayList<>();
    private final List<DestructibleObstacle> obstacles = new ArrayList<>();
    private final Map<EnemyActor, IEnemyState> enemyStates = new HashMap<>();
    private final List<ProjectileEntity> projectiles = new ArrayList<>();
    private final List<RecoveryParticle> particles = new ArrayList<>();
    private final List<FloatingText> floatingTexts = new ArrayList<>();
    private final List<SlashVisual> slashVisuals = new ArrayList<>();

    // 帧末缓冲队列：防止遍历时抛出 ConcurrentModificationException
    private final List<EnemyActor> pendingEnemies = new ArrayList<>();
    private final List<DestructibleObstacle> pendingObstacles = new ArrayList<>();
    private final List<ProjectileEntity> pendingProjectiles = new ArrayList<>();
    private final List<RecoveryParticle> pendingParticles = new ArrayList<>();

    private final GameEventBus eventBus = new GameEventBus();
    private final CollisionSystem collisionSystem = new CollisionSystem();
    private final IDamagePipeline damagePipeline;
    private final IDungeonService dungeonService;
    private IWeaponService weaponService;

    private final Set<String> clearedRooms = new HashSet<>();
    private final Set<String> startedEncounters = new HashSet<>();
    private final Set<String> spawnedDropEncounters = new HashSet<>();
    private boolean doorsLocked = false;
    private String currentRoomKey = "ROOM_0";

    public GameWorld(PlayerActor player, IDamagePipeline damagePipeline, IDungeonService dungeonService) {
        this.player = Objects.requireNonNull(player);
        this.damagePipeline = damagePipeline;
        this.dungeonService = dungeonService;
    }

    public void attachWeaponService(IWeaponService weaponService) {
        this.weaponService = weaponService;
        if (weaponService != null) {
            weaponService.setActionSink(this::handleWeaponAction);
        }
    }

    /** 将武器控制器动作事件落地到战场实体与 B 伤害管线。 */
    public void handleWeaponAction(WeaponActionEvent event) {
        if (event == null || !player.isAlive()) return;
        double dx = event.targetX() - player.getX();
        double dy = event.targetY() - player.getY();
        double len = Math.hypot(dx, dy);
        double dirX = len > 1e-6 ? dx / len : 1.0;
        double dirY = len > 1e-6 ? dy / len : 0.0;
        double angle = Math.atan2(dirY, dirX);

        switch (event.type()) {
            case SWORD_SLASH -> {
                double radius = Math.max(76.0, event.range() * 52.0 * event.areaScale());
                slashVisuals.add(new SlashVisual(player.getX(), player.getY(), angle, radius,
                    event.type(), 0.22, 0.22));
                hitArcTargets(event.weapon(), event.type(), dirX, dirY, radius, 0.25, event.damageScale());
            }
            case CROSS_SLASH -> {
                double radius = Math.max(125.0, event.range() * 68.0 * event.areaScale());
                slashVisuals.add(new SlashVisual(player.getX(), player.getY(), angle, radius,
                    event.type(), 0.34, 0.34));
                hitArcTargets(event.weapon(), event.type(), dirX, dirY, radius, -1.0, event.damageScale());
                addFloatingText(player.getX(), player.getY() - 28,
                    event.blockSucceeded() ? "完美格挡·交叉次元斩!" : "交叉次元斩!", "#38bdf8");
            }
            case DIMENSIONAL_SLASH -> {
                double speed = 520.0;
                spawnProjectile(new ProjectileEntity(
                    player.getX() + dirX * 22, player.getY() + dirY * 22,
                    dirX * speed, dirY * speed, 26, 26,
                    18, true, WeaponKind.SWORD, WeaponActionType.DIMENSIONAL_SLASH,
                    event.damageScale(), true, 0.9));
            }
            case PHYSICAL_ARROW, ARCANE_ARROW -> {
                double speed = event.type() == WeaponActionType.ARCANE_ARROW ? 620.0 : 540.0;
                spawnProjectile(new ProjectileEntity(
                    player.getX() + dirX * 20, player.getY() + dirY * 20,
                    dirX * speed, dirY * speed, 14, 14,
                    17, true, WeaponKind.BOW, event.type(),
                    event.damageScale(), false, 1.8));
            }
            case ARCANE_BARRIER -> {
                double radius = Math.max(120.0, event.knockbackRadius() * 38.0);
                slashVisuals.add(new SlashVisual(player.getX(), player.getY(), 0.0, radius,
                    event.type(), 0.38, 0.38));
                boolean hitEnemy = false;
                for (EnemyActor e : new ArrayList<>(enemies)) {
                    if (!e.isAlive()) continue;
                    double ex = e.getX() - player.getX();
                    double ey = e.getY() - player.getY();
                    double dist = Math.hypot(ex, ey);
                    if (dist <= radius + e.getRadius()) {
                        hitEnemy = true;
                        double push = dist > 1e-6 ? 90.0 / dist : 1.0;
                        e.setPosition(clampX(e.getX() + ex * push), clampY(e.getY() + ey * push));
                        applyWeaponHit(e, WeaponKind.BOW, WeaponActionType.ARCANE_BARRIER, 0.85);
                        if (weaponService != null) {
                            weaponService.onArcaneBarrierHitEnemy();
                        }
                    }
                }
                addFloatingText(player.getX(), player.getY() - 28,
                    event.blockSucceeded() ? "完美格挡·奥术障壁!" : (hitEnemy ? "奥术障壁回蓝!" : "奥术障壁!"),
                    "#a78bfa");
            }
        }
    }

    private void hitArcTargets(WeaponKind weapon, WeaponActionType actionType,
                               double dirX, double dirY, double radius, double minDot, double scale) {
        for (EnemyActor e : new ArrayList<>(enemies)) {
            if (!e.isAlive()) continue;
            double ex = e.getX() - player.getX();
            double ey = e.getY() - player.getY();
            double dist = Math.hypot(ex, ey);
            if (dist <= radius + e.getRadius()) {
                double dot = dist > 1e-6 ? (ex * dirX + ey * dirY) / dist : 1.0;
                if (dot >= minDot) {
                    applyWeaponHit(e, weapon, actionType, scale);
                }
            }
        }
        for (DestructibleObstacle obs : new ArrayList<>(obstacles)) {
            if (!obs.isAlive()) continue;
            double ox = obs.getX() - player.getX();
            double oy = obs.getY() - player.getY();
            double dist = Math.hypot(ox, oy);
            if (dist <= radius + obs.getRadius()) {
                applyWeaponHit(obs, weapon, actionType, scale);
            }
        }
    }

    private void applyWeaponHit(AbstractCombatActor target, WeaponKind weapon,
                                WeaponActionType actionType, double damageScale) {
        if (target == null || !target.isAlive()) return;
        DamageResult result;
        if (damagePipeline instanceof DamagePipeline dp) {
            BakedWeaponStats base = dp.statsFor(weapon);
            if (base == null && weaponService != null) {
                base = weaponService.exportBakedStats(weapon);
                dp.registerWeaponStats(weapon, base);
                dp.rebuildBakedStats();
                base = dp.statsFor(weapon);
            }
            if (base != null) {
                BakedWeaponStats scaled = Math.abs(damageScale - 1.0) < 1e-6
                    ? base
                    : new BakedWeaponStats(
                        base.baseAtk(), base.actionMultiplier() * damageScale, base.isArcaneBowMode(),
                        base.slot0Element(), base.slot0Coeff(), base.slot1Element(), base.slot1Coeff(),
                        base.armorPenetration(), base.resistShred(), base.activeSynergies());
                boolean isDimensional = actionType == WeaponActionType.DIMENSIONAL_SLASH
                    || actionType == WeaponActionType.CROSS_SLASH;
                HitContext ctx = isDimensional ? HitContext.ofDimensionalSlash() : HitContext.DEFAULT;
                result = dp.applyHit(player, target, scaled, ctx);
            } else {
                result = DamageResult.zero();
            }
        } else if (damagePipeline != null && weaponService != null) {
            result = damagePipeline.applyHit(player, target, weaponService.exportBakedStats(weapon));
        } else {
            int fallback = (int) Math.round(19 * damageScale);
            target.deductHp(fallback);
            result = new DamageResult(fallback, fallback, 0, 0, false, false, false);
        }

        if (actionType == WeaponActionType.ARCANE_ARROW && weaponService != null) {
            weaponService.onArcaneArrowHitTarget(target);
        }

        if (result.totalDamage() > 0) {
            StringBuilder label = new StringBuilder();
            if (result.triggeredExecution()) label.append("处决! ");
            if (result.isCritical()) label.append("暴击 ");
            label.append("-").append(result.totalDamage());
            if (result.slot0ElementPart() > 0 || result.slot1ElementPart() > 0) {
                label.append(" (元素+").append(result.slot0ElementPart() + result.slot1ElementPart()).append(")");
            }
            if (result.triggeredTremorBreak()) {
                label.append(" 破招!");
            }
            String color = result.triggeredExecution() ? "#f43f5e"
                : result.triggeredTremorBreak() ? "#facc15"
                : result.isCritical() ? "#fb923c"
                : (result.slot0ElementPart() > 0 ? "#38bdf8" : "#f8fafc");
            addFloatingText(target.getX(), target.getY() - 22, label.toString(), color);
        }

        if (!target.isAlive() && target instanceof EnemyActor deadEnemy) {
            onEnemyKilled(deadEnemy);
        }
    }

    private void onEnemyKilled(EnemyActor deadEnemy) {
        if (deadEnemy instanceof BossActor boss) {
            if (!boss.isDropHandled()) {
                boss.markDropHandled();
                doorsLocked = false;
                eventBus.publish(new GameEvent(GameEvent.Type.BOSS_DEFEATED, boss.getEncounterId(), boss));
            }
        } else {
            player.addGold(12);
            spawnParticle(new RecoveryParticle(deadEnemy.getX(), deadEnemy.getY(),
                RecoveryParticle.Kind.HP, new BigDecimal("4.0")));
            spawnParticle(new RecoveryParticle(deadEnemy.getX() + 14, deadEnemy.getY(),
                RecoveryParticle.Kind.MANA, new BigDecimal("8.0")));
        }
    }

    public void tick(double dt) {
        if (dt <= 0) return;
        player.update(dt);
        clampActorToArena(player);
        if (weaponService != null) {
            weaponService.tick(dt);
        }
        if (damagePipeline instanceof DamagePipeline dp) {
            dp.elementSystem().tick(dt);
        }

        for (EnemyActor e : enemies) {
            boolean wasAlive = e.isAlive();
            e.update(dt);
            if (!e.isAlive()) {
                if (wasAlive) onEnemyKilled(e);
                continue;
            }
            IEnemyState cur = enemyStates.computeIfAbsent(e, k -> new PatrolState());
            IEnemyState next = cur.update(e, player, dt);
            if (next != cur) {
                cur.exit(e);
                next.enter(e);
                enemyStates.put(e, next);
            }
            clampActorToArena(e);

            // 近战攻击（范围大于 ChaseState 停步距离 48/52px 与模型半径，并走 C 的 0.35s 格挡窗口判定）
            double meleeRange = e.isBoss() ? 88.0 : 68.0;
            double distToPlayer = Math.hypot(player.getX() - e.getX(), player.getY() - e.getY());
            if (player.isAlive() && (distToPlayer <= meleeRange || e.intersects(player)) && e.tryConsumeContactAttack()) {
                handleEnemyAttackPlayer(e, e.getContactDamage());
            }
        }

        projectiles.forEach(p -> {
            p.update(dt);
            if (p.getX() < -40 || p.getX() > ARENA_WIDTH + 40
                || p.getY() < -40 || p.getY() > ARENA_HEIGHT + 40) {
                p.destroy();
            }
        });
        floatingTexts.removeIf(ft -> !ft.update(dt));
        ListIterator<SlashVisual> it = slashVisuals.listIterator();
        while (it.hasNext()) {
            SlashVisual next = it.next().tick(dt);
            if (next.ttl() <= 0) it.remove();
            else it.set(next);
        }

        collisionSystem.resolve(
            player, enemies, obstacles, projectiles, particles,
            (proj, target) -> applyWeaponHit(target,
                proj.getSourceWeapon() != null ? proj.getSourceWeapon() : WeaponKind.BOW,
                proj.getActionType() != null ? proj.getActionType() : WeaponActionType.PHYSICAL_ARROW,
                proj.getDamageScale()),
            (proj, p) -> handleEnemyAttackPlayer(null, proj.getDamage()));

        flushPendingQueues();
        checkRoomCleared();
    }

    private void handleEnemyAttackPlayer(EnemyActor attacker, int rawDamage) {
        if (!player.isAlive() || rawDamage <= 0) return;
        if (weaponService != null && weaponService.tryInterceptIncomingHit(false)) {
            addFloatingText(player.getX(), player.getY() - 26, "格挡成功!", "#4ade80");
            return;
        }
        if (player.isInvulnerable()) return;
        int reduced = Math.max(1, rawDamage - Math.max(0, player.getPhysicalDefense() / 3));
        player.deductHp(reduced);
        addFloatingText(player.getX(), player.getY() - 22, "-" + reduced + " HP", "#ef4444");
    }

    private void flushPendingQueues() {
        if (!pendingEnemies.isEmpty()) {
            for (EnemyActor e : pendingEnemies) {
                enemies.add(e);
                IEnemyState init = new PatrolState();
                init.enter(e);
                enemyStates.put(e, init);
            }
            pendingEnemies.clear();
        }
        if (!pendingObstacles.isEmpty()) { obstacles.addAll(pendingObstacles); pendingObstacles.clear(); }
        if (!pendingProjectiles.isEmpty()) { projectiles.addAll(pendingProjectiles); pendingProjectiles.clear(); }
        if (!pendingParticles.isEmpty()) { particles.addAll(pendingParticles); pendingParticles.clear(); }

        enemies.removeIf(e -> {
            if (!e.isAlive()) {
                enemyStates.remove(e);
                return true;
            }
            return false;
        });
        obstacles.removeIf(o -> !o.isAlive());
        projectiles.removeIf(p -> !p.isAlive());
        particles.removeIf(pt -> !pt.isAlive());
    }

    private void checkRoomCleared() {
        if (doorsLocked && enemies.isEmpty() && pendingEnemies.isEmpty() && clearedRooms.add(currentRoomKey)) {
            doorsLocked = false;
            eventBus.publish(new GameEvent(GameEvent.Type.ROOM_CLEARED, currentRoomKey, null));
        }
    }

    /** 切换/准备新战斗房间：清空上一房间残留实体与 B 元素状态。 */
    public void prepareArena(String roomKey) {
        clearArenaEntities();
        this.currentRoomKey = (roomKey == null || roomKey.isBlank()) ? "ROOM_" + System.nanoTime() : roomKey;
        clearedRooms.remove(this.currentRoomKey);
        this.doorsLocked = false;
        player.setPosition(160.0, ARENA_HEIGHT * 0.5);
    }

    public void lockDoorsForCombat() {
        this.doorsLocked = true;
    }

    public void clearArenaEntities() {
        enemies.clear();
        obstacles.clear();
        enemyStates.clear();
        projectiles.clear();
        particles.clear();
        floatingTexts.clear();
        slashVisuals.clear();
        pendingEnemies.clear();
        pendingObstacles.clear();
        pendingProjectiles.clear();
        pendingParticles.clear();
        doorsLocked = false;
        if (damagePipeline instanceof DamagePipeline dp) {
            dp.elementSystem().clearAll();
        }
    }

    public void startMerchantBoss(String encounterId, double x, double y) {
        if (!startedEncounters.add(encounterId)) return; // encounterId 防重
        this.doorsLocked = true;
        spawnEnemy(new BossActor(encounterId, "暴怒行商", x, y, 420, true));
    }

    public void startHelloBoss(String encounterId, double x, double y) {
        if (!startedEncounters.add(encounterId)) return; // encounterId 防重
        this.doorsLocked = true;
        spawnEnemy(new BossActor(encounterId, "迷失遗物·Hello", x, y, 560, false));
    }

    public void spawnMerchantDrops(String encounterId, double x, double y) {
        if (!spawnedDropEncounters.add(encounterId)) return; // 掉落防重
        player.addGold(120);
        for (int i = 0; i < 5; i++) {
            spawnParticle(new RecoveryParticle(x + i * 10, y, RecoveryParticle.Kind.HP, new BigDecimal("4.5")));
            spawnParticle(new RecoveryParticle(x + i * 10, y + 14, RecoveryParticle.Kind.MANA, new BigDecimal("8.0")));
        }
    }

    private void clampActorToArena(AbstractEntity actor) {
        actor.setPosition(clampX(actor.getX()), clampY(actor.getY()));
    }

    private static double clampX(double x) {
        return Math.max(36.0, Math.min(ARENA_WIDTH - 36.0, x));
    }

    private static double clampY(double y) {
        return Math.max(48.0, Math.min(ARENA_HEIGHT - 36.0, y));
    }

    @Override
    public Collection<ICombatTarget> targets() {
        List<ICombatTarget> all = new ArrayList<>(enemies.size() + obstacles.size() + 1);
        all.addAll(enemies);
        all.addAll(obstacles);
        all.add(player);
        return all;
    }

    public void spawnEnemy(EnemyActor enemy) { if (enemy != null) pendingEnemies.add(enemy); }
    public void spawnObstacle(DestructibleObstacle obs) { if (obs != null) pendingObstacles.add(obs); }
    public void spawnProjectile(ProjectileEntity p) { if (p != null) pendingProjectiles.add(p); }
    public void spawnParticle(RecoveryParticle pt) { if (pt != null) pendingParticles.add(pt); }
    public void addFloatingText(double x, double y, String text) { floatingTexts.add(new FloatingText(x, y, text)); }
    public void addFloatingText(double x, double y, String text, String colorHex) {
        floatingTexts.add(new FloatingText(x, y, text, colorHex));
    }

    public PlayerActor getPlayer() { return player; }
    public List<EnemyActor> getEnemies() { return Collections.unmodifiableList(enemies); }
    public List<DestructibleObstacle> getObstacles() { return Collections.unmodifiableList(obstacles); }
    public List<ProjectileEntity> getProjectiles() { return Collections.unmodifiableList(projectiles); }
    public List<RecoveryParticle> getParticles() { return Collections.unmodifiableList(particles); }
    public List<FloatingText> getFloatingTexts() { return Collections.unmodifiableList(floatingTexts); }
    public List<SlashVisual> getSlashVisuals() { return Collections.unmodifiableList(slashVisuals); }
    public boolean isDoorsLocked() { return doorsLocked; }
    public GameEventBus getEventBus() { return eventBus; }
    public IDungeonService getDungeonService() { return dungeonService; }
    public IDamagePipeline getDamagePipeline() { return damagePipeline; }
}
