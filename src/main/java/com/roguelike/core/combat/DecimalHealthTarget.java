package com.roguelike.core.combat;

import java.math.BigDecimal;

/**
 * 可选小数生命扩展（任务书 B-5，结论见 docs/INTERFACE_DECISIONS_20261223.md）。
 * 默认基线：成员 A 的实体按 int 维护生命（走 ICombatTarget 的 int 方法）。
 * 需要小数生命的目标额外实现本接口（BigDecimal），B 的 CombatHealth/DamagePipeline 自动走小数路径，
 * 避免 0.x 生命被整数截断误判死亡；实现方扣血时不得先取整。
 */
public interface DecimalHealthTarget {
    BigDecimal getHpDecimal();

    BigDecimal getMaxHpDecimal();

    /** 按小数扣除生命；实现方负责扣减且不得先取整。 */
    void deductHpDecimal(BigDecimal amount);
}
