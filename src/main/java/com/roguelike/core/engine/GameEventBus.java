package com.roguelike.core.engine;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class GameEventBus {
    private final List<GameEventListener> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(GameEventListener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void publish(GameEvent event) {
        if (event != null) listeners.forEach(l -> l.onEvent(event));
    }
}
