package com.roguelike.core.common;

/** 敌人动作分级：决定普通硬直与电系【震颤】打断的适用范围。 */
public enum ActionTier {
    TIER_1_NORMAL(false, 0.0), // 1 类普通攻击：可被普攻硬直、减速
    TIER_2_ELITE(true, 1.0),   // 2 类精英重技：常规霸体，唯有电系【震颤】满值可强制打断
    TIER_3_BOSS(true, 1.5);    // 3 类首领杀招：高阈值霸体，唯有高阈值【震颤】满值可破招打断

    private final boolean superArmor;
    private final double chargeDuration;

    ActionTier(boolean superArmor, double chargeDuration) {
        this.superArmor = superArmor;
        this.chargeDuration = chargeDuration;
    }

    public boolean hasSuperArmor() {
        return superArmor;
    }

    public double getChargeDuration() {
        return chargeDuration;
    }
}
