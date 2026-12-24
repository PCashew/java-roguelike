package com.roguelike.core.element;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.entity.ICombatTarget;
import java.util.Objects;

/** 属性机制产生的额外伤害（连锁、爆破、引爆、脉冲等），由伤害管线在主伤害后逐目标单次扣血。 */
public record PendingElementDamage(ICombatTarget target, int damage, ElementType element, String cause) {
    public PendingElementDamage {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(element, "element");
        if (damage < 0) {
            throw new IllegalArgumentException("damage must be non-negative");
        }
        if (cause == null || cause.isBlank()) {
            throw new IllegalArgumentException("cause is required");
        }
    }
}
