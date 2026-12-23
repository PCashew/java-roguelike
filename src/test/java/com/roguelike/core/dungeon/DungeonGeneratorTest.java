package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** 无测试框架依赖；这里的坐标和边仅为测试数据，不是正式游戏布局。 */
public final class DungeonGeneratorTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        DungeonGenerator generator = new DungeonGenerator();
        List<RoomGraph> layouts = List.of(fixture(0), fixture(10), fixture(-10));
        Map<RoomType, Integer> expected = Map.of(
            RoomType.COMBAT, 8, RoomType.ELITE, 3, RoomType.SMITH, 2,
            RoomType.SHOP, 2, RoomType.REST, 2, RoomType.BOSS, 1
        );
        Set<List<Integer>> specialStages = new HashSet<>();
        Set<RoomRef> elitePositions = new HashSet<>();
        Set<List<Room>> distributions = new HashSet<>();
        for (int seed = 0; seed < 1000; seed++) {
            DungeonMap map = generator.generate(layouts, new Random(seed));
            check(map.getRooms().size() == 18, "Act must have 18 rooms");
            Map<RoomType, Integer> counts = new EnumMap<>(RoomType.class);
            for (Room room : map.getRooms()) {
                counts.merge(room.type(), 1, Integer::sum);
                if (room.type() == RoomType.ELITE) {
                    elitePositions.add(new RoomRef(room.stage(), room.roomIndex()));
                }
                RoomGraph.Position position = map.getGraph(room.stage()).getPosition(room.roomIndex());
                check(room.x() == position.x() && room.y() == position.y(), "Coordinates changed");
            }
            check(counts.equals(expected), "Incorrect act-wide quotas");
            for (int stage = 1; stage <= 3; stage++) {
                check(map.getRooms(stage).stream().filter(r -> r.type() == RoomType.ELITE).count() == 1,
                    "Expected one elite per stage");
                check(map.getRooms(stage).size() == 6, "Stage must have 6 rooms");
                check(map.getEntrance(stage).type() == RoomType.COMBAT, "Entrance must be COMBAT");
                check(map.getEntrance(stage).isEntrance(), "Entrance flag");
                check(map.getFinalRoom(stage).isFinal(), "Final-room flag");
                RoomGraph graph = map.getGraph(stage);
                check(graph.isConnected(), "Disconnected stage");
                check(graph.getReachableRooms(1).size() == 6, "Not every room reachable");
                check(graph.getReachableRooms(1).contains(6), "Exit unreachable");
                for (int id = 1; id <= 6; id++) {
                    check(!graph.getNeighbors(id).isEmpty(), "Isolated room");
                    for (int next : graph.getNeighbors(id)) {
                        check(graph.areAdjacent(next, id), "Edges must be bidirectional");
                    }
                }
            }
            check(map.getBossRoom().stage() == 3 && map.getBossRoom().roomIndex() == 6,
                "Boss must occupy stage 3 room 6");
            check(map.getBossRoom().type() == RoomType.BOSS, "Boss type");
            check(map.getGraph(3).getReachableRooms(1).contains(map.getBossRoom().roomIndex()),
                "Boss unreachable from final-stage entrance");
            check(map.getRooms().equals(generator.generate(layouts, new Random(seed)).getRooms()),
                "Fixed seed must reproduce the same result");
            // 固定按房型统计早期两店的所在层和没有休息房的小层。
            int smith = 0;
            int shop = 0;
            int noRest = 0;
            for (int stage = 1; stage <= 3; stage++) {
                List<Room> rooms = map.getRooms(stage);
                if (stage < 3 && rooms.stream().anyMatch(r -> r.type() == RoomType.SMITH)) smith = stage;
                if (stage < 3 && rooms.stream().anyMatch(r -> r.type() == RoomType.SHOP)) shop = stage;
                if (rooms.stream().noneMatch(r -> r.type() == RoomType.REST)) noRest = stage;
            }
            specialStages.add(List.of(smith, shop, noRest));
            distributions.add(map.getRooms());
        }
        check(elitePositions.size() == 14, "Not all permitted elite positions were sampled");
        check(distributions.size() > 1, "Random allocation did not vary");
        check(distributions.stream().anyMatch(rooms -> rooms.get(5).type() == RoomType.SMITH),
            "Stage 1 final room must allow a smith");
        check(distributions.stream().anyMatch(rooms -> rooms.get(11).type() == RoomType.SHOP),
            "Stage 2 final room must allow a shop");
        for (int smith : List.of(1, 2)) {
            for (int shop : List.of(1, 2)) {
                for (int noRest : List.of(1, 2, 3)) {
                    check(specialStages.contains(List.of(smith, shop, noRest)), "Missing legal stage combination");
                }
            }
        }

        testInvalidLayouts(generator, layouts);
        testReadOnlyData(generator, layouts);
        testLoader(generator);
        System.out.println("PASS: 1000 generated acts, " + checks + " checks; no production layout supplied.");
    }

    private static RoomGraph fixture(int offset) {
        List<RoomGraph.Position> positions = new ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            positions.add(new RoomGraph.Position(id, offset + (id - 1) % 3, (id - 1) / 3));
        }
        return new RoomGraph(positions, List.of(
            new RoomGraph.Edge(1, 2), new RoomGraph.Edge(2, 3),
            new RoomGraph.Edge(4, 5), new RoomGraph.Edge(5, 6),
            new RoomGraph.Edge(1, 4), new RoomGraph.Edge(2, 5), new RoomGraph.Edge(3, 6)
        ));
    }

    private static void testInvalidLayouts(DungeonGenerator generator, List<RoomGraph> layouts) {
        List<RoomGraph.Position> positions = new ArrayList<>(layouts.get(0).getPositions());
        rejected(() -> generator.generate(List.of(layouts.get(0)), new Random(1)));
        rejected(() -> generator.generate(List.of(layouts.get(0), layouts.get(0),
            new RoomGraph(positions, List.of())), new Random(1)));
        RoomGraph split = new RoomGraph(positions, List.of(
            new RoomGraph.Edge(1, 2), new RoomGraph.Edge(2, 3), new RoomGraph.Edge(3, 1),
            new RoomGraph.Edge(4, 5), new RoomGraph.Edge(5, 6), new RoomGraph.Edge(6, 4)
        ));
        check(split.getPositions().stream().allMatch(p -> !split.getNeighbors(p.id()).isEmpty()),
            "Disconnected fixture must have no isolated nodes");
        check(!split.isConnected() && !split.getReachableRooms(1).contains(6), "Split graph detection");
        rejected(split::validateStage);
        rejected(() -> generator.generate(List.of(layouts.get(0), layouts.get(1), split), new Random(1)));
        rejected(() -> new RoomGraph(positions, List.of(new RoomGraph.Edge(1, 7))));
        rejected(() -> new RoomGraph(positions, List.of(new RoomGraph.Edge(1, 1))));
        rejected(() -> new RoomGraph(List.of(positions.get(0), positions.get(0)), List.of()));
        rejected(() -> new RoomGraph(List.of(positions.get(0), new RoomGraph.Position(2, 0, 0)), List.of()));
        rejected(() -> new RoomGraph(List.of(), List.of()));
        rejected(() -> new RoomGraph.Position(0, 0, 0));
        rejected(() -> new Room(0, 1, 0, 0, RoomType.COMBAT));
        rejected(() -> new Room(1, 7, 0, 0, RoomType.COMBAT));
        rejected(() -> layouts.get(0).getPosition(7));
        rejected(() -> layouts.get(0).areAdjacent(1, 7));
        rejected(() -> new RoomGraph(positions.subList(0, 5), List.of()).validateStage());
        List<RoomGraph.Position> wrongIds = new ArrayList<>(positions.subList(0, 5));
        wrongIds.add(new RoomGraph.Position(7, 2, 1));
        rejected(() -> new RoomGraph(wrongIds, List.of(new RoomGraph.Edge(1, 7))).validateStage());
        DungeonMap map = generator.generate(layouts, new Random(1));
        rejected(() -> map.getRooms(4));
        rejected(() -> map.getRoom(1, 0));
    }

    private static void testReadOnlyData(DungeonGenerator generator, List<RoomGraph> layouts) {
        DungeonMap map = generator.generate(layouts, new Random(1));
        unmodifiable(() -> map.getRooms().clear());
        unmodifiable(() -> map.getRooms(1).clear());
        unmodifiable(() -> map.getGraph(1).getPositions().clear());
        unmodifiable(() -> map.getGraph(1).getNeighbors(1).clear());
        unmodifiable(() -> map.getGraph(1).getReachableRooms(1).clear());
        List<RoomGraph.Position> positions = new ArrayList<>(layouts.get(0).getPositions());
        List<RoomGraph.Edge> edges = new ArrayList<>(List.of(new RoomGraph.Edge(1, 2)));
        RoomGraph copied = new RoomGraph(positions, edges);
        positions.clear();
        edges.clear();
        check(copied.getPositions().size() == 6 && copied.areAdjacent(1, 2), "Input mutation leaked");
    }

    private static void testLoader(DungeonGenerator generator) throws Exception {
        Path file = Files.createTempFile("dungeon-layout-test-", ".properties");
        String rooms = "rooms=1:0:0;2:1:0;3:2:0;4:0:1;5:1:1;6:2:1\n";
        String edges = "edges=1:2;2:3;4:5;5:6;1:4;2:5;3:6\n";
        try {
            Files.writeString(file, "# TEST FIXTURE ONLY - 测试布局\n" + rooms + edges, StandardCharsets.UTF_8);
            RoomGraph loaded = RoomGraph.load(file);
            loaded.validateStage();
            check(loaded.areAdjacent(1, 4) && loaded.getPosition(6).x() == 2, "Layout load");
            check(generator.generate(List.of(loaded, fixture(10), fixture(20)), new Random(1))
                .getRooms().size() == 18, "Loaded layout not usable");
            for (String invalid : List.of(rooms, rooms + edges + "unexpected=true\n",
                    "rooms=1:0\n" + edges, "rooms=one:0:0\n" + edges,
                    "rooms=1:0:0;1:1:0\nedges=\n", rooms + "edges=1:99\n")) {
                Files.writeString(file, invalid, StandardCharsets.UTF_8);
                rejected(() -> {
                    try {
                        RoomGraph.load(file);
                    } catch (java.io.IOException e) {
                        throw new AssertionError(e);
                    }
                });
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void rejected(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected invalid input rejection");
    }

    private static void unmodifiable(Runnable action) {
        try {
            action.run();
        } catch (UnsupportedOperationException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Expected read-only data");
    }

    private static void check(boolean passed, String message) {
        checks++;
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
