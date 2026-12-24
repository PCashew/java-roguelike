package com.roguelike.core.dungeon;

/** 当前一局内的房间标识，字段沿用已确认协议。 */
public record RoomRef(int stage, int roomIndex) {
    public RoomRef {
        if (stage < 1 || stage > 3 || roomIndex < 1 || roomIndex > 6) {
            throw new IllegalArgumentException("Expected stage 1..3 and room index 1..6");
        }
    }
}
