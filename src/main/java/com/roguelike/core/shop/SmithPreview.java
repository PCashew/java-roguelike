package com.roguelike.core.shop;

import com.roguelike.core.weapon.UpgradePreview;
import com.roguelike.core.weapon.WeaponKind;

/** 同一次查询的武器预览、费用及可提交状态。 */
public record SmithPreview(WeaponKind targetWeapon, UpgradePreview weaponPreview,
                           int totalCost, boolean canCommit, String reason) {}
