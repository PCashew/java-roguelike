package com.roguelike.core.entity;

import com.roguelike.core.common.ActionTier;

/** 敌人与 Boss 专属控制接口（由成员 A 实现，供成员 B 的电系震颤与物理处决调用）。 */
public interface IEnemyActor extends ICombatTarget {
    /** 当前正在执行的动作级别（1/2/3 类）。 */
    ActionTier getCurrentActionTier();

    /** 是否处于 2/3 类大招红光蓄力阶段。 */
    boolean isWindingUp();

    /**
     * 电系【震颤】累积与强制打断接口。
     *
     * @param amount 本次增加的震颤值
     * @return 若震颤条叠满并成功打断 2/3 类蓄力使其进入瘫痪，返回 true
     */
    boolean addTremorAndTryInterrupt(int amount);

    /**
     * 物理系【处决刻度】累积接口。
     *
     * @param amount                   本次增加的处决刻度
     * @param extraThresholdFromPoison 毒系削防带来的额外阈值拓宽（未激活联动时为 0）
     * @return 若刻度叠满触发 2.5x 纯物理处决斩杀，返回 true
     */
    boolean addExecutionMark(int amount, int extraThresholdFromPoison);
}
