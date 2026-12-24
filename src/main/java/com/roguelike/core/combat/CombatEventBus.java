package com.roguelike.core.combat;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 战斗事件总线：同步、有序、监听器隔离（单个监听器异常不影响结算与其他监听器）。
 * 给 view/界面：在初始化时 {@link #subscribe} 一个监听器，按 {@code CombatEvent} 的子类型分发渲染；
 * 事件在战斗结算过程中同步派发，回调里只读、不要反向修改战斗状态或再次调用 pipeline；
 * 场景销毁时 {@link #unsubscribe} 防止监听器泄漏。
 */
public final class CombatEventBus {
    private final List<CombatEventListener> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(CombatEventListener listener) {
        listeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void unsubscribe(CombatEventListener listener) {
        listeners.remove(listener);
    }

    public void publish(CombatEvent event) {
        Objects.requireNonNull(event, "event");
        for (CombatEventListener listener : listeners) {
            try {
                listener.onEvent(event);
            } catch (RuntimeException ignored) {
                // 视图/第三方监听器异常不得中断战斗结算。
            }
        }
    }
}
