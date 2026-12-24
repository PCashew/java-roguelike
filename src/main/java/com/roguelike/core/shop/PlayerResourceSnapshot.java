package com.roguelike.core.shop;

import java.math.BigDecimal;
import java.util.Objects;

/** 由资源维护者在使用药水时或行商死亡瞬间采集。 */
public record PlayerResourceSnapshot(BigDecimal hp, BigDecimal maxHp, BigDecimal mana, BigDecimal maxMana) {
    public PlayerResourceSnapshot {
        check(hp, maxHp);
        check(mana, maxMana);
    }

    private static void check(BigDecimal value, BigDecimal maximum) {
        Objects.requireNonNull(value);
        Objects.requireNonNull(maximum);
        if (value.signum() < 0 || value.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("Resource outside [0, maximum]");
        }
    }
}
