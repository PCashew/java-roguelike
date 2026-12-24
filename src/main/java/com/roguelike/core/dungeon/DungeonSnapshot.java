package com.roguelike.core.dungeon;

import java.util.Map;

/** 静态地图本身不可变。运行状态和待选奖励只复制当前时刻的映射。 */
public record DungeonSnapshot(int actNumber, RoomRef currentRoom, DungeonMap map,
                              Map<RoomRef, RoomState> states, Map<RoomRef, String> pendingEliteRewards,
                              boolean doorsLocked, boolean portalOpen, boolean actCompleted) {
    public DungeonSnapshot {
        states = Map.copyOf(states);
        pendingEliteRewards = Map.copyOf(pendingEliteRewards);
    }

    public int currentStage() {
        return currentRoom.stage();
    }

    public RoomState currentState() {
        return states.get(currentRoom);
    }
}
