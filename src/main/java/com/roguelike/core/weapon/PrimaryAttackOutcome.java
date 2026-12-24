package com.roguelike.core.weapon;

/** 一次左键普攻的发射结果，供 UI/音效反馈“为什么没射出去”。 */
public enum PrimaryAttackOutcome {
    /** 已产生攻击事件。 */
    EMITTED,
    /** 奥术法弓法力不足。 */
    NO_MANA,
    /** 奥术法弓尚未镶嵌任何属性刻印，无法产生属性箭。 */
    NO_INSCRIPTION
}
