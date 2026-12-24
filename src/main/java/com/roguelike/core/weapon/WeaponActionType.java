package com.roguelike.core.weapon;

/** C 向引擎 A / 渲染层发出的武器动作类型。 */
public enum WeaponActionType {
    /** 剑普攻扇形挥砍。 */
    SWORD_SLASH,
    /** 拔刀剑改装后的穿透性次元剑气。 */
    DIMENSIONAL_SLASH,
    /** 右键抵挡成功后衔接的交叉次元斩。 */
    CROSS_SLASH,
    /** 未改装弓的物理白板箭。 */
    PHYSICAL_ARROW,
    /** 奥术法弓的纯属性箭。 */
    ARCANE_ARROW,
    /** 奥术法弓右键的震退障壁。 */
    ARCANE_BARRIER,
    /** 0.35 秒抵挡窗口开启。 */
    BLOCK_OPENED,
    /** 窗口内成功免除一次直接伤害。 */
    BLOCK_SUCCESS,
    /** 抵挡窗口结束（无论是否成功）。 */
    BLOCK_CLOSED
}
