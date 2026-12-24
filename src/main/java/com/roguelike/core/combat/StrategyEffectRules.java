package com.roguelike.core.combat;

/**
 * 策略卡应用到 B 战斗属性状态时的数值（暂定默认值，待团队正式策略表确认）。
 * 说明：正式卡池尚未配置，当前不按卡牌 ID 写死任何效果；只按卡牌 payload 类型处理：
 * - 带 elementType 的属性策略：每张提升该元素倍率 elementPowerGainPerCard；
 * - 带 synergyType 的联动策略：每张提升该联动效果层级 synergyLevelsPerCard。
 * 成员 D 仍独占“已获取策略/联动”的全局记录，B 只维护实际战斗数值。
 */
public record StrategyEffectRules(
    double elementPowerGainPerCard,
    int synergyLevelsPerCard,
    double maxElementPower,
    int maxSynergyLevel
) {
    public StrategyEffectRules {
        if (!Double.isFinite(elementPowerGainPerCard) || elementPowerGainPerCard < 0.0) {
            throw new IllegalArgumentException("elementPowerGainPerCard must be finite and non-negative");
        }
        if (synergyLevelsPerCard < 0 || maxSynergyLevel < 0) {
            throw new IllegalArgumentException("synergy level values must be non-negative");
        }
        if (!Double.isFinite(maxElementPower) || maxElementPower <= 0.0) {
            throw new IllegalArgumentException("maxElementPower must be finite and positive");
        }
    }

    public static StrategyEffectRules defaults() {
        return new StrategyEffectRules(0.1, 1, 10.0, 5);
    }
}
