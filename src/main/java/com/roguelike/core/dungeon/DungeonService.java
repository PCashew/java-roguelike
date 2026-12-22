package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.function.IntConsumer;

/** 每局创建一个实例。装配后，业务模块共享同一个运行器，不能中途替换地图。 */
public final class DungeonService implements IDungeonService {
    private final String preset;
    private final Random random;
    private int actNumber;
    private DungeonRuntime runtime;
    private IntConsumer addGold;
    private StrategyOfferGenerator strategies;

    public DungeonService() {
        this("route-a", new Random());
    }

    public DungeonService(String preset, long seed) {
        this(preset, new Random(seed));
    }

    private DungeonService(String preset, Random random) {
        this.preset = preset;
        this.random = random;
    }

    @Override
    public void initAct(int number) {
        if (runtime != null) throw new IllegalStateException("Create a new service for a new run");
        try {
            DungeonMap map = new DungeonGenerator().generate(RoomGraph.loadPreset(preset), random);
            runtime = new DungeonRuntime(map);
            actNumber = number;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 仅装配阶段传给策略、行商战和商店。界面使用 getSnapshot。 */
    public DungeonRuntime runtime() {
        if (runtime == null) throw new IllegalStateException("Call initAct first");
        return runtime;
    }

    /** 接入 A 的 addGold 和本局策略服务。未绑定时仅驱动地图，不伪造领奖。 */
    public void bindRewards(IntConsumer grantGold, StrategyOfferGenerator generator) {
        if (strategies != null) throw new IllegalStateException("Rewards already connected");
        generator.requireSameRun(runtime());
        addGold = Objects.requireNonNull(grantGold);
        strategies = generator;
    }

    @Override
    public DungeonSnapshot getSnapshot() {
        return runtime().snapshot(actNumber, strategies == null ? Map.of() : strategies.pendingEliteRewards(runtime));
    }

    @Override
    public ActionResult onRoomCleared(RoomRef room) {
        RoomType type = runtime().getCurrentRoom().type();
        if (strategies != null && type == RoomType.ELITE && !strategies.canRegisterEliteReward()) {
            return new ActionResult(false, "Elite registration unavailable");
        }
        ActionResult result = runtime.onRoomCleared(room);
        if (!result.success() || strategies == null) return result;
        if (type != RoomType.COMBAT && type != RoomType.ELITE) return result;
        try {
            ActionResult grant = runtime.claimRoomReward(room, () -> {
                addGold.accept(25 + (room.stage() - 1) * 4);
                return true;
            });
            if (grant.success() && type == RoomType.ELITE && strategies.registerCurrentEliteReward() == null) {
                throw new IllegalStateException("Gold granted but elite registration rejected; stop this run");
            }
            return grant;
        } catch (RuntimeException | Error failure) {
            runtime.stopAfterRewardFailure(failure);
            throw failure;
        }
    }

    @Override public ActionResult enterRoom(RoomRef target) { return runtime().enterRoom(target); }
    @Override public boolean isDoorsLocked() { return runtime().isDoorsLocked(); }
    @Override public boolean isPortalOpen() { return runtime().isPortalOpen(); }
    @Override public ActionResult useFinalPortal(RoomRef room) { return runtime().useFinalPortal(room); }

    @Override
    public ActionResult onRoomEventOpened(RoomRef room, RoomEventType type) {
        return runtime().onRoomEventOpened(room, type);
    }

    @Override
    public ActionResult onRoomEventCompleted(RoomRef room, RoomEventType type) {
        return runtime().onRoomEventCompleted(room, type);
    }
}
