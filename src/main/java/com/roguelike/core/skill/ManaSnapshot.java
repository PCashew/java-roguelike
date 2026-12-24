package com.roguelike.core.skill;

import java.math.BigDecimal;

/**
 * 法力只读快照（供 A 组装 PlayerResourceSnapshot / HUD 读取）。
 *
 * <p>本记录只读，不提供写入口；真实余额的唯一维护者是注入的 {@link ManaLedger}。</p>
 */
public record ManaSnapshot(
        BigDecimal mana,
        BigDecimal maxMana,
        BigDecimal regenPerSecond) {
}
