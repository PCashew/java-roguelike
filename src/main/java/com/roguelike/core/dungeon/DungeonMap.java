package com.roguelike.core.dungeon;

import java.util.List;

/** 一个大层：三张独立六房拓扑和十八个房间。跨层传送不伪装成拓扑边。 */
public final class DungeonMap {
    private final List<RoomGraph> stageGraphs;
    private final List<Room> rooms;

    DungeonMap(List<RoomGraph> stageGraphs, List<Room> rooms) {
        this.stageGraphs = List.copyOf(stageGraphs);
        this.rooms = List.copyOf(rooms);
    }

    public List<Room> getRooms() {
        return rooms;
    }

    public List<Room> getRooms(int stage) {
        checkStage(stage);
        return rooms.subList((stage - 1) * 6, stage * 6);
    }

    public Room getRoom(int stage, int roomIndex) {
        checkStage(stage);
        if (roomIndex < 1 || roomIndex > 6) {
            throw new IllegalArgumentException("Room index must be 1..6");
        }
        return rooms.get((stage - 1) * 6 + roomIndex - 1);
    }

    public RoomGraph getGraph(int stage) {
        checkStage(stage);
        return stageGraphs.get(stage - 1);
    }

    public Room getEntrance(int stage) {
        return getRoom(stage, 1);
    }

    public Room getFinalRoom(int stage) {
        return getRoom(stage, 6);
    }

    public Room getBossRoom() {
        return getRoom(3, 6);
    }

    private void checkStage(int stage) {
        if (stage < 1 || stage > 3) {
            throw new IllegalArgumentException("Stage must be 1..3");
        }
    }
}
