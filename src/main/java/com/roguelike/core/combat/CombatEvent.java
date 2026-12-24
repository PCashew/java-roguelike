package com.roguelike.core.combat;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** 战斗事件（供 A/C/D 与 view 订阅；一次命中只发布一条 HitResolved 复合飘字数据）。 */
public interface CombatEvent {
    /** 一次命中结算完成：包含唯一复合飘字数据包 DamageResult。 */
    record HitResolved(
        String attackerId,
        String defenderId,
        DamageResult result,
        Set<SynergyType> triggeredSynergies
    ) implements CombatEvent {
        public HitResolved {
            if (triggeredSynergies == null || triggeredSynergies.isEmpty()) {
                triggeredSynergies = Set.of();
            } else {
                EnumSet<SynergyType> copy = EnumSet.noneOf(SynergyType.class);
                copy.addAll(triggeredSynergies);
                triggeredSynergies = Collections.unmodifiableSet(copy);
            }
        }
    }

    /** 双属性唯一联动被触发。 */
    record SynergyTriggered(SynergyType synergy, String targetId, String detail) implements CombatEvent {
        public SynergyTriggered {
            if (synergy == null) {
                throw new IllegalArgumentException("synergy is required");
            }
        }
    }

    /** 属性额外伤害：持续伤害、连锁、爆破、引爆、脉冲等。cause 用于区分来源。 */
    record ElementDamageApplied(
        String sourceId,
        String targetId,
        ElementType element,
        int damage,
        String cause
    ) implements CombatEvent {
        public ElementDamageApplied {
            if (element == null || cause == null || cause.isBlank()) {
                throw new IllegalArgumentException("element and cause are required");
            }
        }
    }

    /** 目标首次死亡（每个目标只发布一次）。 */
    record TargetDied(String targetId, String killerId) implements CombatEvent {
    }
}
