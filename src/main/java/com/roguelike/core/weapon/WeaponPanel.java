package com.roguelike.core.weapon;

/**
 * 武器四维面板（任务书 C-3）。
 *
 * @param attack        当前攻击白值（已含强化与策略加成）
 * @param attackSpeed   每秒攻击次数
 * @param criticalChance 暴击率，0.05 表示 5%
 * @param range         攻击/技能基础范围（世界单位）
 */
public record WeaponPanel(
        int attack,
        double attackSpeed,
        double criticalChance,
        double range) {
}
