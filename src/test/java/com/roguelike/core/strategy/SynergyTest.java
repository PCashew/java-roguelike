package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import static com.roguelike.core.common.ElementType.*;
import static com.roguelike.core.common.SynergyType.*;
import static com.roguelike.core.weapon.WeaponKind.*;

/** 复用第一部分的测试地图和卡池。用两组槽位和计数器代替 C 与实际效果提交。 */
final class SynergyTest {
    private static int checks;
    private final DungeonRuntime dungeon;
    private final StrategyOfferGenerator generator;
    private final Consumer<WeaponKind> changed;
    private final EnumMap<WeaponKind, ElementType[]> slots = new EnumMap<>(WeaponKind.class);
    private final List<WeaponKind> slotReads = new ArrayList<>();
    private WeaponKind current = SWORD;
    private WeaponKind lastTarget;
    private int commits;
    private boolean accept = true;
    private Runnable duringCommit = () -> {};

    private SynergyTest(DungeonMap map, StrategyCatalog catalog) {
        dungeon = new DungeonRuntime(map);
        slots.put(SWORD, new ElementType[] {POISON, FIRE});
        slots.put(BOW, new ElementType[] {ELECTRIC, PHYSICAL});
        TestStrategyModule b = new TestStrategyModule(EffectOwner.B);
        b.onApply = () -> {
            commits++;
            lastTarget = b.received.get(0).targetWeapon();
            duringCommit.run();
            b.rejectApplication = !accept;
        };
        generator = new StrategyOfferGenerator(catalog, dungeon, () -> current, "boss"::equals, new Random(3),
            (kind, slot) -> {
                slotReads.add(kind);
                return slots.get(kind)[slot];
            }, b, new TestStrategyModule(EffectOwner.C), () -> {});
        changed = generator::onInscriptionsChanged;
    }

    static void run(DungeonMap map, List<StrategyCard> cards, List<String> normal, List<String> merchant) {
        testPairs();
        StrategyCatalog incomplete = new StrategyCatalog(cards, normal, merchant);
        for (SynergyType pair : SynergyType.values()) {
            if (pair != POISON_FIRE) {
                cards.add(new StrategyCard(pair.name(), "TEST", StrategyCategory.ATTRIBUTE, 1, "TEST ONLY",
                    null, pair, null, EffectOwner.B, EffectScope.PLAYER));
            }
        }
        StrategyCatalog catalog = new StrategyCatalog(cards, normal, merchant);
        new SynergyTest(map, catalog).testServiceInterface();
        new SynergyTest(map, catalog).testIndependentWeapons(merchant);
        new SynergyTest(map, catalog).testChangedPair();
        new SynergyTest(map, catalog).testSharedUnlock();
        new SynergyTest(map, catalog).testPendingQueryWithoutNotification();
        new SynergyTest(map, catalog).testMissedCallbackAndRetry();
        new SynergyTest(map, catalog).testExceptionAndReentry();
        new SynergyTest(map, catalog).testResidence();
        new SynergyTest(map, incomplete).testMissingCard();
        new SynergyTest(map, new StrategyCatalog(cards, normal.subList(0, 4), merchant)).testFourOrdinaryCards();
        System.out.println("PASS: dual-weapon synergies, " + checks + " checks.");
    }

    private static void testPairs() {
        pair(POISON, FIRE, POISON_FIRE);
        pair(POISON, ELECTRIC, POISON_ELECTRIC);
        pair(POISON, PHYSICAL, POISON_PHYSICAL);
        pair(FIRE, ELECTRIC, FIRE_ELECTRIC);
        pair(FIRE, PHYSICAL, FIRE_PHYSICAL);
        pair(ELECTRIC, PHYSICAL, ELECTRIC_PHYSICAL);
        check(resolve(null, FIRE) == null && resolve(FIRE, null) == null && resolve(FIRE, FIRE) == null, "Invalid pair");
    }

    private static void pair(ElementType a, ElementType b, SynergyType expected) {
        check(resolve(a, b) == expected && resolve(b, a) == expected, "Pair order: " + expected);
    }

    private String reward(int index) {
        RoomRef entry = new RoomRef(1, 1);
        RoomRef elite = new RoomRef(1, index);
        if (!dungeon.getState(entry).completed()) {
            check(dungeon.onRoomCleared(entry).success(), "Entry");
        }
        check(dungeon.enterRoom(entry).success() && dungeon.enterRoom(elite).success(), "Move to elite");
        check(dungeon.onRoomCleared(elite).success() && dungeon.claimRoomReward(elite, () -> true).success(), "Claim");
        String id = generator.registerCurrentEliteReward();
        check(id != null, "Missing reward");
        return id;
    }

    private StrategyOffer draw(int index, SynergyType expected) {
        StrategyOffer offer = generator.drawPentagramFive(reward(index));
        check(offer.targetWeapon() == current && offer.guaranteedSynergy() == expected, "Wrong weapon or guarantee");
        check(offer.cards().get(0).synergyType() == expected, "Wrong first card");
        check(offer.cards().stream().map(StrategyCard::id).distinct().count() == 5, "Duplicate ID");
        check(offer.cards().subList(1, 5).stream().allMatch(card -> card.synergyType() == null
            && card.supports(current) && card.category() != StrategyCategory.MERCHANT_ONLY), "Wrong ordinary cards");
        return offer;
    }

    private boolean select(StrategyOffer offer, int index) {
        return generator.selectStrategyCard(offer.offerId(), offer.cards().get(index).id()).success();
    }

    private void testServiceInterface() {
        IStrategyService service = generator;
        StrategyOffer start = service.openStartingChallengeOffer();
        check(start != null && start.cards().size() == 5, "Challenge offer");
        check(service.openStartingChallengeOffer() == start, "Challenge rerolled");
        Set<String> picks = Set.of(start.cards().get(0).id(), start.cards().get(1).id());
        check(service.selectStartingChallenges(start.offerId(), picks).success(), "Challenge selection");
        check(!service.selectStartingChallenges(start.offerId(), picks).success(), "Repeated challenge");

        check(service.getOwnedSynergies().isEmpty() && service.getActiveSynergy(SWORD) == null, "Initial state");
        check(service.getPendingSynergy(SWORD) == POISON_FIRE, "Initial guarantee");
        slots.get(SWORD)[1] = ELECTRIC;
        Consumer<WeaponKind> notify = service::onInscriptionsChanged;
        // 查询待保底本身会同步，先单独验证通知已读取目标武器。
        slotReads.clear();
        notify.accept(SWORD);
        check(slotReads.contains(SWORD) && !slotReads.contains(BOW), "Notification did not isolate sword");
        check(service.getPendingSynergy(SWORD) == POISON_ELECTRIC, "Changed guarantee");
        check(service.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Changed unrelated weapon");

        String id = reward(2);
        StrategyOffer offer = service.drawPentagramFive(id);
        check(offer != null && offer.cards().size() == 5 && offer.cards().get(0).synergyType() == POISON_ELECTRIC,
            "Normal offer");
        check(generator.drawPentagramFive(id) == offer, "Separate offer cache");
        String card = offer.cards().get(0).id();
        check(service.selectStrategyCard(offer.offerId(), card).success(), "Single selection");
        check(!service.selectStrategyCard(offer.offerId(), card).success(), "Repeated selection");
        check(service.getOwnedSynergies().equals(Set.of(POISON_ELECTRIC)), "Missing ownership");
        check(service.getActiveSynergy(SWORD) == POISON_ELECTRIC && service.getPendingSynergy(SWORD) == null,
            "Activation");
        check(service.getActiveSynergy(BOW) == null, "Activated other weapon");
        StrategyOffer orb = generator.onMerchantStrategyOrbPickedUp("boss");
        check(service.selectStrategyCard(orb.offerId(), orb.cards().get(0).id()).success(), "Orb selection");
    }

    private void testIndependentWeapons(List<String> merchant) {
        check(generator.getPendingSynergy(SWORD) == POISON_FIRE, "Initial sword");
        check(generator.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Initial bow");
        check(generator.getActiveSynergy(SWORD) == null, "Unowned pair activated");
        current = BOW;
        StrategyOffer bow = draw(2, ELECTRIC_PHYSICAL);
        check(generator.getPendingSynergy(SWORD) == POISON_FIRE, "Switch cleared sword");
        StrategyOffer orb = generator.onMerchantStrategyOrbPickedUp("boss");
        check(orb.guaranteedSynergy() == null && orb.cards().stream().map(StrategyCard::id).toList().equals(merchant),
            "Merchant replacement");
        StrategyOffer start = generator.openStartingChallengeOffer();
        check(start.guaranteedSynergy() == null && start.cards().stream()
            .allMatch(card -> card.category() == StrategyCategory.CHALLENGE), "Challenge replacement");
        check(!select(start, 0) && commits == 0, "Challenge accepted by single-choice method");
        check(select(orb, 0) && generator.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Merchant cleared guarantee");
        current = SWORD;
        check(select(bow, 0) && bow.targetWeapon() == BOW && lastTarget == null, "Player synergy target");
        check(generator.getPendingSynergy(SWORD) == POISON_FIRE && generator.getPendingSynergy(BOW) == null,
            "Unlock cleared unrelated pending");
        check(generator.getActiveSynergy(BOW) == ELECTRIC_PHYSICAL && generator.getActiveSynergy(SWORD) == null,
            "Activated globally");
        check(select(draw(4, POISON_FIRE), 0), "Second unlock");
        check(generator.getOwnedSynergies().equals(Set.of(POISON_FIRE, ELECTRIC_PHYSICAL)), "Lost first unlock");
    }

    private void testChangedPair() {
        StrategyOffer original = draw(2, POISON_FIRE);
        List<StrategyCard> before = List.copyOf(original.cards());
        slots.put(SWORD, new ElementType[] {POISON, null});
        changed.accept(SWORD);
        check(generator.getPendingSynergy(SWORD) == null, "Single slot kept pending");
        slots.get(SWORD)[1] = POISON;
        changed.accept(SWORD);
        check(generator.getPendingSynergy(SWORD) == null, "Duplicate elements created pending");
        slots.get(SWORD)[1] = ELECTRIC;
        changed.accept(SWORD);
        check(generator.getPendingSynergy(SWORD) == POISON_ELECTRIC, "New pair missing");
        check(generator.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Sword notification changed bow");
        current = BOW;
        check(!select(original, 0) && commits == 0, "Stale card executed");
        check(!generator.selectStrategyCard(original.offerId(), "m1").success(), "Foreign card");
        check(!generator.selectStrategyCard("unknown", "pair").success(), "Unknown offer");
        StrategyOffer reopened = generator.drawPentagramFive(original.rewardId());
        check(reopened == original && reopened.status() == OfferStatus.OFFERED
            && reopened.cards().equals(before), "Offer invalidated or replaced");
        check(generator.getOwnedSynergies().isEmpty() && commits == 0, "Invalid choice had effects");
        WeaponKind expected = original.cards().get(1).effectScope() == EffectScope.WEAPON ? SWORD : null;
        check(select(original, 1) && commits == 1 && lastTarget == expected, "Legal alternative rejected");
        check(!select(original, 2) && generator.drawPentagramFive(original.rewardId()) == null, "Double selection");
        current = SWORD;
        draw(4, POISON_ELECTRIC);
    }

    private void testSharedUnlock() {
        slots.put(BOW, new ElementType[] {FIRE, POISON});
        changed.accept(BOW);
        StrategyOffer sword = draw(2, POISON_FIRE);
        current = BOW;
        StrategyOffer bow = draw(4, POISON_FIRE);
        Set<SynergyType> old = generator.getOwnedSynergies();
        check(select(sword, 0), "First unlock failed");
        check(old.isEmpty() && generator.getOwnedSynergies().equals(Set.of(POISON_FIRE)), "Owned snapshot mutated");
        try {
            generator.getOwnedSynergies().clear();
            throw new AssertionError("Mutable owned synergies");
        } catch (UnsupportedOperationException expected) {
            check(generator.getOwnedSynergies().contains(POISON_FIRE), "External modification");
        }
        for (WeaponKind kind : WeaponKind.values()) {
            check(generator.getPendingSynergy(kind) == null, "Same pending survived acquisition");
            check(generator.getActiveSynergy(kind) == POISON_FIRE, "Matching weapon inactive");
        }
        check(!select(bow, 0) && commits == 1, "Obtained unique synergy twice");
        check(generator.drawPentagramFive(bow.rewardId()) == bow && select(bow, 4), "Second reward lost");
        slots.get(BOW)[0] = ELECTRIC;
        changed.accept(BOW);
        check(generator.getActiveSynergy(BOW) == null && generator.getActiveSynergy(SWORD) == POISON_FIRE,
            "Changing bow affected sword");
        check(generator.getPendingSynergy(BOW) == POISON_ELECTRIC, "No new pending");
        slots.get(BOW)[0] = FIRE;
        changed.accept(BOW);
        check(generator.getActiveSynergy(BOW) == POISON_FIRE && generator.getPendingSynergy(BOW) == null,
            "Restoring imprint lost ownership");
    }

    private void testPendingQueryWithoutNotification() {
        check(generator.getPendingSynergy(SWORD) == POISON_FIRE, "Initial sword guarantee");
        check(generator.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Initial bow guarantee");
        slots.get(SWORD)[1] = ELECTRIC; // 刻意不发送通知，也不打开候选。
        check(generator.getPendingSynergy(SWORD) == POISON_ELECTRIC, "Stale sword guarantee on query");
        check(generator.getPendingSynergy(BOW) == ELECTRIC_PHYSICAL, "Sword query affected bow");
    }

    private void testMissedCallbackAndRetry() {
        slots.get(SWORD)[1] = ELECTRIC;
        StrategyOffer offer = draw(2, POISON_ELECTRIC);
        slots.get(SWORD)[1] = FIRE;
        check(!select(offer, 0) && commits == 0, "Missed stale card without notification");
        slots.get(SWORD)[1] = ELECTRIC;
        accept = false;
        check(!select(offer, 0) && generator.getOwnedSynergies().isEmpty(), "Failed submission unlocked synergy");
        check(generator.drawPentagramFive(offer.rewardId()) == offer, "Failed submission consumed offer");
        accept = true;
        check(select(offer, 0), "Restored pair rejected");
        draw(4, null);
    }

    private void testExceptionAndReentry() {
        StrategyOffer offer = draw(2, POISON_FIRE);
        IllegalStateException failure = new IllegalStateException("Test submission failure");
        duringCommit = () -> { throw failure; };
        try {
            select(offer, 0);
            throw new AssertionError("Submission exception swallowed");
        } catch (IllegalStateException expected) {
            check(expected == failure, "Unexpected exception");
        }
        check(generator.drawPentagramFive(offer.rewardId()) == offer && generator.getOwnedSynergies().isEmpty(),
            "Exception consumed reward");
        duringCommit = () -> {
            check(!select(offer, 1), "Nested selection allowed");
            check(!select(offer, 0), "Repeated selection during commit allowed");
        };
        check(select(offer, 0) && commits == 2, "Retry or reentry count");
        check(generator.getOwnedSynergies().equals(Set.of(POISON_FIRE)), "Retry lost synergy");
    }

    private void testResidence() {
        StrategyOffer first = draw(2, POISON_FIRE);
        check(select(first, 3) && generator.getPendingSynergy(SWORD) == POISON_FIRE, "Skipped guarantee lost");
        draw(4, POISON_FIRE);
    }

    private void testMissingCard() {
        current = BOW;
        String id = reward(2);
        check(generator.drawPentagramFive(id) == null, "Missing synergy was silently skipped");
        current = SWORD;
        check(generator.drawPentagramFive(id).guaranteedSynergy() == POISON_FIRE, "Lost reward on failed draw");
    }

    private void testFourOrdinaryCards() {
        draw(2, POISON_FIRE);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
