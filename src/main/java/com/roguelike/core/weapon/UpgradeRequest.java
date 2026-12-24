package com.roguelike.core.weapon;

/**
 * 铁匠铺购物车中的一条强化请求（任务书 C-4）。
 *
 * @param optionId 强化项 ID，必须来自 {@link WeaponUpgradeOption}
 * @param quantity 本次购买级数，必须为正整数
 */
public record UpgradeRequest(String optionId, int quantity) {
}
