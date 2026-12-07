package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** 整个大层统一洗牌；布局由外部提供，不内置未确认的关卡模板。 */
public final class DungeonGenerator {
    public DungeonMap generate(List<RoomGraph> stageLayouts, Random random) {
        Objects.requireNonNull(random, "random");
        List<RoomGraph> layouts = List.copyOf(stageLayouts);
        if (layouts.size() != 3) {
            throw new IllegalArgumentException("An act must contain exactly 3 stage layouts");
        }
        for (RoomGraph layout : layouts) {
            layout.validateStage();
        }

        // 三个入口 COMBAT 和最终 BOSS 已固定，剩余十四个位置共同使用这个池。
        List<RoomType> pool = new ArrayList<>();
        addTypes(pool, RoomType.COMBAT, 5);
        addTypes(pool, RoomType.ELITE, 3);
        addTypes(pool, RoomType.SMITH, 2);
        addTypes(pool, RoomType.SHOP, 2);
        addTypes(pool, RoomType.REST, 2);
        Collections.shuffle(pool, random);

        List<Room> rooms = new ArrayList<>();
        int poolIndex = 0;
        for (int stage = 1; stage <= 3; stage++) {
            RoomGraph layout = layouts.get(stage - 1);
            for (int index = 1; index <= 6; index++) {
                RoomType type;
                if (index == 1) {
                    type = RoomType.COMBAT;
                } else if (stage == 3 && index == 6) {
                    type = RoomType.BOSS;
                } else {
                    type = pool.get(poolIndex++);
                }
                RoomGraph.Position position = layout.getPosition(index);
                rooms.add(new Room(stage, index, position.x(), position.y(), type));
            }
        }
        return new DungeonMap(layouts, rooms);
    }

    private void addTypes(List<RoomType> pool, RoomType type, int count) {
        for (int i = 0; i < count; i++) {
            pool.add(type);
        }
    }
}
