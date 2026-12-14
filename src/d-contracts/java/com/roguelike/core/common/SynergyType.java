package com.roguelike.core.common;

/** D 独立编译使用的 v1.2 枚举常量。正式源码存在时以正式类型为准。 */
public enum SynergyType {
    POISON_FIRE, POISON_ELECTRIC, POISON_PHYSICAL,
    FIRE_ELECTRIC, FIRE_PHYSICAL, ELECTRIC_PHYSICAL;

    /** v1.2 的无序刻印配对，空槽或同属性没有联动。 */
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
