package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 只用前一阶段的测试布局和业务通知，不模拟或实现战斗系统。 */
public final class DungeonRuntimeTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length == 0 ? "." : args[0]);
        List<RoomGraph> layouts = new ArrayList<>();
        for (int stage = 1; stage <= 3; stage++) {
            layouts.add(RoomGraph.load(root.resolve("src/test/resources/dungeon/preview/stage-" + stage + ".properties")));
        }
        DungeonMap map = new DungeonGenerator().generate(layouts, new Random(750));
        testVisitsAndRewards(map);
        testEvents(map);
        for (int seed = 0; seed < 50; seed++) {
            testStageFlow(new DungeonGenerator().generate(layouts, new Random(seed)));
        }
        testRoomRefs();
        System.out.println("PASS: dungeon runtime, " + checks + " checks (50 complete act flows included).");
    }

    private static void testVisitsAndRewards(DungeonMap map) {
        DungeonRuntime runtime = new DungeonRuntime(map);
        RoomRef first = new RoomRef(1, 1);
        RoomRef shop = new RoomRef(1, 2);
        RoomState initial = runtime.getState(first);
        check(runtime.getCurrentRoom().equals(map.getEntrance(1)), "Initial current room");
        check(initial.visited() && !initial.completed() && !initial.rewardGranted(), "Initial state");
        for (int stage = 1; stage <= 3; stage++) {
            for (int index = 1; index <= 6; index++) {
                if (stage != 1 || index != 1) {
                    check(!runtime.getState(new RoomRef(stage, index)).visited(), "Unvisited state");
                }
            }
        }
        check(runtime.isDoorsLocked(), "Initial combat must lock before enemies spawn");
        long firstVisit = runtime.getRoomVisitId();
        check(firstVisit == 1, "Initial visit");
        accepted(runtime.enterRoom(first));
        check(runtime.getRoomVisitId() == firstVisit, "Repeated entry changed visit");
        check(runtime.getState(first).equals(initial) && runtime.isDoorsLocked(), "Repeated entry reset state");
        rejected(runtime.enterRoom(shop));
        check(!runtime.getState(shop).visited(), "Failed move visited target");
        rejected(runtime.onRoomCleared(shop));
        rejected(runtime.onRoomEventOpened(first, RoomEventType.SHOP));
        rejected(runtime.useFinalPortal(first));
        check(runtime.getRoomVisitId() == firstVisit, "Rejected move or portal changed visit");
        int[] grants = {0};
        rejected(runtime.claimRoomReward(first, () -> { grants[0]++; return true; }));
        check(grants[0] == 0, "Unfinished room granted reward");

        accepted(runtime.onRoomCleared(first));
        check(runtime.getState(first).completed() && !runtime.isDoorsLocked(), "Clear must unlock");
        check(!initial.completed(), "Previously returned snapshot mutated");
        RoomState cleared = runtime.getState(first);
        rejected(runtime.onRoomCleared(first));
        check(runtime.getState(first).equals(cleared), "Repeated clear changed state");
        rejected(runtime.enterRoom(new RoomRef(1, 6)));
        rejected(runtime.enterRoom(new RoomRef(2, 1)));
        rejected(runtime.claimRoomReward(shop, () -> true));
        rejected(runtime.claimRoomReward(first, () -> false));
        check(!runtime.getState(first).rewardGranted(), "Failed reward consumed claim");
        try {
            runtime.claimRoomReward(first, () -> { throw new IllegalStateException("grant failed"); });
            throw new AssertionError("Reward exception was swallowed");
        } catch (IllegalStateException expected) {
            check(!runtime.getState(first).rewardGranted(), "Exception consumed claim");
        }
        accepted(runtime.claimRoomReward(first, () -> {
            grants[0]++;
            rejected(runtime.claimRoomReward(first, () -> { grants[0]++; return true; }));
            rejected(runtime.enterRoom(shop));
            rejected(runtime.onRoomCleared(first));
            return true;
        }));
        rejected(runtime.claimRoomReward(first, () -> { grants[0]++; return true; }));
        check(grants[0] == 1 && runtime.getState(first).rewardGranted(), "Reward must apply once");

        accepted(runtime.enterRoom(shop));
        check(runtime.getRoomVisitId() == firstVisit + 1, "Room change did not advance visit once");
        check(runtime.getCurrentRoom().type() == RoomType.SHOP, "Seed fixture must have a shop");
        check(!runtime.isDoorsLocked(), "Event is not a combat lock");
        rejected(runtime.enterRoom(first));
        rejected(runtime.onRoomCleared(shop));
        rejected(runtime.onRoomEventCompleted(shop, RoomEventType.SHOP));
        rejected(runtime.onRoomEventOpened(shop, RoomEventType.SMITH));
        accepted(runtime.onRoomEventOpened(shop, RoomEventType.SHOP));
        RoomState opened = runtime.getState(shop);
        check(opened.eventOpened() && !opened.eventCompleted() && !opened.completed(), "Opening completed event");
        accepted(runtime.onRoomEventOpened(shop, RoomEventType.SHOP));
        check(runtime.getState(shop).equals(opened), "Reopen changed event state");
        rejected(runtime.enterRoom(first));
        rejected(runtime.onRoomEventOpened(shop, RoomEventType.EMPTY_SHOP));
        rejected(runtime.onRoomEventCompleted(shop, RoomEventType.EMPTY_SHOP));
        accepted(runtime.onRoomEventCompleted(shop, RoomEventType.SHOP));
        check(runtime.getState(shop).eventCompleted() && runtime.getState(shop).completed(), "Event completion");
        RoomState finishedEvent = runtime.getState(shop);
        rejected(runtime.onRoomEventCompleted(shop, RoomEventType.SHOP));
        accepted(runtime.onRoomEventOpened(shop, RoomEventType.SHOP));
        check(runtime.getState(shop).equals(finishedEvent), "Completed event was reset");
        accepted(runtime.enterRoom(first));
        check(runtime.getRoomVisitId() == firstVisit + 2, "Return did not advance visit");
        check(runtime.getState(first).rewardGranted() && !runtime.isDoorsLocked(), "Return lost reward or re-locked combat");
        rejected(runtime.onRoomCleared(first));
        rejected(runtime.claimRoomReward(first, () -> { grants[0]++; return true; }));
        check(grants[0] == 1, "Returning regenerated a claimed reward");
        accepted(runtime.enterRoom(shop));
        check(runtime.getState(shop).equals(finishedEvent), "Return lost event state");
    }

    private static void testEvents(DungeonMap map) {
        for (RoomEventType type : List.of(RoomEventType.SMITH, RoomEventType.REST, RoomEventType.EMPTY_SHOP)) {
            DungeonRuntime runtime = new DungeonRuntime(map);
            int index = type == RoomEventType.SMITH ? 3 : type == RoomEventType.REST ? 4 : 2;
            moveTo(runtime, map, index);
            RoomRef room = runtime.getCurrentRoomRef();
            accepted(runtime.onRoomEventOpened(room, type));
            check(!runtime.getState(room).completed(), "Opening must not complete an event");
            accepted(runtime.onRoomEventCompleted(room, type));
            check(runtime.getState(room).eventType() == type && runtime.getState(room).eventCompleted(), "Wrong event type recorded");
            rejected(runtime.onRoomEventCompleted(room, type));
        }
    }

    private static void testStageFlow(DungeonMap map) {
        DungeonRuntime runtime = new DungeonRuntime(map);
        List<Room> staticRooms = List.copyOf(map.getRooms());
        for (int stage = 1; stage <= 3; stage++) {
            check(runtime.getCurrentRoomRef().equals(new RoomRef(stage, 1)), "New stage must start at #1");
            check(runtime.isDoorsLocked(), "Stage entry combat must lock");
            moveTo(runtime, map, 6);
            RoomRef finalRoom = runtime.getCurrentRoomRef();
            check(finalRoom.equals(new RoomRef(stage, 6)), "Wrong final room");
            check(!runtime.isPortalOpen(), "Unfinished final room opened portal");
            rejected(runtime.useFinalPortal(finalRoom));
            finishCurrent(runtime);
            if (stage < 3) {
                check(runtime.isPortalOpen() && !runtime.isActCompleted(), "Final completion must open stage portal");
                rejected(runtime.enterRoom(new RoomRef(stage + 1, 1)));
                rejected(runtime.useFinalPortal(new RoomRef(stage + 1, 6)));
                RoomState before = runtime.getState(finalRoom);
                long visit = runtime.getRoomVisitId();
                accepted(runtime.useFinalPortal(finalRoom));
                check(runtime.getRoomVisitId() == visit + 1, "Portal did not advance visit once");
                check(runtime.getState(finalRoom).equals(before), "Stage transition reset previous state");
                rejected(runtime.useFinalPortal(finalRoom));
                rejected(runtime.onRoomCleared(finalRoom));
                rejected(runtime.enterRoom(finalRoom));
                check(runtime.getRoomVisitId() == visit + 1, "Rejected transition changed visit");
            } else {
                check(runtime.getCurrentRoom().type() == RoomType.BOSS, "Final room must be BOSS");
                check(runtime.isActCompleted(), "Boss clear must end act");
                check(runtime.getState(finalRoom).completed() && !runtime.isDoorsLocked(), "Boss completion state");
                check(!runtime.isPortalOpen(), "No stage 4 portal");
                rejected(runtime.useFinalPortal(finalRoom));
                rejected(runtime.enterRoom(new RoomRef(3, 4)));
                rejected(runtime.onRoomCleared(finalRoom));
                check(runtime.getCurrentRoomRef().equals(finalRoom), "Ended act changed current room");
            }
        }
        check(map.getRooms().equals(staticRooms), "Runtime modified static map");
        check(!runtime.getState(new RoomRef(1, 4)).visited(), "Do not silently require visiting every room before portal");
        DungeonRuntime newRun = new DungeonRuntime(map);
        check(!newRun.isActCompleted() && !newRun.getState(new RoomRef(3, 6)).visited(), "New run reused old state");
    }

    private static void moveTo(DungeonRuntime runtime, DungeonMap map, int target) {
        int stage = runtime.getCurrentRoomRef().stage();
        int start = runtime.getCurrentRoomRef().roomIndex();
        Map<Integer, Integer> parent = new HashMap<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        parent.put(start, start);
        queue.add(start);
        while (!queue.isEmpty() && !parent.containsKey(target)) {
            int id = queue.remove();
            for (int next : map.getGraph(stage).getNeighbors(id).stream().sorted().toList()) {
                if (parent.putIfAbsent(next, id) == null) {
                    queue.add(next);
                }
            }
        }
        check(parent.containsKey(target), "Test target unreachable");
        List<Integer> route = new ArrayList<>();
        for (int id = target; id != start; id = parent.get(id)) {
            route.add(id);
        }
        Collections.reverse(route);
        for (int id : route) {
            finishCurrent(runtime);
            accepted(runtime.enterRoom(new RoomRef(stage, id)));
        }
    }

    private static void finishCurrent(DungeonRuntime runtime) {
        RoomRef room = runtime.getCurrentRoomRef();
        if (runtime.getState(room).completed()) {
            return;
        }
        RoomEventType event = switch (runtime.getCurrentRoom().type()) {
            case SHOP -> RoomEventType.SHOP;
            case SMITH -> RoomEventType.SMITH;
            case REST -> RoomEventType.REST;
            default -> null;
        };
        if (event == null) {
            accepted(runtime.onRoomCleared(room));
        } else {
            accepted(runtime.onRoomEventOpened(room, event));
            check(!runtime.isPortalOpen(), "Opening final event enabled portal");
            accepted(runtime.onRoomEventCompleted(room, event));
        }
    }

    private static void testRoomRefs() {
        for (int[] values : List.of(new int[]{0, 1}, new int[]{4, 1}, new int[]{1, 0}, new int[]{1, 7})) {
            try {
                new RoomRef(values[0], values[1]);
                throw new AssertionError("Invalid RoomRef accepted");
            } catch (IllegalArgumentException expected) {
                checks++;
            }
        }
    }

    private static void accepted(ActionResult result) {
        check(result.success() && result.reason().isEmpty(), "Expected success: " + result.reason());
    }

    private static void rejected(ActionResult result) {
        check(!result.success() && !result.reason().isBlank(), "Expected rejection with a reason");
    }

    private static void check(boolean passed, String message) {
        checks++;
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
