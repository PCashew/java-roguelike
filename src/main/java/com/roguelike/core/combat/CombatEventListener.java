package com.roguelike.core.combat;

/** 战斗事件监听器（逻辑线程同步回调；UI 层只读消费，不反向改动结算状态）。 */
@FunctionalInterface
public interface CombatEventListener {
    void onEvent(CombatEvent event);
}
