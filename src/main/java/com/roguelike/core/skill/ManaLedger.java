package com.roguelike.core.skill;

import java.math.BigDecimal;

/**
 * 法力账本端口。
 *
 * <p>成员 A / C 必须先确认唯一维护者。C 的建议是：由 C 持有默认
 * {@link CasterManaPool}，因为奥术法弓的耗蓝、命中回蓝、抵挡回蓝、自然回蓝
 * 都在 C 模块内闭环；A 只读取 {@link #snapshot()} 并写入 PlayerResourceSnapshot。
 * 如果 A 已有真实法力模块，则注入一个委托 A 的适配器，删除默认实现的使用，
 * 禁止两边各存一份余额。</p>
 */
public interface ManaLedger {

    BigDecimal mana();

    BigDecimal maxMana();

    BigDecimal regenPerSecond();

    /**
     * 尝试扣除法力。
     *
     * @return 余额足够并扣除成功返回 true；不足返回 false 且不改变余额
     */
    boolean spend(BigDecimal amount);

    /**
     * 按指定小数恢复法力，结果不超过最大法力。
     *
     * @throws IllegalArgumentException amount 为负数时
     */
    void restore(BigDecimal amount);

    void restoreFull();

    /** 每个逻辑帧由 A 调用，用于自然回蓝。 */
    void tick(double deltaSeconds);

    ManaSnapshot snapshot();
}
