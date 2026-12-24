package com.roguelike.core.weapon;

import com.roguelike.core.common.ElementType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 单把武器的真实状态（C 私有可变模型，不直接暴露给 D）。
 *
 * <p>所有外部写入都必须经过 {@link WeaponController}，以保证刻印互斥、
 * 强化原子性和策略批次可回滚。</p>
 */
final class WeaponState {

    private final WeaponKind kind;
    private final int baseAttack;
    private final double baseAttackSpeed;
    private final double baseCrit;
    private final double baseRange;
    private final double actionMultiplier;

    private boolean evolved;
    private final ElementType[] slots = new ElementType[2];
    private final Map<WeaponUpgradeOption, Integer> upgradeLevels =
            new EnumMap<>(WeaponUpgradeOption.class);

    private int strategyAttackBonus;
    private double strategyAttackSpeedBonus;
    private double strategyCritBonus;
    private double strategyRangeBonus;

    private WeaponState(WeaponKind kind, int baseAttack, double baseAttackSpeed,
                        double baseCrit, double baseRange, double actionMultiplier) {
        this.kind = kind;
        this.baseAttack = baseAttack;
        this.baseAttackSpeed = baseAttackSpeed;
        this.baseCrit = baseCrit;
        this.baseRange = baseRange;
        this.actionMultiplier = actionMultiplier;
    }

    static WeaponState defaults(WeaponKind kind) {
        if (kind == WeaponKind.SWORD) {
            return new WeaponState(kind,
                    WeaponBalance.SWORD_BASE_ATTACK,
                    WeaponBalance.SWORD_BASE_ATTACK_SPEED,
                    WeaponBalance.SWORD_BASE_CRIT,
                    WeaponBalance.SWORD_BASE_RANGE,
                    WeaponBalance.SWORD_ACTION_MULTIPLIER);
        }
        if (kind == WeaponKind.BOW) {
            return new WeaponState(kind,
                    WeaponBalance.BOW_BASE_ATTACK,
                    WeaponBalance.BOW_BASE_ATTACK_SPEED,
                    WeaponBalance.BOW_BASE_CRIT,
                    WeaponBalance.BOW_BASE_RANGE,
                    WeaponBalance.BOW_ACTION_MULTIPLIER);
        }
        throw new IllegalArgumentException("未知武器: " + kind);
    }

    WeaponKind kind() {
        return kind;
    }

    boolean evolved() {
        return evolved;
    }

    void setEvolved(boolean evolved) {
        this.evolved = evolved;
        for (WeaponUpgradeOption option : WeaponUpgradeOption.values()) {
            if (option.weaponKind() == kind
                    && option.stat() == WeaponUpgradeOption.Stat.AWAKEN) {
                setLevel(option, evolved ? 1 : 0);
            }
        }
    }

    boolean arcaneBowMode() {
        return kind == WeaponKind.BOW && evolved;
    }

    double actionMultiplier() {
        return actionMultiplier;
    }

    ElementType inscription(int slotIndex) {
        return slots[slotIndex];
    }

    void setInscription(int slotIndex, ElementType element) {
        slots[slotIndex] = element;
    }

    List<ElementType> elements() {
        List<ElementType> result = new ArrayList<>(2);
        if (slots[0] != null) {
            result.add(slots[0]);
        }
        if (slots[1] != null) {
            result.add(slots[1]);
        }
        return List.copyOf(result);
    }

    boolean hasAnyInscription() {
        return slots[0] != null || slots[1] != null;
    }

    int level(WeaponUpgradeOption option) {
        return upgradeLevels.getOrDefault(option, 0);
    }

    void setLevel(WeaponUpgradeOption option, int level) {
        if (level <= 0) {
            upgradeLevels.remove(option);
        } else {
            upgradeLevels.put(option, level);
        }
    }

    Map<WeaponUpgradeOption, Integer> levels() {
        return Map.copyOf(upgradeLevels);
    }

    /**
     * 计算当前四维面板。强化等级与策略永久加成分别进入同一面板，但互不覆盖。
     */
    WeaponPanel panel() {
        int attack = baseAttack;
        double attackSpeed = baseAttackSpeed;
        double crit = baseCrit;
        double range = baseRange;

        for (Map.Entry<WeaponUpgradeOption, Integer> entry : upgradeLevels.entrySet()) {
            WeaponUpgradeOption option = entry.getKey();
            int level = entry.getValue();
            switch (option.stat()) {
                case ATTACK -> attack += (int) Math.round(level * option.perLevel());
                case ATTACK_SPEED -> attackSpeed += level * option.perLevel();
                case CRITICAL_CHANCE -> crit += level * option.perLevel();
                case RANGE -> range += level * option.perLevel();
                case AWAKEN -> {
                    // AWAKEN 没有面板数值，只通过 evolved 标志生效。
                }
                default -> throw new IllegalStateException("未知强化维度: " + option.stat());
            }
        }

        attack += strategyAttackBonus;
        attackSpeed += strategyAttackSpeedBonus;
        crit += strategyCritBonus;
        range += strategyRangeBonus;
        return new WeaponPanel(attack, attackSpeed, crit, range);
    }

    void applyStrategyEffect(WeaponStrategyEffect effect) {
        switch (effect.stat()) {
            case ATTACK -> strategyAttackBonus += (int) Math.round(effect.amount());
            case ATTACK_SPEED -> strategyAttackSpeedBonus += effect.amount();
            case CRITICAL_CHANCE -> strategyCritBonus += effect.amount();
            case RANGE -> strategyRangeBonus += effect.amount();
            case AWAKEN -> setEvolved(true);
            default -> throw new IllegalStateException("未知策略维度: " + effect.stat());
        }
    }

    WeaponState copy() {
        WeaponState copy = new WeaponState(kind, baseAttack, baseAttackSpeed, baseCrit,
                baseRange, actionMultiplier);
        copy.evolved = evolved;
        copy.slots[0] = slots[0];
        copy.slots[1] = slots[1];
        copy.upgradeLevels.putAll(upgradeLevels);
        copy.strategyAttackBonus = strategyAttackBonus;
        copy.strategyAttackSpeedBonus = strategyAttackSpeedBonus;
        copy.strategyCritBonus = strategyCritBonus;
        copy.strategyRangeBonus = strategyRangeBonus;
        return copy;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof WeaponState that)) {
            return false;
        }
        return kind == that.kind
                && baseAttack == that.baseAttack
                && Double.compare(baseAttackSpeed, that.baseAttackSpeed) == 0
                && Double.compare(baseCrit, that.baseCrit) == 0
                && Double.compare(baseRange, that.baseRange) == 0
                && Double.compare(actionMultiplier, that.actionMultiplier) == 0
                && evolved == that.evolved
                && Arrays.equals(slots, that.slots)
                && upgradeLevels.equals(that.upgradeLevels)
                && strategyAttackBonus == that.strategyAttackBonus
                && Double.compare(strategyAttackSpeedBonus, that.strategyAttackSpeedBonus) == 0
                && Double.compare(strategyCritBonus, that.strategyCritBonus) == 0
                && Double.compare(strategyRangeBonus, that.strategyRangeBonus) == 0;
    }

    @Override
    public int hashCode() {
        int result = kind.hashCode();
        result = 31 * result + baseAttack;
        result = 31 * result + Double.hashCode(baseAttackSpeed);
        result = 31 * result + Double.hashCode(baseCrit);
        result = 31 * result + Double.hashCode(baseRange);
        result = 31 * result + Double.hashCode(actionMultiplier);
        result = 31 * result + Boolean.hashCode(evolved);
        result = 31 * result + Arrays.hashCode(slots);
        result = 31 * result + upgradeLevels.hashCode();
        result = 31 * result + strategyAttackBonus;
        result = 31 * result + Double.hashCode(strategyAttackSpeedBonus);
        result = 31 * result + Double.hashCode(strategyCritBonus);
        result = 31 * result + Double.hashCode(strategyRangeBonus);
        return result;
    }
}
