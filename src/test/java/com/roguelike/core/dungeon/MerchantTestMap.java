package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.ArrayList;
import java.util.List;

/** 仅供旧行商回归。把第三层商店与第一层末房对调，保留同层两店及最终房传送场景。 */
public final class MerchantTestMap {
    private MerchantTestMap() {}

    public static DungeonMap withFinalShop(DungeonMap map) {
        Room end = map.getFinalRoom(1);
        List<Room> rooms = new ArrayList<>();
        for (Room room : map.getRooms()) {
            RoomType type = room.type();
            if (room.equals(end)) type = RoomType.SHOP;
            else if (room.stage() == 3 && type == RoomType.SHOP) type = end.type();
            rooms.add(new Room(room.stage(), room.roomIndex(), room.x(), room.y(), type));
        }
        return new DungeonMap(List.of(map.getGraph(1), map.getGraph(2), map.getGraph(3)), rooms);
    }
}
