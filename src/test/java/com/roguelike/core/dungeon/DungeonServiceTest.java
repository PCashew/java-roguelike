package com.roguelike.core.dungeon;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.strategy.EffectOwner;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.PreparedStrategyBatch;
import com.roguelike.core.strategy.StrategyCategory;
import com.roguelike.core.strategy.StrategyPreparation;
import java.util.Set;
import com.roguelike.core.strategy.StrategyCatalog;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class DungeonServiceTest {
    // 前两层只有一间商店，传送门与首层异常结算分别使用两个真实布局。
    private static final long SERVICE_SEED = 37; // 第二层 6 商店
    private static final long SETTLEMENT_SEED = 750; // 首层 2 商店、4 休息、6 精英
    private static int checks;

    public static void main(String[] args) {
        DungeonService service = new DungeonService("route-a", SERVICE_SEED);
        IDungeonService api = service;
        rejects(IllegalStateException.class, api::getSnapshot);
        api.initAct(1);
        DungeonSnapshot start = api.getSnapshot();
        RoomRef entry = start.currentRoom();
        check(start.currentStage() == 1 && start.states().size() == 18 && start.doorsLocked());
        check(start.map().getRoom(1, 2).x() == 1 && start.map().getGraph(2).areAdjacent(2, 5));
        rejects(UnsupportedOperationException.class, start.states()::clear);
        rejects(UnsupportedOperationException.class, start.map().getRooms()::clear);
        rejects(UnsupportedOperationException.class, start.map().getGraph(1).getPositions()::clear);
        rejects(UnsupportedOperationException.class, start.map().getGraph(2).getNeighbors(2)::clear);
        rejects(IllegalStateException.class, () -> api.initAct(2));

        List<Integer> grants = new ArrayList<>();
        StrategyOfferGenerator strategies = new StrategyOfferGenerator(
            new StrategyCatalog(List.of(), List.of(), List.of()), service.runtime(),
            () -> WeaponKind.SWORD, id -> false, new Random(1));
        service.bindRewards(grants::add, strategies);
        check(!api.enterRoom(new RoomRef(1, 2)).success());
        check(api.onRoomCleared(entry).success() && !api.onRoomCleared(entry).success());
        check(grants.equals(List.of(25)) && api.getSnapshot().currentState().rewardGranted());
        check(start.doorsLocked() && !start.currentState().completed() && !start.currentState().rewardGranted());

        for (int stage = 1; stage <= 3; stage++) {
            check(api.getSnapshot().currentStage() == stage);
            if (stage > 1) clear(api, grants);
            for (int id : new int[]{2, stage == 3 ? 5 : 4, 6}) {
                RoomRef ref = new RoomRef(stage, id);
                check(api.enterRoom(ref).success());
                RoomType type = api.getSnapshot().map().getRoom(stage, id).type();
                RoomEventType event = switch (type) {
                    case SHOP -> RoomEventType.SHOP;
                    case SMITH -> RoomEventType.SMITH;
                    case REST -> RoomEventType.REST;
                    default -> null;
                };
                if (event == null) {
                    clear(api, grants);
                    if (type == RoomType.ELITE) {
                        DungeonSnapshot earned = api.getSnapshot();
                        check(strategies.registerCurrentEliteReward().equals(earned.pendingEliteRewards().get(ref)));
                        rejects(UnsupportedOperationException.class, earned.pendingEliteRewards()::clear);
                    }
                } else {
                    check(api.onRoomEventOpened(ref, event).success());
                    DungeonSnapshot opened = api.getSnapshot();
                    check(api.onRoomEventCompleted(ref, event).success());
                    check(opened.currentState().eventOpened() && !opened.currentState().eventCompleted());
                    check(!api.onRoomEventCompleted(ref, event).success());
                }
            }
            if (stage == 2) {
                DungeonRuntime run = service.runtime();
                RoomRef here = run.getCurrentRoomRef();
                DungeonSnapshot before = api.getSnapshot();
                check(run.startMerchantBattle(here, "test", () -> true, () -> true));
                DungeonSnapshot battle = api.getSnapshot();
                check(api.isDoorsLocked() && !api.isPortalOpen() && !api.useFinalPortal(here).success());
                check(run.finishMerchantBattle(here, "test").success());
                check(before.portalOpen() && battle.doorsLocked() && !battle.portalOpen() && api.isPortalOpen());
            }
            if (stage < 3) check(api.useFinalPortal(new RoomRef(stage, 6)).success());
        }
        check(api.getSnapshot().actCompleted() && !api.isPortalOpen());
        check(start.pendingEliteRewards().isEmpty() && !start.actCompleted());
        DungeonService fresh = new DungeonService("route-a", SERVICE_SEED);
        fresh.initAct(1);
        rejects(IllegalArgumentException.class, () -> fresh.bindRewards(grants::add, strategies));
        check(fresh.runtime() != service.runtime() && fresh.getSnapshot().states().equals(start.states()));
        check(fresh.getSnapshot().map().getRooms().equals(start.map().getRooms()));
        check(fresh.onRoomCleared(entry).success() && !fresh.getSnapshot().currentState().rewardGranted());
        check(fresh.enterRoom(new RoomRef(1, 2)).success() && api.getSnapshot().actCompleted());
        for (Scenario scenario : Scenario.values()) testSettlement(scenario);
        System.out.println("PASS: dungeon service, " + checks + " checks.");
    }

    private enum Scenario { LOST_RESPONSE, REGISTRATION_FAILURE, NESTED_CLEAR }

    private static void testSettlement(Scenario scenario) {
        DungeonService service = new DungeonService("route-a", SETTLEMENT_SEED);
        service.initAct(1);
        DungeonRuntime run = service.runtime();
        RoomRef elite = new RoomRef(1, 6);
        RoomRef rest = new RoomRef(1, 4);
        List<Integer> grants = new ArrayList<>();
        List<StrategyCard> cards = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            cards.add(new StrategyCard("c" + i, "test", StrategyCategory.CHALLENGE, 1, "test",
                null, null, null, EffectOwner.B, EffectScope.PLAYER));
        }
        List<String> attempts = new ArrayList<>();
        PreparedStrategyBatch probe = new PreparedStrategyBatch() {
            private void nested(String phase) {
                attempts.add(phase);
                check(!service.onRoomCleared(elite).success());
                check(!run.getState(elite).completed() && grants.size() == 1 && !run.isPortalOpen());
            }

            public ActionResult apply() {
                if (scenario == Scenario.NESTED_CLEAR) nested("apply");
                return new ActionResult(false, "reject");
            }

            public void rollback() {
                if (scenario == Scenario.REGISTRATION_FAILURE) throw new IllegalStateException("broken rollback");
                nested("rollback");
            }
        };
        var generator = new StrategyOfferGenerator(new StrategyCatalog(cards, List.of(), List.of()), run,
            () -> WeaponKind.SWORD, id -> false, new Random(3), (kind, slot) -> null,
            list -> new StrategyPreparation(true, "", probe),
            list -> new StrategyPreparation(true, "", new PreparedStrategyBatch() {
                public ActionResult apply() { return new ActionResult(true, ""); }
                public void rollback() {}
            }), () -> {});
        var lost = new IllegalStateException("lost response");
        service.bindRewards(amount -> {
            grants.add(amount);
            if (grants.size() != 2) return;
            if (scenario == Scenario.LOST_RESPONSE) throw lost;
            if (scenario == Scenario.REGISTRATION_FAILURE) {
                // 模拟金币已写入，回调中策略回滚损坏，登记通道突然不可用。
                var challenge = generator.openStartingChallengeOffer();
                rejects(IllegalStateException.class,
                    () -> generator.selectStartingChallenges(challenge.offerId(), Set.of("c0")));
            }
        }, generator);
        check(service.onRoomCleared(run.getCurrentRoomRef()).success());
        for (RoomRef ref : List.of(new RoomRef(1, 2), rest)) {
            RoomEventType event = ref.equals(rest) ? RoomEventType.REST : RoomEventType.SHOP;
            check(service.enterRoom(ref).success());
            check(service.onRoomEventOpened(ref, event).success());
            check(service.onRoomEventCompleted(ref, event).success());
        }
        check(service.enterRoom(elite).success());
        if (scenario == Scenario.REGISTRATION_FAILURE) {
            rejects(IllegalStateException.class, () -> service.onRoomCleared(elite));
            check(run.rewardFailure() instanceof IllegalStateException && run.isDoorsLocked());
            check(service.getSnapshot().currentState().rewardGranted());
            check(service.getSnapshot().pendingEliteRewards().isEmpty());
            check(!run.useFinalPortal(elite).success() && !service.enterRoom(rest).success());
        } else if (scenario == Scenario.LOST_RESPONSE) {
            rejects(IllegalStateException.class, () -> service.onRoomCleared(elite));
            DungeonSnapshot snap = service.getSnapshot();
            check(run.rewardFailure() == lost && snap.doorsLocked() && !snap.portalOpen());
            check(snap.currentState().completed() && !snap.currentState().rewardGranted());
            check(!service.enterRoom(rest).success() && !run.enterRoom(rest).success());
            check(!service.useFinalPortal(elite).success() && !run.useFinalPortal(elite).success());
            check(!service.onRoomCleared(elite).success() && !run.onRoomCleared(elite).success());
            check(!run.claimRoomReward(elite, () -> grants.add(25)).success());
            check(generator.registerCurrentEliteReward() == null && snap.pendingEliteRewards().isEmpty());
        } else {
            var offer = generator.openStartingChallengeOffer();
            check(!generator.selectStartingChallenges(offer.offerId(), Set.of("c0")).success());
            check(attempts.equals(List.of("apply", "rollback")) && run.rewardFailure() == null);
            check(service.onRoomCleared(elite).success() && service.useFinalPortal(elite).success());
            check(service.getSnapshot().pendingEliteRewards().containsKey(elite));
        }
        check(grants.equals(List.of(25, 25)));
    }

    private static void clear(IDungeonService api, List<Integer> grants) {
        DungeonSnapshot snap = api.getSnapshot();
        RoomRef ref = snap.currentRoom();
        int n = grants.size();
        check(api.onRoomCleared(ref).success() && !api.onRoomCleared(ref).success());
        if (snap.map().getRoom(ref.stage(), ref.roomIndex()).type() == RoomType.BOSS) {
            check(grants.size() == n);
        } else {
            check(grants.size() == n + 1 && grants.get(n) == 25 + (ref.stage() - 1) * 4);
        }
    }

    private static void rejects(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected rejection");
        } catch (RuntimeException error) {
            check(type.isInstance(error));
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Service check " + (checks + 1));
        checks++;
    }
}
