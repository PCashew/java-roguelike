package com.roguelike.core.weapon;

import com.roguelike.core.common.ElementType;
import java.math.BigDecimal;
import java.util.List;

/**
 * 武器动作事件：C 只负责“产生可命中体/技能效果”，碰撞、命中判定与伤害结算仍由
 * A 的碰撞系统 + B 的伤害管线完成。
 *
 * <p>事件中不包含任何对 ICombatTarget 的直接伤害调用，避免 C 越过 B 修改生命值。</p>
 */
public record WeaponActionEvent(
        WeaponActionType type,
        WeaponKind weapon,
        double targetX,
        double targetY,
        double range,
        double damageScale,
        double areaScale,
        double knockbackRadius,
        boolean blockSucceeded,
        boolean evolved,
        List<ElementType> elements,
        BigDecimal manaCost) {

    public WeaponActionEvent {
        elements = elements == null ? List.of() : List.copyOf(elements);
        manaCost = manaCost == null ? BigDecimal.ZERO : manaCost;
    }
}
