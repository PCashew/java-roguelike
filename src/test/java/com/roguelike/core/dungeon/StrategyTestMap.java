package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.ArrayList;
import java.util.List;

import static com.roguelike.core.common.RoomType.*;

/** 仅用于策略回归，保留旧种子 1 的两间同层精英，便于独立验证多奖励与回滚。 */
public final class StrategyTestMap {
    private StrategyTestMap() {}

    public static DungeonMap withTwoElites(List<RoomGraph> layouts) {
        RoomType[] types = {
            COMBAT, ELITE, REST, ELITE, REST, COMBAT,
            COMBAT, SHOP, COMBAT, COMBAT, SMITH, COMBAT,
            COMBAT, SMITH, ELITE, COMBAT, SHOP, BOSS
        };
        List<Room> rooms = new ArrayList<>();
        for (int i = 0; i < types.length; i++) {
            int index = i % 6 + 1;
            RoomGraph.Position position = layouts.get(i / 6).getPosition(index);
            rooms.add(new Room(i / 6 + 1, index, position.x(), position.y(), types[i]));
        }
        return new DungeonMap(layouts, rooms);
    }
}
