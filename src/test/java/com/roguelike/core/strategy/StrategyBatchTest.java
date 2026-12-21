package com.roguelike.core.strategy;

import static com.roguelike.core.common.SynergyType.POISON_FIRE;
import static com.roguelike.core.weapon.WeaponKind.BOW;
import static com.roguelike.core.weapon.WeaponKind.SWORD;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 使用有状态的测试批次，验证顺序、恢复旧值和原候选重试。 */
final class StrategyBatchTest {
    private static final List<String> SUCCESS = List.of("prepareB", "prepareC", "applyB", "applyC", "refresh");
    private static int checks;
    private final List<String> events = new ArrayList<>();
    private final TestStrategyModule b = new TestStrategyModule(EffectOwner.B, events);
    private final TestStrategyModule c = new TestStrategyModule(EffectOwner.C, events);
    private final Set<WeaponKind> reads = EnumSet.noneOf(WeaponKind.class);
    private WeaponKind current = SWORD;
    private boolean failRead;
    private final DungeonRuntime dungeon;
    private final StrategyOfferGenerator generator;
    private final StrategyOffer normal;
    private final StrategyOffer opening;

    static void run(DungeonMap map, List<StrategyCard> cards, List<String> normalIds, List<String> merchantIds) {
        // 挑战测试混合两种效果归属，保证任意抽出的五张都跨 B、C。
        for (String id : List.of("c2", "c4", "c6")) {
            cards.removeIf(card -> card.id().equals(id));
            cards.add(new StrategyCard(id, id, StrategyCategory.CHALLENGE, 1, "TEST ONLY", null, null,
                SWORD, EffectOwner.C, EffectScope.WEAPON));
        }
        StrategyCatalog catalog = new StrategyCatalog(cards, normalIds, merchantIds);
        new StrategyBatchTest(map, catalog).testValidation();
        for (int n = 0; n <= 5; n++) {
            new StrategyBatchTest(map, catalog).testCount(n);
        }
        for (String step : List.of("prepareB", "prepareC", "applyB", "applyC")) {
            new StrategyBatchTest(map, catalog).testFailure(step, false);
            new StrategyBatchTest(map, catalog).testFailure(step, true);
        }
        new StrategyBatchTest(map, catalog).testEliteRegistration();
        new StrategyBatchTest(map, catalog).testPreparationContract();
        new StrategyBatchTest(map, catalog).testChallengeRollback();
        new StrategyBatchTest(map, catalog).testReentryAndSync();
        new StrategyBatchTest(map, catalog).testLateFailure();
        new StrategyBatchTest(map, catalog).testBrokenRollback();
        System.out.println("PASS: strategy batches, " + checks + " checks.");
    }

    private StrategyBatchTest(DungeonMap map, StrategyCatalog catalog) {
        dungeon = new DungeonRuntime(map);
        generator = new StrategyOfferGenerator(catalog, dungeon, () -> current, "orb"::equals,
            new Random(7), (kind, slot) -> {
                if (failRead) throw new IllegalStateException("read");
                reads.add(kind);
                return slot == 0 ? ElementType.POISON : ElementType.FIRE;
            }, b, c, b::rebuildBakedStats);
        RoomRef elite = new RoomRef(1, 2);
        dungeon.onRoomCleared(dungeon.getCurrentRoomRef());
        dungeon.enterRoom(elite);
        dungeon.onRoomCleared(elite);
        dungeon.claimRoomReward(elite, () -> true);
        normal = generator.drawPentagramFive(generator.registerCurrentEliteReward());
        opening = generator.openStartingChallengeOffer();
    }

    private ActionResult choosePair() {
        return generator.selectStrategyCard(normal.offerId(), "pair");
    }

    private ActionResult challenges(Set<String> ids) {
        return generator.selectStartingChallenges(opening.offerId(), ids);
    }

    private void testValidation() {
        check(!challenges(null).success(), "Null is not a skip");
        Set<String> invalid = new HashSet<>();
        invalid.add(null);
        check(!challenges(invalid).success(), "Null card");
        check(!challenges(Set.of(opening.cards().getFirst().id(), "m1")).success(), "Foreign card");
        check(!challenges(Set.of("c1", "c2", "c3", "c4", "c5", "c6")).success(), "Six cards");
        check(!generator.selectStartingChallenges(normal.offerId(), Set.of()).success(), "Skipped normal");
        check(!generator.selectStrategyCard(opening.offerId(), opening.cards().getFirst().id()).success(),
            "Single-select bypassed opening");
        check(!generator.selectStartingChallenges("unknown", Set.of()).success(), "Invalid ID");
        check(events.isEmpty() && generator.openStartingChallengeOffer() == opening, "Invalid input committed");
    }

    private void testCount(int n) {
        current = BOW;
        List<StrategyCard> chosen = opening.cards().subList(0, n);
        Set<String> ids = new HashSet<>();
        for (StrategyCard card : chosen.reversed()) ids.add(card.id());
        check(challenges(ids).success(), "Challenge count " + n);
        check(!challenges(ids).success() && generator.openStartingChallengeOffer() == null, "Duplicate challenge");
        check(events.equals(n == 0 ? List.of() : SUCCESS), "Unexpected calls for " + n);
        if (n == 0) return;
        check(b.received == c.received, "Different lists");
        check(b.received.stream().map(StrategyApplication::card).toList().equals(chosen), "Offer order");
        try {
            b.received.clear();
            throw new AssertionError("Mutable selection");
        } catch (UnsupportedOperationException expected) {
            check(c.received.size() == n, "Changed batch");
        }
        for (StrategyApplication item : b.received) {
            boolean weapon = item.card().effectScope() == EffectScope.WEAPON;
            check(item.targetWeapon() == (weapon ? SWORD : null), "Wrong effect target");
            check((weapon ? c : b).applied.contains(item.card().id()), "Missing effect");
        }
        check(b.applied.size() + c.applied.size() == n, "Effect applied twice");
    }

    private void testFailure(String step, boolean throwsException) {
        TestStrategyModule module = step.endsWith("B") ? b : c;
        IllegalStateException failure = new IllegalStateException(step);
        Runnable fail = () -> { throw failure; };
        if (step.startsWith("prepare")) {
            if (throwsException) module.onPrepare = fail;
            else module.rejectPreparation = true;
        } else {
            if (throwsException) module.onApply = fail;
            else module.rejectApplication = true;
        }
        if (throwsException) {
            check(exception(this::choosePair) == failure, "Exception lost");
        } else {
            ActionResult result = choosePair();
            check(!result.success() && step.equals(result.reason()), "Failure lost");
        }
        List<String> expected = switch (step) {
            case "prepareB" -> List.of("prepareB");
            case "prepareC" -> List.of("prepareB", "prepareC", "rollbackB");
            case "applyB" -> List.of("prepareB", "prepareC", "applyB", "rollbackC", "rollbackB");
            default -> List.of("prepareB", "prepareC", "applyB", "applyC", "rollbackC", "rollbackB");
        };
        check(events.equals(expected), "Incorrect rollback order " + events);
        checkRestored();
        module.rejectPreparation = false;
        module.rejectApplication = false;
        module.onPrepare = () -> {};
        module.onApply = () -> {};
        events.clear();
        check(choosePair().success() && events.equals(SUCCESS), "Retry failed");
        check(b.applied.equals(List.of("pair")) && c.applied.isEmpty(), "Incorrect empty batch");
    }

    private void checkRestored() {
        check(b.applied.isEmpty() && c.applied.isEmpty(), "Effects leaked");
        check(generator.drawPentagramFive(normal.rewardId()) == normal, "Reward lost");
        check(generator.getOwnedSynergies().isEmpty(), "Synergy leaked");
        check(generator.getPendingSynergy(SWORD) == POISON_FIRE
            && generator.getPendingSynergy(BOW) == POISON_FIRE, "Guarantee lost");
    }

    private void testEliteRegistration() {
        // 第一份候选已经打开。另一个精英房具备奖励资格，但尚未登记编号。
        RoomRef next = new RoomRef(1, 4);
        check(dungeon.enterRoom(new RoomRef(1, 1)).success() && dungeon.enterRoom(next).success(),
            "Cannot reach second elite");
        check(dungeon.onRoomCleared(next).success() && dungeon.claimRoomReward(next, () -> true).success(),
            "Second elite not ready");
        List<String> nested = new ArrayList<>();
        b.onApply = () -> nested.add(generator.registerCurrentEliteReward());
        c.rejectApplication = true;
        check(!choosePair().success(), "Expected C to fail");
        String id = generator.registerCurrentEliteReward();
        check(id != null && id.equals(generator.registerCurrentEliteReward()), "Unstable elite ID");
        check(nested.size() == 1 && nested.getFirst() == null, "B.apply registered a reward that survived rollback");
        check(generator.drawPentagramFive(id) != null, "Second elite lost eligibility");
        checkRestored();

        Runnable reject = () -> check(generator.registerCurrentEliteReward() == null, "Nested registration");
        b.onPrepare = reject;
        b.onApply = reject;
        c.onRollback = reject;
        check(!choosePair().success(), "Expected rollback");
        c.rejectApplication = false;
        b.onRefresh = reject;
        check(choosePair().success(), "Retry failed");
        check(id.equals(generator.registerCurrentEliteReward()), "Reward changed after retry");
    }

    private void testPreparationContract() {
        StrategyPreparation ready = b.prepareStrategyBatch(List.of());
        check(ready.success() && ready.batch() != null, "Missing empty batch");
        try {
            new StrategyPreparation(false, "rejected", ready.batch());
            throw new AssertionError("Failure accepted a non-null batch");
        } catch (IllegalArgumentException expected) {
            ready.batch().rollback();
        }
        try {
            new StrategyPreparation(true, "", null);
            throw new AssertionError("Success accepted a null batch");
        } catch (IllegalArgumentException expected) {
            check(b.applied.isEmpty(), "Preparation changed state");
        }
        c.rejectPreparation = true;
        StrategyPreparation rejected = c.prepareStrategyBatch(List.of());
        check(!rejected.success() && rejected.batch() == null, "Invalid rejection");
        events.clear();
        check(!choosePair().success(), "Rejected batch submitted");
        check(events.equals(List.of("prepareB", "prepareC", "rollbackB")),
            "Only B has returned a batch to roll back");
        checkRestored();
    }

    private void testChallengeRollback() {
        StrategyOffer merchant = generator.onMerchantStrategyOrbPickedUp("orb");
        c.rejectApplication = true;
        check(!generator.selectStrategyCard(merchant.offerId(), "m5").success(), "Merchant failure");
        check(generator.onMerchantStrategyOrbPickedUp("orb") == merchant && b.applied.isEmpty(), "Lost orb");
        c.rejectApplication = false;
        events.clear();
        check(generator.selectStrategyCard(merchant.offerId(), "m5").success() && events.equals(SUCCESS),
            "Merchant submission");
        check(!generator.selectStrategyCard(merchant.offerId(), "m5").success(), "Duplicate orb");
        Set<String> ids = new HashSet<>();
        for (StrategyCard card : opening.cards()) ids.add(card.id());
        events.clear();
        c.rejectApplication = true;
        c.onApply = () -> check(b.applied.size() > 1 && !c.applied.isEmpty(), "Partial writes not exercised");
        check(!challenges(ids).success(), "Partial challenge accepted");
        check(b.applied.equals(List.of("m5")) && c.applied.isEmpty(), "Did not restore earlier effects");
        check(generator.openStartingChallengeOffer() == opening && !events.contains("refresh"), "Lost challenges");
        c.rejectApplication = false;
        events.clear();
        check(challenges(ids).success() && events.equals(SUCCESS), "Challenge retry failed");
        check(b.applied.size() + c.applied.size() == 6, "Missing or repeated effect");
    }

    private void testReentryAndSync() {
        Runnable reenter = () -> {
            check(!choosePair().success() && !challenges(Set.of()).success(), "Nested submission");
            check(generator.onMerchantStrategyOrbPickedUp("orb") == null, "Nested generation");
        };
        b.onPrepare = reenter;
        b.onApply = reenter;
        c.onRollback = reenter;
        c.rejectApplication = true;
        check(!choosePair().success(), "Rollback reentry");
        c.rejectApplication = false;
        c.onApply = reads::clear;
        events.clear();
        b.onRefresh = () -> {
            reenter.run();
            check(reads.equals(Set.of(SWORD, BOW)), "Both weapons must sync before refresh");
            check(generator.getOwnedSynergies().equals(Set.of(POISON_FIRE)), "Refresh before ownership");
            check(generator.getActiveSynergy(SWORD) == POISON_FIRE && generator.getActiveSynergy(BOW) == POISON_FIRE,
                "Active synergy mismatch");
            check(generator.drawPentagramFive(normal.rewardId()) == null, "Offer still open at refresh");
        };
        check(choosePair().success() && !choosePair().success() && events.equals(SUCCESS), "Duplicate submit");
        check(challenges(Set.of()).success(), "Nested skip consumed opening");
    }

    private void testLateFailure() {
        c.onApply = () -> failRead = true;
        check("read".equals(exception(this::choosePair).getMessage()), "Missing sync error");
        failRead = false;
        check(!events.contains("refresh"), "Refreshed after failed sync");
        checkRestored();
        c.onApply = () -> {};
        check(b.attribute == 10 && b.panelCache == 10, "Wrong starting values");
        b.onApply = () -> check(b.attribute == 11 && b.panelCache == 10, "Cache changed during apply");
        b.onRefresh = () -> {
            check(b.attribute == 11 && b.panelCache == 11, "Panel failure before cache write");
            throw new IllegalStateException("panel");
        };
        events.clear();
        check("panel".equals(exception(this::choosePair).getMessage()), "Missing panel error");
        check(events.subList(4, events.size()).equals(List.of("refresh", "rollbackC", "rollbackB")), "Late rollback");
        checkRestored();
        check(b.attribute == 10 && b.panelCache == 10, "Attribute or cache not restored");
        check(normal.rewardId().equals(generator.registerCurrentEliteReward()), "Elite ID changed");
        b.onRefresh = () -> {};
        check(choosePair().success(), "Late failure consumed reward");
        check(b.attribute == 11 && b.panelCache == 11, "Retry did not refresh stats");
        check(generator.getOwnedSynergies().equals(Set.of(POISON_FIRE)), "Retry lost synergy");
        check(!choosePair().success() && b.attribute == 11 && b.panelCache == 11, "Duplicate stacked stats");
    }

    private void testBrokenRollback() {
        c.onApply = () -> { throw new IllegalStateException("apply"); };
        c.onRollback = () -> { throw new IllegalStateException("C"); };
        b.onRollback = () -> { throw new IllegalStateException("B"); };
        IllegalStateException error = exception(this::choosePair);
        check("apply".equals(error.getCause().getMessage()), "Missing initial error");
        check(error.getSuppressed().length == 2 && "C".equals(error.getSuppressed()[0].getMessage())
            && "B".equals(error.getSuppressed()[1].getMessage()), "Incomplete rollback diagnostics");
        events.clear();
        exception(() -> challenges(Set.of()));
        IllegalStateException stopped = exception(generator::openStartingChallengeOffer);
        check(stopped.getMessage().equals(exception(generator::registerCurrentEliteReward).getMessage()),
            "Elite registration bypassed rollback failure");
        check(events.isEmpty(), "Continued after rollback failure");
    }

    private static IllegalStateException exception(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Exception expected");
        } catch (IllegalStateException expected) {
            return expected;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
