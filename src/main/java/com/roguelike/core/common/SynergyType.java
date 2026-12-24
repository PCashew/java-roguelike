package com.roguelike.core.common;

/** 六大唯一跨属性联动（C(4,2) = 6，主副刻印无序配对）。 */
public enum SynergyType {
    POISON_FIRE,       // 腐败爆燃
    POISON_ELECTRIC,   // 神经电解
    POISON_PHYSICAL,   // 泣血兵刃
    FIRE_ELECTRIC,     // 等离子超载
    FIRE_PHYSICAL,     // 熔火重击
    ELECTRIC_PHYSICAL; // 雷霆断头台

    /** 根据主副刻印属性解析唯一联动；空槽、同属性或未知配对返回 null。 */
    public static SynergyType resolve(ElementType a, ElementType b) {
        if (a == null || b == null || a == b) {
            return null;
        }
        if (a == ElementType.POISON || b == ElementType.POISON) {
            if (a == ElementType.FIRE || b == ElementType.FIRE) return POISON_FIRE;
            if (a == ElementType.ELECTRIC || b == ElementType.ELECTRIC) return POISON_ELECTRIC;
            return POISON_PHYSICAL;
        }
        if (a == ElementType.FIRE || b == ElementType.FIRE) {
            return a == ElementType.ELECTRIC || b == ElementType.ELECTRIC ? FIRE_ELECTRIC : FIRE_PHYSICAL;
        }
        return ELECTRIC_PHYSICAL;
    }
}
