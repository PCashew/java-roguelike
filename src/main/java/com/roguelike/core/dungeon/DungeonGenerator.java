package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** 先分配特殊房间所在的小层，再在每层内随机排布；布局由外部提供，不内置未确认的关卡模板。 */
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

        // 前两层可选 2～6，第三层需留出 6 号 Boss 房。
        int[] eliteRooms = {2 + random.nextInt(5), 2 + random.nextInt(5), 2 + random.nextInt(4)};

        // 两种商店分别独立抽取前两层之一。随机排除一层，另两层各放一间休息房。
        int earlySmith = 1 + random.nextInt(2);
        int earlyShop = 1 + random.nextInt(2);
        int noRest = 1 + random.nextInt(3);

        List<Room> rooms = new ArrayList<>();
        for (int stage = 1; stage <= 3; stage++) {
            List<RoomType> pool = new ArrayList<>();
            if (stage == 3 || stage == earlySmith) pool.add(RoomType.SMITH);
            if (stage == 3 || stage == earlyShop) pool.add(RoomType.SHOP);
            if (stage != noRest) pool.add(RoomType.REST);

            // 扣除入口、精英和第三层 Boss 后，剩余空位补普通战斗房。
            int available = stage == 3 ? 3 : 4;
            while (pool.size() < available) pool.add(RoomType.COMBAT);
            Collections.shuffle(pool, random);
            int poolIndex = 0;
            RoomGraph layout = layouts.get(stage - 1);
            for (int index = 1; index <= 6; index++) {
                RoomType type;
                if (index == 1) {
                    type = RoomType.COMBAT;
                } else if (stage == 3 && index == 6) {
                    type = RoomType.BOSS;
                } else if (index == eliteRooms[stage - 1]) {
                    type = RoomType.ELITE;
                } else {
                    type = pool.get(poolIndex++);
                }
                RoomGraph.Position position = layout.getPosition(index);
                rooms.add(new Room(stage, index, position.x(), position.y(), type));
            }
        }
        return new DungeonMap(layouts, rooms);
    }
}
