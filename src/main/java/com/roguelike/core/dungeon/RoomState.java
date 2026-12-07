package com.roguelike.core.dungeon;

/** 不可变的运行状态快照；创建副本不会改变 DungeonRuntime 内的真实状态。 */
public record RoomState(
    boolean visited,
    boolean completed,
    boolean rewardGranted,
    boolean eventOpened,
    boolean eventCompleted,
    RoomEventType eventType
) {}
