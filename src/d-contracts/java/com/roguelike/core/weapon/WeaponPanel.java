package com.roguelike.core.weapon;

/** C 的临时四维快照，单位及计算方式由武器模块定义。 */
public record WeaponPanel(int attack, double attackSpeed, double criticalChance, double range) {}
