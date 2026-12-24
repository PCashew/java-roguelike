package com.roguelike.core.weapon;

/**
 * C 与 A 的窄接口：A 实现该接口来生成弹道、扇形判定、障壁与护盾表现。
 *
 * <p>它是普通回调，不是全局事件总线；不要求 B/D 注册。</p>
 */
@FunctionalInterface
public interface WeaponActionSink {

    WeaponActionSink NOOP = event -> {
    };

    void onWeaponAction(WeaponActionEvent event);
}
