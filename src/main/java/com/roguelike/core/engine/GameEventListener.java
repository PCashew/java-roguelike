package com.roguelike.core.engine;

@FunctionalInterface
public interface GameEventListener {
    void onEvent(GameEvent event);
}
