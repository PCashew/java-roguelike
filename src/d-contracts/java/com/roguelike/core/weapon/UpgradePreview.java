package com.roguelike.core.weapon;

/** C 的临时整单预览结果。成功时必须包含强化前后两份面板。 */
public record UpgradePreview(boolean valid, String reason, WeaponPanel before, WeaponPanel after) {}
