package com.roguelike.core.weapon;

/**
 * 整单强化预览结果（任务书 C-4）。
 *
 * <p>校验失败时 {@code before} 与 {@code after} 均为当前真实面板，方便 D 回显。</p>
 */
public record UpgradePreview(
        boolean valid,
        String reason,
        WeaponPanel before,
        WeaponPanel after) {
}
