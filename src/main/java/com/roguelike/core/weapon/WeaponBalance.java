package com.roguelike.core.weapon;

import java.math.BigDecimal;

/**
 * C 模块的数值集中表。
 *
 * <p>总纲已定死的值：剑白值 19 / 倍率 1.0，弓白值 17 / 倍率 1.1，右键抵挡 0.35s、
 * 冷却 5.0s，抵挡成功剑系伤害与范围 +50%，奥术法弓回蓝 25% 最大法力。
 * 其余四维初值、回蓝/耗蓝数值为 C 的可调平衡参数，联调时可整体替换而不影响接口。</p>
 */
public final class WeaponBalance {

    public static final int SWORD_BASE_ATTACK = 19;
    public static final double SWORD_ACTION_MULTIPLIER = 1.0;
    public static final double SWORD_BASE_ATTACK_SPEED = 1.35;
    public static final double SWORD_BASE_CRIT = 0.05;
    public static final double SWORD_BASE_RANGE = 1.8;

    public static final int BOW_BASE_ATTACK = 17;
    public static final double BOW_ACTION_MULTIPLIER = 1.1;
    public static final double BOW_BASE_ATTACK_SPEED = 0.95;
    public static final double BOW_BASE_CRIT = 0.10;
    public static final double BOW_BASE_RANGE = 6.0;

    /** 0.35 秒抵挡窗口。 */
    public static final double BLOCK_WINDOW_SECONDS = 0.35;
    /** 右键统一冷却 5.0 秒。 */
    public static final double BLOCK_COOLDOWN_SECONDS = 5.0;
    /** 抵挡成功时剑系交叉次元斩的伤害与范围倍率。 */
    public static final double BLOCK_SUCCESS_SWORD_BONUS = 1.5;
    /** 奥术法弓右键抵挡成功/障壁命中时的回蓝比例（最大法力）。 */
    public static final BigDecimal ARCANE_BARRIER_MANA_REFUND_RATIO = new BigDecimal("0.25");
    /** 奥术箭单发耗蓝。 */
    public static final BigDecimal ARCANE_ARROW_MANA_COST = new BigDecimal("12");
    /** 奥术箭命中怪物/可摧毁障碍物单次回蓝。 */
    public static final BigDecimal ARCANE_HIT_MANA_REFUND = new BigDecimal("4");
    /** 默认最大法力。 */
    public static final BigDecimal DEFAULT_MAX_MANA = new BigDecimal("100");
    /** 默认每秒自然回蓝。 */
    public static final BigDecimal DEFAULT_MANA_REGEN_PER_SECOND = new BigDecimal("4");
    /** 奥术障壁震退半径（世界单位）。 */
    public static final double ARCANE_BARRIER_RADIUS = 3.0;

    private WeaponBalance() {
    }
}
