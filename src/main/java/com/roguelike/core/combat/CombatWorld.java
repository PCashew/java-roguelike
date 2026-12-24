package com.roguelike.core.combat;

import com.roguelike.core.entity.ICombatTarget;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** 战斗世界只读查询（由成员 A 的场景提供）：供连锁、AOE、毒传染查找邻近目标。 */
public interface CombatWorld {
    CombatWorld EMPTY = List::of;

    /** 当前场景中的全部目标（可含已死亡目标，调用方按存活过滤）。 */
    Collection<ICombatTarget> targets();

    /** 指定圆心范围内仍存活的目标（不含 origin 自身），按距离、ID 稳定排序。 */
    default List<ICombatTarget> near(ICombatTarget origin, double radius) {
        Objects.requireNonNull(origin, "origin");
        if (!(radius >= 0.0) || Double.isInfinite(radius)) {
            throw new IllegalArgumentException("radius must be finite and non-negative");
        }
        List<ICombatTarget> result = new ArrayList<>();
        for (ICombatTarget target : targets()) {
            if (target == null || target == origin || !CombatHealth.isAlive(target)) {
                continue;
            }
            double dx = target.getX() - origin.getX();
            double dy = target.getY() - origin.getY();
            if (Math.hypot(dx, dy) <= radius) {
                result.add(target);
            }
        }
        result.sort(Comparator.comparingDouble((ICombatTarget target) -> Math.hypot(
                target.getX() - origin.getX(), target.getY() - origin.getY()))
            .thenComparing(ICombatTarget::getId));
        return result;
    }

    /** 全部存活目标（全屏效果与毒传染使用），按 ID 稳定排序。 */
    default List<ICombatTarget> livingTargets() {
        List<ICombatTarget> result = new ArrayList<>();
        for (ICombatTarget target : targets()) {
            if (target != null && CombatHealth.isAlive(target)) {
                result.add(target);
            }
        }
        result.sort(Comparator.comparing(ICombatTarget::getId));
        return result;
    }
}
