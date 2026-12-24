package com.roguelike.core.element;

import com.roguelike.core.combat.CombatEvent;
import com.roguelike.core.combat.CombatEventBus;
import com.roguelike.core.combat.CombatHealth;
import com.roguelike.core.combat.CombatWorld;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.entity.ICombatTarget;
import com.roguelike.core.entity.IEnemyActor;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 成员 B 的四大属性与六大联动引擎。
 *
 * <p>职责：毒/火/电/物命中效果、状态池（毒层与 DoT、火种、麻痹与震颤瘫痪）、
 * 六种唯一联动触发、DoT 时间推进。不直接持有武器/刻印/金币/策略记录；
 * 每次命中只修改本引擎维护的属性和防御/资源等既有协议状态。
 *
 * <p>给成员 A 的调用约定：一般不需要直接调用 {@link #processHit}（由 DamagePipeline 内部驱动）；
 * 每帧调 {@link #tick(double)} 推进毒 DoT 与麻痹/瘫痪计时（传帧间隔秒数，可一次传多帧累计值），
 * 换房或重开调 {@link #clearAll()}，敌人被移除时调 {@link #removeTarget(String)} 防状态残留；
 * 查询表现可读 {@link #statusOf(ICombatTarget)}（只读快照）。
 */
public final class ElementCombatSystem {
    public static final String CAUSE_POISON_DOT = "POISON_DOT";
    public static final String CAUSE_FIRE_BURST = "FIRE_BURST";
    public static final String CAUSE_FIRE_BURST_AOE = "FIRE_BURST_AOE";
    public static final String CAUSE_POISON_FIRE_DETONATION = "POISON_FIRE_DETONATION";
    public static final String CAUSE_LIGHTNING_CHAIN = "LIGHTNING_CHAIN";
    public static final String CAUSE_PLASMA_PULSE = "PLASMA_PULSE";

    private static final ElementType[] HIT_ORDER = {
        ElementType.POISON, ElementType.ELECTRIC, ElementType.FIRE, ElementType.PHYSICAL
    };
    private static final double TIME_EPSILON = 1e-9;

    private final ElementRules rules;
    private final CombatWorld world;
    private final CombatEventBus events;
    private final CombatAttributeState attributes = new CombatAttributeState();
    private final Map<String, ElementStatus> statuses = new LinkedHashMap<>();
    private BakedCombatParameters baked;

    public ElementCombatSystem(ElementRules rules, CombatWorld world, CombatEventBus events) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.world = world == null ? CombatWorld.EMPTY : world;
        this.events = events == null ? new CombatEventBus() : events;
        this.baked = BakedCombatParameters.from(attributes, rules.synergyPowerPerLevel());
    }

    public ElementCombatSystem() {
        this(ElementRules.defaults(), CombatWorld.EMPTY, new CombatEventBus());
    }

    public ElementRules rules() {
        return rules;
    }

    public CombatAttributeState attributes() {
        return attributes;
    }

    public BakedCombatParameters bakedParameters() {
        return baked;
    }

    /** 由 IDamagePipeline.rebuildBakedStats() 调用：把实时属性状态冻结为只读预烘培快照。 */
    public void rebuildBaked() {
        this.baked = BakedCombatParameters.from(attributes, rules.synergyPowerPerLevel());
    }

    // ------------------------------------------------------------ 状态查询

    public ElementStatusView statusView(String targetId) {
        Objects.requireNonNull(targetId, "targetId");
        ElementStatus status = statuses.get(targetId);
        return status == null ? ElementStatusView.none(targetId) : status.view();
    }

    public ElementStatusView statusOf(ICombatTarget target) {
        Objects.requireNonNull(target, "target");
        return statusView(target.getId());
    }

    public int fireSeedsOf(ICombatTarget target) {
        Objects.requireNonNull(target, "target");
        ElementStatus status = statuses.get(target.getId());
        return status == null ? 0 : status.fireSeeds;
    }

    public boolean isParalyzedOrStunned(ICombatTarget target) {
        Objects.requireNonNull(target, "target");
        ElementStatus status = statuses.get(target.getId());
        return status != null && !status.dead && status.isParalyzedOrStunned();
    }

    public void removeTarget(String targetId) {
        statuses.remove(Objects.requireNonNull(targetId, "targetId"));
    }

    /** 房间切换或整局重开时清理全部目标状态，避免旧状态拖入下一房间。 */
    public void clearAll() {
        statuses.clear();
    }

    private ElementStatus status(ICombatTarget target) {
        Objects.requireNonNull(target, "target");
        String id = Objects.requireNonNull(target.getId(), "target id");
        ElementStatus status = statuses.get(id);
        if (status == null) {
            status = new ElementStatus(target);
            if (!CombatHealth.isAlive(target)) {
                status.dead = true;
            }
            statuses.put(id, status);
        }
        return status;
    }

    // ------------------------------------------------------------ 命中属性处理

    /**
     * 处理一次命中的属性部分。只更新属性状态、IEnemyActor 的震颤/处决刻度并生成额外伤害列表；
     * 主伤害由 DamagePipeline 结算，额外伤害由 DamagePipeline 按列表逐目标单次扣血。
     */
    public ElementProcOutcome processHit(ElementHitContext context) {
        Objects.requireNonNull(context, "context");
        if (!CombatHealth.isAlive(context.defender())) {
            return ElementProcOutcome.empty();
        }
        ElementStatus attackerStatus = status(context.attacker());
        ElementStatus defenderStatus = status(context.defender());
        if (defenderStatus.dead) {
            return ElementProcOutcome.empty();
        }
        Accumulator acc = new Accumulator();
        EnumSet<SynergyType> active = EnumSet.noneOf(SynergyType.class);
        active.addAll(context.activeSynergies());

        for (ElementType element : HIT_ORDER) {
            if (!context.hitElements().contains(element)) {
                continue;
            }
            switch (element) {
                case POISON -> procPoison(context, defenderStatus);
                case ELECTRIC -> procElectric(context, defenderStatus, active, acc);
                case FIRE -> procFire(context, attackerStatus, active, acc);
                case PHYSICAL -> procPhysical(context, defenderStatus, active, acc);
                default -> throw new IllegalStateException("Unknown element: " + element);
            }
        }

        // 火+物【熔火重击】：拔刀次元斩或处决斩杀命中时一次性灌注 50 层火种。
        if (active.contains(SynergyType.FIRE_PHYSICAL)
            && (context.dimensionalSlash() || acc.executionTriggered)) {
            attackerStatus.fireSeeds += rules.synergy().meltFireSeeds();
            acc.triggerSynergy(SynergyType.FIRE_PHYSICAL, context.defender().getId());
            handleFireSeeds(context, attackerStatus, active, acc);
        }
        return acc.toOutcome();
    }

    private void procPoison(ElementHitContext context, ElementStatus defenderStatus) {
        ElementRules.PoisonRules poison = rules.poison();
        boolean wasEmpty = defenderStatus.poisonStacks == 0;
        defenderStatus.poisonStacks = Math.min(poison.maxStacks(),
            defenderStatus.poisonStacks + poison.stacksPerHit());
        if (wasEmpty) {
            defenderStatus.poisonTickTimer = 0.0;
        }
        defenderStatus.poisonRemaining = Math.max(defenderStatus.poisonRemaining, poison.durationSeconds());
        // Step 1 已由管线通过 applyPreHitShred 实际削减的物防，计入泣血兵刃的阈值拓宽依据。
        defenderStatus.poisonDefenseShredded += context.defenseShredApplied();
    }

    private void procElectric(ElementHitContext context, ElementStatus defenderStatus,
                              EnumSet<SynergyType> active, Accumulator acc) {
        ElementRules.ElectricRules electric = rules.electric();
        defenderStatus.paralysisRemaining = Math.max(defenderStatus.paralysisRemaining,
            electric.paralysisSeconds());

        List<ICombatTarget> candidates = new ArrayList<>();
        for (ICombatTarget candidate : world.near(context.defender(), electric.chainRange())) {
            if (!isSame(candidate, context.attacker())) {
                candidates.add(candidate);
            }
        }
        int limit = Math.min(electric.chainTargets(), candidates.size());
        boolean neural = active.contains(SynergyType.POISON_ELECTRIC);
        int spreadStacks = Math.max(1, defenderStatus.poisonStacks);
        double base = context.weaponWhiteAttack() * electric.chainBaseDamageRatio()
            * baked.elementPower(ElementType.ELECTRIC);
        double decay = 1.0;
        for (int i = 0; i < limit; i++) {
            ICombatTarget target = candidates.get(i);
            int damage = Math.max(1, round(base * decay));
            acc.addDamage(target, damage, ElementType.ELECTRIC, CAUSE_LIGHTNING_CHAIN);
            ElementStatus targetStatus = status(target);
            targetStatus.paralysisRemaining = Math.max(targetStatus.paralysisRemaining,
                electric.paralysisSeconds());
            if (neural) {
                spreadPoison(target, targetStatus, spreadStacks, electric.acidShred());
            }
            decay *= electric.chainDecay();
        }
        if (neural) {
            spreadPoison(context.defender(), defenderStatus, spreadStacks, electric.acidShred());
            acc.triggerSynergy(SynergyType.POISON_ELECTRIC, context.defender().getId());
        }

        if (context.defender() instanceof IEnemyActor enemy) {
            boolean broke = enemy.addTremorAndTryInterrupt(electric.tremorPerHit());
            if (broke) {
                acc.tremorBreak = true;
                defenderStatus.tremorStunRemaining = Math.max(defenderStatus.tremorStunRemaining,
                    electric.tremorStunSeconds());
                applyTremorBreakReward(enemy, context.defender(), active, acc);
            }
        }
    }

    private void procFire(ElementHitContext context, ElementStatus attackerStatus,
                          EnumSet<SynergyType> active, Accumulator acc) {
        attackerStatus.fireSeeds += rules.fire().seedsPerHit();
        handleFireSeeds(context, attackerStatus, active, acc);
    }

    private void procPhysical(ElementHitContext context, ElementStatus defenderStatus,
                              EnumSet<SynergyType> active, Accumulator acc) {
        if (!context.physicalDamagePresent() || acc.executionTriggered
            || !(context.defender() instanceof IEnemyActor enemy)) {
            return;
        }
        int extraThreshold = active.contains(SynergyType.POISON_PHYSICAL)
            ? defenderStatus.poisonDefenseShredded : 0;
        boolean executed = enemy.addExecutionMark(rules.physical().marksPerHit(), extraThreshold);
        if (extraThreshold > 0) {
            acc.triggerSynergy(SynergyType.POISON_PHYSICAL, context.defender().getId());
        }
        if (executed) {
            acc.executionTriggered = true;
        }
    }

    private void handleFireSeeds(ElementHitContext context, ElementStatus attackerStatus,
                                 EnumSet<SynergyType> active, Accumulator acc) {
        ElementRules.FireRules fire = rules.fire();
        while (attackerStatus.fireSeeds >= fire.seedCap()) {
            attackerStatus.fireSeeds -= fire.seedCap();
            triggerFireBurst(context, active, acc);
        }
    }

    private void triggerFireBurst(ElementHitContext context, EnumSet<SynergyType> active, Accumulator acc) {
        ElementRules.FireRules fire = rules.fire();
        int burstDamage = Math.max(1, round(context.weaponWhiteAttack() * fire.burstAttackMultiplier()
            * baked.elementPower(ElementType.FIRE)));
        ElementStatus defenderStatus = status(context.defender());
        boolean plasma = active.contains(SynergyType.FIRE_ELECTRIC) && defenderStatus.isParalyzedOrStunned();
        if (plasma) {
            burstDamage = Math.max(1, round(burstDamage * rules.synergy().plasmaCritMultiplier()
                * baked.synergyMultiplier(SynergyType.FIRE_ELECTRIC)));
            acc.critical = true;
            acc.triggerSynergy(SynergyType.FIRE_ELECTRIC, context.defender().getId());
        }
        acc.addDamage(context.defender(), burstDamage, ElementType.FIRE, CAUSE_FIRE_BURST);

        int areaDamage = (int) Math.round(burstDamage * fire.burstAreaRatio());
        if (areaDamage > 0) {
            for (ICombatTarget target : world.near(context.defender(), fire.burstRadius())) {
                if (!isSame(target, context.attacker())) {
                    acc.addDamage(target, areaDamage, ElementType.FIRE, CAUSE_FIRE_BURST_AOE);
                }
            }
        }

        // 毒+火【腐败爆燃】：红莲爆破瞬间引爆剩余毒伤总和（无视防御与负抗性，全屏连环炸）。
        if (active.contains(SynergyType.POISON_FIRE)) {
            detonatePoisonFire(context, acc);
        }

        // 火+电【等离子超载】：对处于麻痹/震颤瘫痪的目标必定暴击，并引发二次电磁脉冲。
        if (plasma) {
            int pulse = Math.max(1, round(burstDamage * rules.synergy().plasmaPulseRatio()
                * baked.synergyMultiplier(SynergyType.FIRE_ELECTRIC)));
            for (ICombatTarget target : world.near(context.defender(), rules.synergy().plasmaPulseRange())) {
                if (isSame(target, context.attacker())) {
                    continue;
                }
                acc.addDamage(target, pulse, ElementType.ELECTRIC, CAUSE_PLASMA_PULSE);
                if (target instanceof IEnemyActor enemy) {
                    boolean broke = enemy.addTremorAndTryInterrupt(rules.synergy().plasmaPulseTremor());
                    if (broke) {
                        acc.tremorBreak = true;
                        ElementStatus targetStatus = status(target);
                        targetStatus.paralysisRemaining = Math.max(targetStatus.paralysisRemaining,
                            rules.electric().paralysisSeconds());
                        targetStatus.tremorStunRemaining = Math.max(targetStatus.tremorStunRemaining,
                            rules.electric().tremorStunSeconds());
                        applyTremorBreakReward(enemy, target, active, acc);
                    }
                }
            }
        }
    }

    private void detonatePoisonFire(ElementHitContext context, Accumulator acc) {
        ElementRules.PoisonRules poison = rules.poison();
        double power = baked.elementPower(ElementType.POISON)
            * baked.synergyMultiplier(SynergyType.POISON_FIRE);
        List<ICombatTarget> targets = new ArrayList<>();
        targets.add(context.defender());
        for (ICombatTarget target : world.livingTargets()) {
            if (isSame(target, context.defender()) || isSame(target, context.attacker())) {
                continue;
            }
            targets.add(target);
        }
        boolean detonated = false;
        for (ICombatTarget target : targets) {
            if (!CombatHealth.isAlive(target)) {
                continue;
            }
            ElementStatus status = status(target);
            if (status.dead || status.poisonStacks <= 0 || status.poisonRemaining <= 0.0) {
                continue;
            }
            double ticks = Math.ceil(status.poisonRemaining / poison.tickIntervalSeconds() - TIME_EPSILON);
            if (ticks < 1.0) {
                ticks = 1.0;
            }
            double raw = ticks * status.poisonStacks * (double) poison.tickDamagePerStack() * power;
            int damage = Math.max(1, round(raw));
            acc.addDamage(target, damage, ElementType.POISON, CAUSE_POISON_FIRE_DETONATION);
            status.clearPoison();
            detonated = true;
        }
        if (detonated) {
            acc.triggerSynergy(SynergyType.POISON_FIRE, context.defender().getId());
        }
    }

    private void spreadPoison(ICombatTarget target, ElementStatus status, int stacks, int acidShred) {
        if (!CombatHealth.isAlive(target) || status.dead) {
            return;
        }
        ElementRules.PoisonRules poison = rules.poison();
        status.poisonStacks = Math.min(poison.maxStacks(), Math.max(status.poisonStacks, stacks));
        if (status.poisonStacks > 0) {
            status.poisonRemaining = Math.max(status.poisonRemaining, poison.durationSeconds());
        }
        if (acidShred > 0) {
            int before = Math.max(0, target.getPhysicalDefense());
            target.applyPreHitShred(acidShred, 0);
            int after = Math.max(0, target.getPhysicalDefense());
            status.poisonDefenseShredded += Math.max(0, before - after);
        }
    }

    private void applyTremorBreakReward(IEnemyActor enemy, ICombatTarget target,
                                        EnumSet<SynergyType> active, Accumulator acc) {
        if (!active.contains(SynergyType.ELECTRIC_PHYSICAL)) {
            return;
        }
        double refill = rules.physical().executionThreshold()
            * rules.synergy().thunderExecutionRefillRatio()
            * baked.synergyMultiplier(SynergyType.ELECTRIC_PHYSICAL);
        int amount = Math.max(1, round(refill));
        boolean executed = enemy.addExecutionMark(amount, 0);
        if (executed) {
            acc.executionTriggered = true;
        }
        acc.triggerSynergy(SynergyType.ELECTRIC_PHYSICAL, target.getId());
    }

    // ------------------------------------------------------------ 时间推进（DoT 与状态时长）

    /**
     * 推进属性状态。由战斗主循环按逻辑帧调用（可由成员 A 每帧传入 delta 秒）。
     * 毒系每满 0.5s 跳一次伤害；麻痹与震颤瘫痪按剩余时间递减。
     */
    public void tick(double deltaSeconds) {
        if (!(deltaSeconds >= 0.0) || !Double.isFinite(deltaSeconds)) {
            throw new IllegalArgumentException("deltaSeconds must be finite and non-negative");
        }
        if (deltaSeconds == 0.0) {
            return;
        }
        for (ElementStatus status : new ArrayList<>(statuses.values())) {
            if (status.dead) {
                continue;
            }
            ICombatTarget target = status.target;
            if (!CombatHealth.isAlive(target)) {
                onTargetDied(target, "external");
                continue;
            }
            status.paralysisRemaining = Math.max(0.0, status.paralysisRemaining - deltaSeconds);
            status.tremorStunRemaining = Math.max(0.0, status.tremorStunRemaining - deltaSeconds);
            tickPoison(status, deltaSeconds);
        }
    }

    private void tickPoison(ElementStatus status, double deltaSeconds) {
        ElementRules.PoisonRules poison = rules.poison();
        if (status.poisonStacks <= 0 || status.poisonRemaining <= 0.0) {
            return;
        }
        double elapsed = Math.min(deltaSeconds, status.poisonRemaining);
        status.poisonRemaining -= elapsed;
        status.poisonTickTimer += elapsed;
        while (status.poisonTickTimer + TIME_EPSILON >= poison.tickIntervalSeconds()
            && status.poisonStacks > 0 && !status.dead) {
            status.poisonTickTimer = Math.max(0.0, status.poisonTickTimer - poison.tickIntervalSeconds());
            int damage = Math.max(1, round(status.poisonStacks * (double) poison.tickDamagePerStack()
                * baked.elementPower(ElementType.POISON)));
            CombatHealth.deduct(status.target, damage);
            events.publish(new CombatEvent.ElementDamageApplied("poison_dot", status.target.getId(),
                ElementType.POISON, damage, CAUSE_POISON_DOT));
            if (!CombatHealth.isAlive(status.target)) {
                onTargetDied(status.target, "poison_dot");
                break;
            }
        }
        if (status.poisonRemaining <= TIME_EPSILON) {
            status.clearPoison();
        }
    }

    // ------------------------------------------------------------ 死亡与传染

    /**
     * 若目标已死亡且尚未处理，登记首次死亡并在带毒死亡时向周围传染同层数剧毒。
     * 由伤害管线在扣血后、以及 tick 检测到外部击杀时调用；重复调用无副作用。
     */
    public boolean notifyIfDead(ICombatTarget target, String killerId) {
        if (target == null) {
            return false;
        }
        ElementStatus existing = statuses.get(target.getId());
        if (existing != null && existing.dead) {
            return false;
        }
        if (CombatHealth.isAlive(target)) {
            return false;
        }
        onTargetDied(target, killerId);
        return true;
    }

    private void onTargetDied(ICombatTarget target, String killerId) {
        Objects.requireNonNull(target, "target");
        ElementStatus status = status(target);
        if (status.dead) {
            return;
        }
        status.dead = true;
        events.publish(new CombatEvent.TargetDied(target.getId(), killerId == null ? "" : killerId));
        int stacks = status.poisonStacks;
        boolean poisoned = stacks > 0 && status.poisonRemaining > 0.0;
        status.clearPoison();
        if (!poisoned) {
            return;
        }
        for (ICombatTarget neighbor : world.near(target, rules.poison().spreadRadius())) {
            if (killerId != null && !killerId.isEmpty() && killerId.equals(neighbor.getId())) {
                continue;
            }
            ElementStatus neighborStatus = status(neighbor);
            if (neighborStatus.dead || !CombatHealth.isAlive(neighbor)) {
                continue;
            }
            ElementRules.PoisonRules poison = rules.poison();
            neighborStatus.poisonStacks = Math.min(poison.maxStacks(),
                Math.max(neighborStatus.poisonStacks, stacks));
            neighborStatus.poisonRemaining = Math.max(neighborStatus.poisonRemaining,
                poison.durationSeconds());
        }
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }

    /** 额外伤害与传染不得回弹到攻击者自身（CombatWorld 可能包含玩家与障碍物）。 */
    private static boolean isSame(ICombatTarget left, ICombatTarget right) {
        if (left == null || right == null) {
            return false;
        }
        return left == right || (left.getId() != null && left.getId().equals(right.getId()));
    }

    private static final class Accumulator {
        private boolean executionTriggered;
        private boolean tremorBreak;
        private boolean critical;
        private final EnumSet<SynergyType> synergies = EnumSet.noneOf(SynergyType.class);
        private final List<PendingElementDamage> damages = new ArrayList<>();

        void addDamage(ICombatTarget target, int damage, ElementType element, String cause) {
            if (damage > 0) {
                damages.add(new PendingElementDamage(target, damage, element, cause));
            }
        }

        void triggerSynergy(SynergyType synergy, String targetId) {
            if (synergy != null) {
                synergies.add(synergy);
            }
        }

        ElementProcOutcome toOutcome() {
            return new ElementProcOutcome(executionTriggered, tremorBreak, critical, synergies, damages);
        }
    }
}
