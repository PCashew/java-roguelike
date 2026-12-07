package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** 仅管理地图流转；战斗清空和事件完成由可信业务模块通知，不推测敌人数。 */
public final class DungeonRuntime {
    private final DungeonMap map;
    private final Map<RoomRef, RoomState> states = new LinkedHashMap<>();
    private RoomRef current = new RoomRef(1, 1);
    private boolean actCompleted;
    private boolean grantingReward;

    public DungeonRuntime(DungeonMap map) {
        this.map = Objects.requireNonNull(map, "map");
        for (Room room : map.getRooms()) {
            states.put(new RoomRef(room.stage(), room.roomIndex()),
                new RoomState(false, false, false, false, false, null));
        }
        visit(current);
    }

    public Room getCurrentRoom() {
        return map.getRoom(current.stage(), current.roomIndex());
    }

    public RoomRef getCurrentRoomRef() {
        return current;
    }

    public RoomState getState(RoomRef room) {
        Objects.requireNonNull(room, "room");
        return states.get(room);
    }

    public boolean isActCompleted() {
        return actCompleted;
    }

    public boolean isDoorsLocked() {
        return isCombat(getCurrentRoom().type()) && !getState(current).completed();
    }

    public ActionResult enterRoom(RoomRef target) {
        Objects.requireNonNull(target, "target");
        if (actCompleted || grantingReward) {
            return failure("Act ended or reward operation in progress");
        }
        if (current.equals(target)) {
            return success(); // 重复请求当前房间是无副作用的查询式确认，不重新进房。
        }
        if (target.stage() != current.stage()) {
            return failure("Use the final-room portal to change stages");
        }
        if (isDoorsLocked()) {
            return failure("Doors are locked during combat");
        }
        if (!getState(current).completed()) {
            return failure("Current room is not completed");
        }
        if (!map.getGraph(current.stage()).areAdjacent(current.roomIndex(), target.roomIndex())) {
            return failure("Rooms are not adjacent");
        }
        current = target;
        visit(current);
        return success();
    }

    public ActionResult onRoomCleared(RoomRef room) {
        Objects.requireNonNull(room, "room");
        if (!canUpdateCurrent(room) || !isCombat(getCurrentRoom().type())) {
            return failure("Not the active combat room");
        }
        RoomState state = getState(room);
        if (state.completed()) {
            return failure("Room already completed");
        }
        states.put(room, new RoomState(true, true, state.rewardGranted(), false, false, null));
        if (room.stage() == 3 && room.roomIndex() == 6) {
            actCompleted = true;
        }
        return success();
    }

    public ActionResult onRoomEventOpened(RoomRef room, RoomEventType eventType) {
        Objects.requireNonNull(room, "room");
        Objects.requireNonNull(eventType, "eventType");
        if (!canUpdateCurrent(room) || !matchesEvent(getCurrentRoom().type(), eventType)) {
            return failure("Event does not match the active room");
        }
        RoomState state = getState(room);
        if (state.completed()) {
            return success(); // 已完成房间保持完成，不因再次打开界面回到未完成状态。
        }
        if (state.eventOpened() && state.eventType() != eventType) {
            return failure("Another event type is already open");
        }
        states.put(room, new RoomState(true, false, state.rewardGranted(), true, false, eventType));
        return success();
    }

    public ActionResult onRoomEventCompleted(RoomRef room, RoomEventType eventType) {
        Objects.requireNonNull(room, "room");
        Objects.requireNonNull(eventType, "eventType");
        if (!canUpdateCurrent(room) || !matchesEvent(getCurrentRoom().type(), eventType)) {
            return failure("Event does not match the active room");
        }
        RoomState state = getState(room);
        if (state.completed() || !state.eventOpened() || state.eventType() != eventType) {
            return failure("Event not opened, mismatched, or already completed");
        }
        states.put(room, new RoomState(true, true, state.rewardGranted(), true, true, eventType));
        return success();
    }

    public boolean isPortalOpen() {
        return !actCompleted && getCurrentRoom().isFinal()
            && getState(current).completed() && !isDoorsLocked();
    }

    public ActionResult useFinalPortal(RoomRef room) {
        Objects.requireNonNull(room, "room");
        if (!canUpdateCurrent(room) || !isPortalOpen()) {
            return failure("No usable portal in the current room");
        }
        current = new RoomRef(current.stage() + 1, 1);
        visit(current);
        return success();
    }

    /**
     * 运行状态层的领奖入口，不生成奖励内容。调用方负责奖励资格和原子发放：
     * false 或异常不得代表已经部分发放。只有 true 才记录 rewardGranted。
     */
    public ActionResult claimRoomReward(RoomRef room, BooleanSupplier grantAction) {
        Objects.requireNonNull(room, "room");
        Objects.requireNonNull(grantAction, "grantAction");
        if (grantingReward || !room.equals(current)) {
            return failure("Not the current room or reward operation already in progress");
        }
        RoomState state = getState(room);
        if (!state.visited() || !state.completed() || state.rewardGranted()) {
            return failure("Room unfinished or reward already granted");
        }
        grantingReward = true;
        try {
            if (!grantAction.getAsBoolean()) {
                return failure("Reward grant rejected");
            }
            states.put(room, new RoomState(true, true, true,
                state.eventOpened(), state.eventCompleted(), state.eventType()));
            return success();
        } finally {
            grantingReward = false;
        }
    }

    private boolean canUpdateCurrent(RoomRef room) {
        return !actCompleted && !grantingReward && current.equals(room);
    }

    private void visit(RoomRef room) {
        RoomState state = getState(room);
        if (!state.visited()) {
            states.put(room, new RoomState(true, state.completed(), state.rewardGranted(),
                state.eventOpened(), state.eventCompleted(), state.eventType()));
        }
    }

    private boolean isCombat(RoomType type) {
        return type == RoomType.COMBAT || type == RoomType.ELITE || type == RoomType.BOSS;
    }

    private boolean matchesEvent(RoomType type, RoomEventType event) {
        return switch (event) {
            case SHOP, EMPTY_SHOP -> type == RoomType.SHOP;
            case SMITH -> type == RoomType.SMITH;
            case REST -> type == RoomType.REST;
        };
    }

    private ActionResult success() {
        return new ActionResult(true, "");
    }

    private ActionResult failure(String reason) {
        return new ActionResult(false, reason);
    }
}
