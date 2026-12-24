package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** 仅管理地图流转；战斗清空和事件完成由可信业务模块通知，不推测敌人数。 */
public final class DungeonRuntime {
    private final DungeonMap map;
    private final Map<RoomRef, RoomState> states = new LinkedHashMap<>();
    private RoomRef current = new RoomRef(1, 1);
    private long roomVisitId;
    private boolean actCompleted;
    private boolean grantingReward;
    private Throwable rewardFailure;
    private boolean smithCommitting;
    private BooleanSupplier restFinishing;

    void bindRest(BooleanSupplier finishing) {
        if (restFinishing != null) throw new IllegalStateException("Rest service already connected");
        restFinishing = Objects.requireNonNull(finishing);
    }

    // 真实奖励已写入，即使后续面板刷新或事件完成失败，也不能再次发放。
    void recordRestReward(RoomRef room) {
        RoomState state = getState(room);
        if (state.eventType() != RoomEventType.REST || !state.eventOpened() || state.rewardGranted()) {
            throw new IllegalStateException("Invalid rest settlement");
        }
        states.put(room, new RoomState(state.visited(), state.completed(), true,
            true, state.eventCompleted(), RoomEventType.REST));
    }


    /** 正常时为 null，严重结算异常时保留原异常供 A 核对。 */
    public Throwable rewardFailure() {
        return rewardFailure;
    }

    void stopAfterRewardFailure(Throwable failure) {
        rewardFailure = failure;
    }

    private String merchantBattle;
    private BooleanSupplier entranceReady;
    private BooleanSupplier merchantReady;
    private BooleanSupplier shopsClosed;
    private BooleanSupplier merchantFinishing;
    private BooleanSupplier merchantStarting;

    /** 正式刻印流程每局绑定一次。独立地图不需要该依赖。 */
    public void bindEntranceReady(BooleanSupplier ready) {
        if (entranceReady != null) throw new IllegalStateException("Entrance check already connected");
        entranceReady = Objects.requireNonNull(ready);
    }

    /** 仅装配行商时启用业务校验，独立地图仍按房型和事件顺序运行。 */
    public void bindMerchant(BooleanSupplier closed, BooleanSupplier finishing, BooleanSupplier starting) {
        if (shopsClosed != null) throw new IllegalStateException("Merchant already connected");
        shopsClosed = Objects.requireNonNull(closed);
        merchantFinishing = Objects.requireNonNull(finishing);
        merchantStarting = Objects.requireNonNull(starting);
    }

    public DungeonRuntime(DungeonMap map) {
        this.map = Objects.requireNonNull(map, "map");
        for (Room room : map.getRooms()) {
            states.put(new RoomRef(room.stage(), room.roomIndex()),
                new RoomState(false, false, false, false, false, null));
        }
        visit(current);
    }

    DungeonSnapshot snapshot(int actNumber, Map<RoomRef, String> rewards) {
        return new DungeonSnapshot(actNumber, current, map, states, rewards,
            isDoorsLocked(), isPortalOpen(), isActCompleted());
    }

    public Room getCurrentRoom() {
        return map.getRoom(current.stage(), current.roomIndex());
    }

    public RoomRef getCurrentRoomRef() {
        return current;
    }

    /** 本大层首次进房为 1，实际换房或传送成功时递增，包括返回已探索房间。 */
    public long getRoomVisitId() {
        return roomVisitId;
    }

    public RoomState getState(RoomRef room) {
        Objects.requireNonNull(room, "room");
        return states.get(room);
    }

    public boolean isActCompleted() {
        return actCompleted;
    }

    public boolean isDoorsLocked() {
        return rewardFailure != null || merchantBattle != null || (isCombat(getCurrentRoom().type()) && !getState(current).completed());
    }

    public ActionResult enterRoom(RoomRef target) {
        Objects.requireNonNull(target, "target");
        if (rewardFailure != null || actCompleted || grantingReward) {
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
        if (room.roomIndex() == 1 && room.stage() <= 2 && entranceReady != null
            && !entranceReady.getAsBoolean()) {
            return failure("Entrance choices incomplete or failed");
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
        if (shopsClosed != null && getCurrentRoom().type() == RoomType.SHOP
            && (eventType == RoomEventType.EMPTY_SHOP) != shopsClosed.getAsBoolean()) {
            return failure("Merchant state does not match event");
        }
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
        if (getCurrentRoom().type() == RoomType.SHOP && merchantFinishing != null
            && !merchantFinishing.getAsBoolean()) return failure("Finish through merchant service");
        if (eventType == RoomEventType.REST && restFinishing != null
            && (!getState(room).rewardGranted() || !restFinishing.getAsBoolean())) {
            return failure("Finish through rest service");
        }
        if (eventType == RoomEventType.SMITH && smithCommitting) return failure("Upgrade in progress");
        return completeEvent(room, eventType);
    }

    /** 仅在整单提交期间禁止提前结束铁匠事件，预览仍可检测外部结束。 */
    public ActionResult duringSmithCommit(Supplier<ActionResult> commit) {
        if (smithCommitting || getCurrentRoom().type() != RoomType.SMITH) return failure("Smith unavailable");
        smithCommitting = true;
        try {
            return commit.get();
        } finally {
            smithCommitting = false;
        }
    }

    private ActionResult completeEvent(RoomRef room, RoomEventType eventType) {
        RoomState state = getState(room);
        if (state.completed() || !state.eventOpened() || state.eventType() != eventType) {
            return failure("Event not opened, mismatched, or already completed");
        }
        states.put(room, new RoomState(true, true, state.rewardGranted(), true, true, eventType));
        return success();
    }

    /** 仅 SHOP 的临时战斗。启动回调期间也禁止切房，启动失败恢复原门状态。 */
    public boolean startMerchantBattle(RoomRef room, String encounterId, BooleanSupplier start,
                                       BooleanSupplier ready) {
        if (encounterId == null || encounterId.isBlank() || !canUpdateCurrent(room)
            || getCurrentRoom().type() != RoomType.SHOP || getState(room).eventType() != RoomEventType.SHOP) {
            return false;
        }
        if (merchantStarting != null && !merchantStarting.getAsBoolean()) return false;
        merchantReady = Objects.requireNonNull(ready);
        merchantBattle = encounterId;
        boolean started = false;
        try {
            started = start.getAsBoolean();
            return started;
        } finally {
            if (!started) {
                merchantBattle = null;
                merchantReady = null;
            }
        }
    }

    /** 行商服务核实死亡及清场通知后调用。只结束事件，不走普通战斗奖励。 */
    public ActionResult finishMerchantBattle(RoomRef room, String encounterId) {
        if (merchantBattle == null || !merchantBattle.equals(encounterId) || !current.equals(room)
            || !merchantReady.getAsBoolean()) {
            return failure("Not the current merchant battle");
        }
        merchantBattle = null;
        merchantReady = null;
        if (getState(room).completed()) return success();
        return completeEvent(room, RoomEventType.SHOP);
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
        if (rewardFailure != null || grantingReward || merchantBattle != null || !room.equals(current)) {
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
        return rewardFailure == null && !actCompleted && !grantingReward && merchantBattle == null && current.equals(room);
    }

    private void visit(RoomRef room) {
        roomVisitId++;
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
