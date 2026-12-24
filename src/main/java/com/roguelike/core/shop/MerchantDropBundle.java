package com.roguelike.core.shop;

import java.math.BigDecimal;

/** A 按战斗编号生成一包金币、一颗限定策略球、五红五蓝。两个小数均为单颗携带量。 */
public record MerchantDropBundle(int goldAmount, BigDecimal healPerRedOrb, BigDecimal manaPerBlueOrb) {
    public static final int RED_ORBS = 5;
    public static final int BLUE_ORBS = 5;
}
