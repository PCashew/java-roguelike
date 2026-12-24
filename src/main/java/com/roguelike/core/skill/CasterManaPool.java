package com.roguelike.core.skill;

import com.roguelike.core.weapon.WeaponBalance;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * C 的默认法力账本实现（建议的唯一维护者，除非 A 已维护真实法力）。
 *
 * <p>精度约定：所有余额/恢复/消耗均使用 {@link BigDecimal}，内部统一保留 6 位小数，
 * 不把 2.3 这类恢复量取整。最大值上限约束在 restore / restoreFull / tick 中统一执行。</p>
 */
public final class CasterManaPool implements ManaLedger {

    private static final int INTERNAL_SCALE = 6;

    private final BigDecimal maxMana;
    private final BigDecimal regenPerSecond;
    private BigDecimal mana;

    public CasterManaPool() {
        this(WeaponBalance.DEFAULT_MAX_MANA,
                WeaponBalance.DEFAULT_MANA_REGEN_PER_SECOND);
    }

    /** 以满蓝开局。 */
    public CasterManaPool(BigDecimal maxMana, BigDecimal regenPerSecond) {
        this(maxMana, maxMana, regenPerSecond);
    }

    public CasterManaPool(BigDecimal initialMana, BigDecimal maxMana, BigDecimal regenPerSecond) {
        this.maxMana = normalize(Objects.requireNonNull(maxMana, "maxMana"));
        this.regenPerSecond = normalize(Objects.requireNonNull(regenPerSecond, "regenPerSecond"));
        BigDecimal initial = normalize(Objects.requireNonNull(initialMana, "initialMana"));
        if (this.maxMana.signum() < 0) {
            throw new IllegalArgumentException("最大法力不能为负");
        }
        if (this.regenPerSecond.signum() < 0) {
            throw new IllegalArgumentException("自然回蓝速度不能为负");
        }
        if (initial.signum() < 0 || initial.compareTo(this.maxMana) > 0) {
            throw new IllegalArgumentException("初始法力必须位于 [0, maxMana]");
        }
        this.mana = initial;
    }

    @Override
    public BigDecimal mana() {
        return mana;
    }

    @Override
    public BigDecimal maxMana() {
        return maxMana;
    }

    @Override
    public BigDecimal regenPerSecond() {
        return regenPerSecond;
    }

    @Override
    public boolean spend(BigDecimal amount) {
        BigDecimal cost = requireNonNegative(amount, "法力消耗");
        if (mana.compareTo(cost) < 0) {
            return false;
        }
        mana = normalize(mana.subtract(cost));
        return true;
    }

    @Override
    public void restore(BigDecimal amount) {
        BigDecimal gain = requireNonNegative(amount, "法力恢复量");
        if (gain.signum() == 0) {
            return;
        }
        BigDecimal next = mana.add(gain);
        mana = normalize(next.compareTo(maxMana) > 0 ? maxMana : next);
    }

    @Override
    public void restoreFull() {
        mana = maxMana;
    }

    @Override
    public void tick(double deltaSeconds) {
        if (Double.isNaN(deltaSeconds) || Double.isInfinite(deltaSeconds) || deltaSeconds < 0) {
            throw new IllegalArgumentException("deltaSeconds 必须为非负有限数");
        }
        if (deltaSeconds == 0 || regenPerSecond.signum() == 0 || mana.compareTo(maxMana) >= 0) {
            return;
        }
        BigDecimal gain = regenPerSecond.multiply(BigDecimal.valueOf(deltaSeconds));
        BigDecimal next = mana.add(gain);
        mana = normalize(next.compareTo(maxMana) > 0 ? maxMana : next);
    }

    @Override
    public ManaSnapshot snapshot() {
        return new ManaSnapshot(mana, maxMana, regenPerSecond);
    }

    private static BigDecimal requireNonNegative(BigDecimal value, String label) {
        BigDecimal normalized = normalize(Objects.requireNonNull(value, label));
        if (normalized.signum() < 0) {
            throw new IllegalArgumentException(label + "不能为负");
        }
        return normalized;
    }

    private static BigDecimal normalize(BigDecimal value) {
        return value.setScale(INTERNAL_SCALE, RoundingMode.HALF_UP);
    }
}
