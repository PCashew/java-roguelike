package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class RouteATest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        List<RoomGraph> graphs = RoomGraph.loadPreset("route-a");
        check(graphs.size() == 3);
        checkLayout(graphs);
        for (RoomGraph graph : graphs) {
            check(graph.getPositions().size() == 6 && graph.isConnected());
            for (int id = 1; id <= 6; id++) check(graph.getNeighbors(id).size() >= 2);
            check(distance(graph) == 3);
        }
        Map<RoomType, Integer> expected = Map.of(RoomType.COMBAT, 8, RoomType.ELITE, 3,
            RoomType.SMITH, 2, RoomType.SHOP, 2, RoomType.REST, 2, RoomType.BOSS, 1);
        for (int seed = 0; seed < 1000; seed++) {
            DungeonMap map = new DungeonGenerator().generate(graphs, new Random(seed));
            Map<RoomType, Integer> counts = new EnumMap<>(RoomType.class);
            for (Room room : map.getRooms()) counts.merge(room.type(), 1, Integer::sum);
            check(counts.equals(expected) && map.getRooms().size() == 18);
            check(map.getRoom(3, 6).type() == RoomType.BOSS);
            for (int stage = 1; stage <= 3; stage++) {
                check(map.getRooms(stage).stream().filter(r -> r.type() == RoomType.ELITE).count() == 1);
            }
            for (RoomType type : List.of(RoomType.SMITH, RoomType.SHOP)) {
                check(count(map, 3, type) == 1);
                check(count(map, 1, type) + count(map, 2, type) == 1);
            }
            for (int stage = 1; stage <= 3; stage++) {
                check(count(map, stage, RoomType.REST) <= 1);
            }
            play(map, false);
            play(map, true);
        }
        System.out.println("PASS: route-a, " + checks + " checks (1000 seeds, 2000 runs).");
    }

    private static long count(DungeonMap map, int stage, RoomType type) {
        return map.getRooms(stage).stream().filter(room -> room.type() == type).count();
    }

    // Expected positions and undirected neighbors from the approved Route-A layout.
    private static void checkLayout(List<RoomGraph> graphs) {
        checkRoom(graphs, 1, 1, 0, 0, Set.of(2, 3));
        checkRoom(graphs, 1, 2, 1, 0, Set.of(1, 4));
        checkRoom(graphs, 1, 3, 0, 2, Set.of(1, 5));
        checkRoom(graphs, 1, 4, 1, 1, Set.of(2, 6));
        checkRoom(graphs, 1, 5, 2, 2, Set.of(3, 6));
        checkRoom(graphs, 1, 6, 2, 1, Set.of(4, 5));

        checkRoom(graphs, 2, 1, 0, 0, Set.of(2, 3));
        checkRoom(graphs, 2, 2, 1, 0, Set.of(1, 4, 5));
        checkRoom(graphs, 2, 3, 0, 1, Set.of(1, 5));
        checkRoom(graphs, 2, 4, 2, 0, Set.of(2, 6));
        checkRoom(graphs, 2, 5, 1, 1, Set.of(2, 3, 6));
        checkRoom(graphs, 2, 6, 2, 1, Set.of(4, 5));

        checkRoom(graphs, 3, 1, 0, 2, Set.of(2, 3));
        checkRoom(graphs, 3, 2, 1, 2, Set.of(1, 5));
        checkRoom(graphs, 3, 3, 0, 1, Set.of(1, 4, 5));
        checkRoom(graphs, 3, 4, 0, 0, Set.of(3, 6));
        checkRoom(graphs, 3, 5, 1, 1, Set.of(2, 3, 6));
        checkRoom(graphs, 3, 6, 1, 0, Set.of(4, 5));
    }

    private static void checkRoom(List<RoomGraph> graphs, int stage, int id, int x, int y,
                                  Set<Integer> neighbors) {
        RoomGraph graph = graphs.get(stage - 1);
        RoomGraph.Position expected = new RoomGraph.Position(id, x, y);
        String where = "Route A stage " + stage + " room " + id;
        if (!expected.equals(graph.getPosition(id))) {
            throw new AssertionError(where + " expected " + expected + ", got " + graph.getPosition(id));
        }
        if (!neighbors.equals(graph.getNeighbors(id))) {
            throw new AssertionError(where + " expected neighbors " + neighbors + ", got " + graph.getNeighbors(id));
        }
        checks += 2;
    }

    private static int distance(RoomGraph graph) {
        int[] steps = {0, 0, -1, -1, -1, -1, -1};
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(1);
        while (!queue.isEmpty()) {
            int id = queue.remove();
            for (int next : graph.getNeighbors(id)) {
                if (steps[next] == -1) {
                    steps[next] = steps[id] + 1;
                    queue.add(next);
                }
            }
        }
        return steps[6];
    }

    private static void play(DungeonMap map, boolean explore) {
        DungeonRuntime run = new DungeonRuntime(map);
        for (int stage = 1; stage <= 3; stage++) {
            check(run.getCurrentRoomRef().equals(new RoomRef(stage, 1)) && run.isDoorsLocked());
            finish(run);
            int[] path = explore ? new int[]{2, 1, 3, 5, 3, 1, 2, 4} : new int[]{2, 4};
            if (stage == 3) path = explore ? new int[]{2, 5, 3, 4} : new int[]{2, 5};
            for (int id : path) {
                check(run.enterRoom(new RoomRef(stage, id)).success());
                finish(run);
            }
            RoomRef end = new RoomRef(stage, 6);
            check(!run.getState(end).visited());
            int visited = 0;
            for (int i = 1; i <= 5; i++) {
                if (run.getState(new RoomRef(stage, i)).completed()) visited++;
            }
            check(visited == (explore ? 5 : 3));
            check(run.enterRoom(end).success() && !run.isPortalOpen());
            finish(run);
            if (stage < 3) check(run.isPortalOpen() && run.useFinalPortal(end).success());
        }
        check(run.isActCompleted() && !run.isPortalOpen());
    }

    private static void finish(DungeonRuntime run) {
        RoomRef room = run.getCurrentRoomRef();
        if (run.getState(room).completed()) return;
        RoomEventType event = switch (run.getCurrentRoom().type()) {
            case SHOP -> RoomEventType.SHOP;
            case SMITH -> RoomEventType.SMITH;
            case REST -> RoomEventType.REST;
            default -> null;
        };
        if (event == null) {
            check(run.isDoorsLocked() && run.onRoomCleared(room).success());
        } else {
            check(run.onRoomEventOpened(room, event).success() && !run.getState(room).completed());
            check(run.onRoomEventCompleted(room, event).success());
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Route A check " + (checks + 1));
        checks++;
    }
}
