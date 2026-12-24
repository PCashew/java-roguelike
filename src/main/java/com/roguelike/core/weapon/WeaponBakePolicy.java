package com.roguelike.core.weapon;

import com.roguelike.core.combat.BakedWeaponStats;
import com.roguelike.core.common.ElementType;

/**
 * B 的面板预烘培策略端口。
 *
 * <p>归属约定：B 是面板预烘培缓存的唯一维护者。C 的
 * {@link IWeaponController#exportBakedStats(WeaponKind)} 只把“当前真实武器状态”
 * 投影成 {@link BakedWeaponStats}；刻印系数、削防/削抗、已激活联动等由 B 注入的
 * 策略计算。C 不缓存该结果，也不保存第二份联动记录。</p>
 */
@FunctionalInterface
public interface WeaponBakePolicy {

    /**
     * 把 C 的真实状态投影为 B 的烘焙快照。
     *
     * @param kind             武器
     * @param panel            当前四维面板
     * @param actionMultiplier 招式倍率（剑 1.0 / 弓 1.1）
     * @param arcaneBowMode    是否为奥术法弓形态
     * @param slot0            主刻印，可为 null
     * @param slot1            副刻印，可为 null
     */
    BakedWeaponStats bake(WeaponKind kind, WeaponPanel panel, double actionMultiplier,
                          boolean arcaneBowMode, ElementType slot0, ElementType slot1);
}
