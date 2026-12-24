package com.roguelike.core.combat;

import com.roguelike.core.entity.ICombatTarget;
import java.math.BigDecimal;

/**
 * 生命读取/扣减兼容工具：小数目标走 BigDecimal，旧 int 目标回退整数协议。
 *
 * <p>给成员 A：实体生命统一通过本类读取/改动（{@link #hp}、{@link #isAlive}、{@link #deduct}）。
 * 默认实现 {@code ICombatTarget} 的 int 方法即可；若某类目标需要小数生命（例如 0.5 血不被取整成 0），
 * 额外实现 {@link DecimalHealthTarget}（三个方法，内部用 BigDecimal 保存、扣减时不要先取整），
 * 本类会自动走小数路径，B 的结算代码无需修改。
 */
public final class CombatHealth {
    private CombatHealth() {
    }

    public static BigDecimal hp(ICombatTarget target) {
        if (target instanceof DecimalHealthTarget decimal) {
            return decimal.getHpDecimal();
        }
        return BigDecimal.valueOf(target.getHp());
    }

    public static BigDecimal maxHp(ICombatTarget target) {
        if (target instanceof DecimalHealthTarget decimal) {
            return decimal.getMaxHpDecimal();
        }
        return BigDecimal.valueOf(target.getMaxHp());
    }

    public static boolean isAlive(ICombatTarget target) {
        return target != null && hp(target).signum() > 0;
    }

    /** 单次伤害只调用一次扣血；金额必须为正整数伤害（与 DamageResult 一致）。 */
    public static void deduct(ICombatTarget target, int damage) {
        if (target == null || damage <= 0) {
            return;
        }
        if (target instanceof DecimalHealthTarget decimal) {
            decimal.deductHpDecimal(BigDecimal.valueOf(damage));
        } else {
            target.deductHp(damage);
        }
    }
}
