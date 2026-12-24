package com.roguelike.core.common;

/** 四大主属性刻印（v1.2：合并原 α/β 分支为单一核心属性）。 */
public enum ElementType {
    POISON,   // 毒系：魔法伤，优先融甲削抗(最低-50) + DoT 传染
    FIRE,     // 火系：魔法伤，叠火种加攻 + 满 100 层红莲爆破
    ELECTRIC, // 电系：魔法伤，麻痹减速 + 闪电链 + 震颤条打断 2/3 类蓄力
    PHYSICAL  // 物理：物理伤，强化白值 + 处决刻度触发 2.5x 斩杀
}
