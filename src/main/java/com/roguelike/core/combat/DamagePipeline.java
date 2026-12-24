package com.roguelike.core.combat;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.element.BakedCombatParameters;
import com.roguelike.core.element.ElementCombatSystem;
import com.roguelike.core.element.ElementHitContext;
import com.roguelike.core.element.ElementProcOutcome;
import com.roguelike.core.element.ElementRules;
import com.roguelike.core.element.PendingElementDamage;
import com.roguelike.core.entity.ICombatTarget;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 成员 B 的物魔双轨伤害管线（v1.2 IDamagePipeline + 任务书 B-3/B-4）。
 *
 * <p>结算顺序：
 * <ol>
 *   <li>Step 1 优先削防/削抗：调用 defender.applyPreHitShred，读取有效物防(最低 0)与有效魔抗(最低 -50)。</li>
 *   <li>Step 2 物理段：武器本体白值（奥术法弓取消）+ 物理刻印白值合并为同一物理池，
 *       只做一次减防，再乘动作倍率：max(1, round((物理池 - 有效物防) * 动作倍率))；无物理池则为 0。</li>
 *   <li>Step 3 魔法段：非物理刻印各自按 max(1, round(白值 * 刻印系数 * 元素倍率 * 抗性因子)) 计算，
 *       抗性因子只计算一次并在同次命中复用；物理刻印段已并入 Step 2，不再重复显示为刻印段。</li>
 * </ol>
 * 三步合并为唯一 DamageResult，只调用一次 CombatHealth.deduct，只做一次死亡判定并发布一条 HitResolved。
 * 属性机制产生的额外伤害（连锁、爆破、引爆、脉冲等）由属性系统列入待结算列表，主伤害后逐目标单次扣血。
 *
 * <p>对接速查（谁在什么时候调什么，顺序不能乱）：
 * <ul>
 *   <li>成员 C：铁匠强化或刻印变化后 {@link #registerWeaponStats(WeaponKind, BakedWeaponStats)} 登记该武器基础快照。</li>
 *   <li>成员 D：联动/刻印同步后 {@link #syncActiveSynergies(WeaponKind, Set)} 写入激活集合，再调 {@link #rebuildBakedStats()}。</li>
 *   <li>成员 A/C：命中时 {@link #applyHit(ICombatTarget, ICombatTarget, WeaponKind)} 用最近烘焙快照；
 *       或传 {@link BakedWeaponStats}；次元斩用带 {@link HitContext} 的重载。</li>
 *   <li>成员 A：每帧 {@code elementSystem().tick(dt)} 推进 DoT/麻痹；换房 {@code clearAll()}；敌人移除 {@code removeTarget(id)}。</li>
 *   <li>成员 D：策略提交走 {@link CombatStrategyBatchService#prepareStrategyBatch} → apply/rollback；
 *       批次本身不刷新缓存，B/C 全部成功后由 D 统一调 {@link #rebuildBakedStats()}。</li>
 *   <li>view：{@link CombatEventBus#subscribe} 订阅事件（同步派发，回调内勿改战斗状态）。</li>
 * </ul>
 */
public final class DamagePipeline implements IDamagePipeline {
    private final ElementCombatSystem elements;
    private final CombatEventBus events;
    private final EnumMap<WeaponKind, BakedWeaponStats> baseStats = new EnumMap<>(WeaponKind.class);
    private final EnumMap<WeaponKind, BakedWeaponStats> mergedStats = new EnumMap<>(WeaponKind.class);
    private final EnumMap<WeaponKind, Set<SynergyType>> syncedSynergies = new EnumMap<>(WeaponKind.class);
    private long bakeRevision;

    public DamagePipeline(ElementRules rules, CombatWorld world, CombatEventBus events) {
        this.events = events == null ? new CombatEventBus() : events;
        this.elements = new ElementCombatSystem(rules, world, this.events);
    }

    public DamagePipeline(ElementRules rules, CombatWorld world) {
        this(rules, world, new CombatEventBus());
    }

    public DamagePipeline() {
        this(ElementRules.defaults(), CombatWorld.EMPTY, new CombatEventBus());
    }

    public ElementCombatSystem elementSystem() {
        return elements;
    }

    public CombatEventBus events() {
        return events;
    }

    public CombatAttributeStateView attributesView() {
        return new CombatAttributeStateView(elements.attributes());
    }

    public com.roguelike.core.element.CombatAttributeState attributes() {
        return elements.attributes();
    }

    public BakedCombatParameters bakedParameters() {
        return elements.bakedParameters();
    }

    public long bakeRevision() {
        return bakeRevision;
    }

    /**
     * 任务书 B-3：重新计算预烘培缓存。由 D 在策略批次全部成功、铁匠强化成功或刻印与联动同步完成后调用；
     * 不得在批次准备/应用/回滚中途调用（本类不会自动调用）。
     */
    @Override
    public void rebuildBakedStats() {
        elements.rebuildBaked();
        mergedStats.clear();
        for (Map.Entry<WeaponKind, BakedWeaponStats> entry : baseStats.entrySet()) {
            WeaponKind kind = entry.getKey();
            BakedWeaponStats base = entry.getValue();
            Set<SynergyType> active = syncedSynergies.get(kind);
            if (active == null) {
                active = base.activeSynergies();
            }
            mergedStats.put(kind, new BakedWeaponStats(base.baseAtk(), base.actionMultiplier(),
                base.isArcaneBowMode(), base.slot0Element(), base.slot0Coeff(), base.slot1Element(),
                base.slot1Coeff(), base.armorPenetration(), base.resistShred(), active));
        }
        bakeRevision++;
    }

    /**
     * 任务书 B-4（已纳入 IDamagePipeline）：接收 D 依据“全局已获取联动 + C 当前真实刻印”
     * 算出的指定武器激活联动集合。B 不保存全局获取记录，仅更新本武器战斗效果源数据；
     * 实际缓存由随后的 rebuildBakedStats() 刷新。
     */
    @Override
    public void syncActiveSynergies(WeaponKind kind, Set<SynergyType> activeSynergies) {
        Objects.requireNonNull(kind, "kind");
        if (activeSynergies == null) {
            throw new IllegalArgumentException("activeSynergies is required");
        }
        EnumSet<SynergyType> copy = EnumSet.noneOf(SynergyType.class);
        for (SynergyType synergy : activeSynergies) {
            if (synergy != null) {
                copy.add(synergy);
            }
        }
        syncedSynergies.put(kind, Collections.unmodifiableSet(copy));
    }

    public Set<SynergyType> syncedSynergies(WeaponKind kind) {
        Objects.requireNonNull(kind, "kind");
        Set<SynergyType> synced = syncedSynergies.get(kind);
        return synced == null ? Set.of() : synced;
    }

    /**
     * 由成员 C 在铁匠强化/刻印变化后登记指定武器的预烘培基础快照。
     * 本方法只保存基础快照，不立即刷新缓存；需按 B-3 调用 rebuildBakedStats()。
     */
    public void registerWeaponStats(WeaponKind kind, BakedWeaponStats stats) {
        baseStats.put(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(stats, "stats"));
    }

    /** 最近一次 rebuildBakedStats() 之后该武器的合并快照（含同步的激活联动）；未登记或无缓存返回 null。 */
    public BakedWeaponStats statsFor(WeaponKind kind) {
        return mergedStats.get(Objects.requireNonNull(kind, "kind"));
    }

    /**
     * 使用最近一次预烘培的指定武器快照结算（集成便利重载，不改变冻结接口签名）。
     * 必须先 registerWeaponStats 并在策略/联动变化后 rebuildBakedStats。
     */
    public DamageResult applyHit(ICombatTarget attacker, ICombatTarget defender, WeaponKind kind) {
        Objects.requireNonNull(kind, "kind");
        BakedWeaponStats stats = mergedStats.get(kind);
        if (stats == null) {
            throw new IllegalStateException("No baked stats for " + kind + "; register and rebuild first");
        }
        return applyHit(attacker, defender, stats);
    }

    @Override
    public DamageResult applyHit(ICombatTarget attacker, ICombatTarget defender, BakedWeaponStats stats) {
        return applyHit(attacker, defender, stats, HitContext.DEFAULT);
    }

    /**
     * 带命中上下文的结算重载（不修改 v1.2 接口）。dimensionalSlash 由 C 在拔刀次元剑气命中时标记。
     */
    public DamageResult applyHit(ICombatTarget attacker, ICombatTarget defender,
                                 BakedWeaponStats stats, HitContext context) {
        Objects.requireNonNull(attacker, "attacker");
        Objects.requireNonNull(defender, "defender");
        Objects.requireNonNull(stats, "stats");
        HitContext hitContext = context == null ? HitContext.DEFAULT : context;
        if (!CombatHealth.isAlive(defender)) {
            return DamageResult.zero();
        }

        BakedCombatParameters baked = elements.bakedParameters();
        // 火系火种按层数提升攻击者白值（命中前已积累的火种参与本次伤害）。
        ElementRules.FireRules fireRules = elements.rules().fire();
        double attack = stats.baseAtk() * (1.0 + elements.fireSeedsOf(attacker) * fireRules.attackBonusPerSeed());
        if (!Double.isFinite(attack) || attack < 0.0) {
            attack = 0.0;
        }

        // ---------- Step 1：优先削防/削抗，有效值受下限保护 ----------
        int defBefore = Math.max(0, defender.getPhysicalDefense());
        defender.applyPreHitShred(stats.armorPenetration(), stats.resistShred());
        int effectiveDef = Math.max(0, defender.getPhysicalDefense());
        int effectiveRes = Math.max(-50, defender.getMagicResistance());
        int actualDefenseShred = Math.max(0, defBefore - effectiveDef);

        // ---------- Step 2：物理段（武器本体 + 物理刻印合并一次减防） ----------
        EnumSet<ElementType> hitElements = EnumSet.noneOf(ElementType.class);
        double physicalRaw = stats.isArcaneBowMode() ? 0.0 : attack;
        if (stats.slot0Element() != null) {
            hitElements.add(stats.slot0Element());
            if (stats.slot0Element() == ElementType.PHYSICAL) {
                physicalRaw += attack * stats.slot0Coeff() * baked.elementPower(ElementType.PHYSICAL);
            }
        }
        if (stats.slot1Element() != null) {
            hitElements.add(stats.slot1Element());
            if (stats.slot1Element() == ElementType.PHYSICAL) {
                physicalRaw += attack * stats.slot1Coeff() * baked.elementPower(ElementType.PHYSICAL);
            }
        }
        int physicalPart = 0;
        if (physicalRaw > 0.0) {
            physicalPart = Math.max(1, round((physicalRaw - effectiveDef) * stats.actionMultiplier()));
        }

        // ---------- Step 3：元素刻印段（抗性因子只计算一次；同次命中共用） ----------
        double resistanceFactor = 1.0 - effectiveRes / 100.0;
        int slot0Part = magicPart(stats.slot0Element(), stats.slot0Coeff(), attack, resistanceFactor, baked);
        int slot1Part = magicPart(stats.slot1Element(), stats.slot1Coeff(), attack, resistanceFactor, baked);

        // ---------- 属性效果与联动（毒/电/火/物） ----------
        ElementHitContext elementContext = new ElementHitContext(attacker, defender, attack,
            actualDefenseShred, physicalRaw > 0.0, hitElements, hitContext.dimensionalSlash(),
            stats.activeSynergies());
        ElementProcOutcome outcome = elements.processHit(elementContext);
        if (outcome.executionTriggered() && physicalPart > 0) {
            physicalPart = Math.max(1, round(physicalPart * elements.rules().physical().executionMultiplier()));
        }

        long totalLong = (long) physicalPart + slot0Part + slot1Part;
        int totalDamage = (int) Math.min(Integer.MAX_VALUE, totalLong);
        DamageResult result = new DamageResult(totalDamage, physicalPart, slot0Part, slot1Part,
            outcome.critical(), outcome.tremorBreak(), outcome.executionTriggered());

        // 唯一一次主伤害扣血与死亡判定
        CombatHealth.deduct(defender, totalDamage);
        events.publish(new CombatEvent.HitResolved(attacker.getId(), defender.getId(),
            result, outcome.triggeredSynergies()));
        for (SynergyType synergy : outcome.triggeredSynergies()) {
            events.publish(new CombatEvent.SynergyTriggered(synergy, defender.getId(), "hit"));
        }
        elements.notifyIfDead(defender, attacker.getId());

        // 属性额外伤害：逐目标单次扣血并发布事件
        for (PendingElementDamage pending : outcome.secondaryDamages()) {
            applySecondary(attacker.getId(), pending);
        }
        return result;
    }

    private int magicPart(ElementType element, double coeff, double attack,
                          double resistanceFactor, BakedCombatParameters baked) {
        if (element == null || element == ElementType.PHYSICAL || coeff <= 0.0) {
            return 0;
        }
        double raw = attack * coeff * baked.elementPower(element) * resistanceFactor;
        return Math.max(1, round(raw));
    }

    private void applySecondary(String attackerId, PendingElementDamage pending) {
        if (pending == null || pending.damage() <= 0) {
            return;
        }
        ICombatTarget target = pending.target();
        if (target == null || !CombatHealth.isAlive(target)) {
            return;
        }
        CombatHealth.deduct(target, pending.damage());
        events.publish(new CombatEvent.ElementDamageApplied(attackerId, target.getId(),
            pending.element(), pending.damage(), pending.cause()));
        elements.notifyIfDead(target, attackerId);
    }

    private static int round(double value) {
        return (int) Math.round(value);
    }

    /** 只读属性状态包装（避免外部直接拿到可变属性对象；测试与 D 的集成查询使用）。 */
    public static final class CombatAttributeStateView {
        private final com.roguelike.core.element.CombatAttributeState state;

        CombatAttributeStateView(com.roguelike.core.element.CombatAttributeState state) {
            this.state = state;
        }

        public double elementPower(ElementType element) {
            return state.elementPower(element);
        }

        public int synergyLevel(SynergyType synergy) {
            return state.synergyLevel(synergy);
        }
    }
}
