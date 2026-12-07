package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.Objects;

/** 仅保存地图生成数据；不包含战斗、奖励或事件状态。 */
public record Room(int stage, int roomIndex, int x, int y, RoomType type) {
    public Room {
        if (stage < 1 || stage > 3 || roomIndex < 1 || roomIndex > 6) {
            throw new IllegalArgumentException("Expected stage 1..3 and room index 1..6");
        }
        Objects.requireNonNull(type, "type");
    }

    public boolean isEntrance() {
        return roomIndex == 1;
    }

    public boolean isFinal() {
        return roomIndex == 6;
    }
}
