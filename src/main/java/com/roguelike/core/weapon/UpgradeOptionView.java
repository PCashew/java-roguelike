package com.roguelike.core.weapon;

/**
 * 给铁匠铺界面展示的强化项只读视图（C 对外查询，D 不直接改武器状态）。
 */
public record UpgradeOptionView(
        String optionId,
        String displayName,
        String description,
        int maxLevel,
        int currentLevel,
        int remainingLevels) {
}
