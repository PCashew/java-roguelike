package com.roguelike.core.element;

import java.util.Objects;

/**
 * 成员 B 属性机制的数值配置。
 * 总纲已明确的固定规则：毒 DoT 每 0.5s 跳一次、火种 100 层清空、魔抗最低 -50、
 * 物理处决 2.5x、熔火重击灌注 50 层、雷霆断头台补满 50% 处决刻度。
 * 其余未在总纲/任务书写明的数值为“暂定默认值”，集中在本记录中，团队确认数值后仅改配置即可，不改逻辑。
 */
public record ElementRules(
    PoisonRules poison,
    FireRules fire,
    ElectricRules electric,
    PhysicalRules physical,
    SynergyRules synergy,
    double synergyPowerPerLevel
) {
    public ElementRules {
        Objects.requireNonNull(poison, "poison");
        Objects.requireNonNull(fire, "fire");
        Objects.requireNonNull(electric, "electric");
        Objects.requireNonNull(physical, "physical");
        Objects.requireNonNull(synergy, "synergy");
        if (!Double.isFinite(synergyPowerPerLevel) || synergyPowerPerLevel < 0.0) {
            throw new IllegalArgumentException("synergyPowerPerLevel must be finite and non-negative");
        }
    }

    /** 暂定默认值：标注“暂定”的字段待团队数值确认。 */
    public static ElementRules defaults() {
        return new ElementRules(
            new PoisonRules(1, 99, 0.5, 2, 6.0, 120.0),
            new FireRules(1, 100, 0.005, 3.0, 140.0, 0.5),
            new ElectricRules(3, 150.0, 0.25, 0.5, 2.0, 10, 3.0, 3),
            new PhysicalRules(1, 100, 2.5),
            new SynergyRules(2.0, 0.5, 160.0, 5, 0.5, 50),
            0.1
        );
    }

    /** 毒系：命中叠层与融甲、每 0.5s DoT、带毒死亡传染。 */
    public record PoisonRules(
        int stacksPerHit,
        int maxStacks,
        double tickIntervalSeconds,
        int tickDamagePerStack,
        double durationSeconds,
        double spreadRadius
    ) {
        public PoisonRules {
            if (stacksPerHit <= 0 || maxStacks <= 0 || tickDamagePerStack < 0) {
                throw new IllegalArgumentException("poison stack and tick values must be positive");
            }
            if (!(tickIntervalSeconds > 0.0) || !Double.isFinite(tickIntervalSeconds)
                || !(durationSeconds > 0.0) || !Double.isFinite(durationSeconds)
                || !(spreadRadius >= 0.0) || Double.isInfinite(spreadRadius)) {
                throw new IllegalArgumentException("poison timing values must be finite and valid");
            }
        }
    }

    /** 火系：命中叠火种并按层数提升攻击白值；满 100 层清空并红莲爆破。 */
    public record FireRules(
        int seedsPerHit,
        int seedCap,
        double attackBonusPerSeed,
        double burstAttackMultiplier,
        double burstRadius,
        double burstAreaRatio
    ) {
        public FireRules {
            if (seedsPerHit <= 0 || seedCap <= 0) {
                throw new IllegalArgumentException("fire seed counts must be positive");
            }
            if (!Double.isFinite(attackBonusPerSeed) || attackBonusPerSeed < 0.0
                || !Double.isFinite(burstAttackMultiplier) || burstAttackMultiplier < 0.0
                || !Double.isFinite(burstRadius) || burstRadius < 0.0
                || !Double.isFinite(burstAreaRatio) || burstAreaRatio < 0.0) {
                throw new IllegalArgumentException("fire tuning values must be finite and non-negative");
            }
        }
    }

    /** 电系：麻痹减速、闪电链、震颤累积与打断瘫痪。 */
    public record ElectricRules(
        int chainTargets,
        double chainRange,
        double chainBaseDamageRatio,
        double chainDecay,
        double paralysisSeconds,
        int tremorPerHit,
        double tremorStunSeconds,
        int acidShred
    ) {
        public ElectricRules {
            if (chainTargets < 0 || tremorPerHit < 0 || acidShred < 0) {
                throw new IllegalArgumentException("electric counts must be non-negative");
            }
            if (!Double.isFinite(chainRange) || chainRange < 0.0
                || !Double.isFinite(chainBaseDamageRatio) || chainBaseDamageRatio < 0.0
                || !Double.isFinite(chainDecay) || chainDecay < 0.0 || chainDecay > 1.0
                || !Double.isFinite(paralysisSeconds) || paralysisSeconds < 0.0
                || !Double.isFinite(tremorStunSeconds) || tremorStunSeconds < 0.0) {
                throw new IllegalArgumentException("electric tuning values must be finite and valid");
            }
        }
    }

    /** 物理：处决刻度累积阈值与 2.5x 纯物理处决倍率。 */
    public record PhysicalRules(int marksPerHit, int executionThreshold, double executionMultiplier) {
        public PhysicalRules {
            if (marksPerHit <= 0 || executionThreshold <= 0) {
                throw new IllegalArgumentException("physical mark values must be positive");
            }
            if (!Double.isFinite(executionMultiplier) || executionMultiplier < 1.0) {
                throw new IllegalArgumentException("executionMultiplier must be finite and at least 1.0");
            }
        }
    }

    /** 六种唯一联动的触发参数。 */
    public record SynergyRules(
        double plasmaCritMultiplier,
        double plasmaPulseRatio,
        double plasmaPulseRange,
        int plasmaPulseTremor,
        double thunderExecutionRefillRatio,
        int meltFireSeeds
    ) {
        public SynergyRules {
            if (!Double.isFinite(plasmaCritMultiplier) || plasmaCritMultiplier < 1.0
                || !Double.isFinite(plasmaPulseRatio) || plasmaPulseRatio < 0.0
                || !Double.isFinite(plasmaPulseRange) || plasmaPulseRange < 0.0
                || plasmaPulseTremor < 0
                || !Double.isFinite(thunderExecutionRefillRatio) || thunderExecutionRefillRatio < 0.0
                || thunderExecutionRefillRatio > 1.0
                || meltFireSeeds < 0) {
                throw new IllegalArgumentException("synergy tuning values must be finite and valid");
            }
        }
    }
}
