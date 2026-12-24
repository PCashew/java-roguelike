package com.roguelike.core.entity;

/**
 * 凡可被武器命中的目标（怪物、Boss、可摧毁障碍物、玩家）均实现此接口。
 * 协议来自 v1.2 接口契约；实体与状态由成员 A 实现。
 */
public interface ICombatTarget {
    String getId();

    double getX();

    double getY();

    double getRadius();

    int getHp();

    int getMaxHp();

    /** 仅由 IDamagePipeline 批处理后调用 1 次。 */
    void deductHp(int finalDamage);

    /** 当前有效物防（最低为 0）。 */
    int getPhysicalDefense();

    /** 当前有效魔抗（最低可被毒系削至 -50）。 */
    int getMagicResistance();

    /** Step 1 优先破防削抗。 */
    void applyPreHitShred(int defReduction, int resReduction);

    /** 是否为可摧毁障碍物（供【奥术法弓】判定命中回蓝）。 */
    boolean isDestructibleObstacle();
}
