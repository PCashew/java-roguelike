package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import static com.roguelike.core.common.ElementType.*;
import static com.roguelike.core.weapon.WeaponKind.*;

final class StandardStrategyTest {
    private static final StrategyCatalog CARDS = StrategyCatalog.standard();
    private static int checks;
    private final DungeonRuntime run;
    private final TestStrategyModule b = new TestStrategyModule(EffectOwner.B);
    private final TestStrategyModule c = new TestStrategyModule(EffectOwner.C);
    private final StrategyOfferGenerator generator;
    private Runnable onRead = () -> {};
    private WeaponKind target = SWORD;
    private ElementType[] sword = {FIRE, null};
    private ElementType[] bow = {POISON, null};

    private StandardStrategyTest(DungeonMap map, StrategyCatalog catalog, int seed) {
        run = new DungeonRuntime(map);
        generator = new StrategyOfferGenerator(catalog, run, () -> target, id -> true, new Random(seed),
            (kind, slot) -> {
                onRead.run();
                return (kind == SWORD ? sword : bow)[slot];
            }, b, c, b::rebuildBakedStats);
    }

    static void run(DungeonMap map) {
        catalogAndWeights();
        List<String> ordinary = List.of("F01", "F02", "P01", "P02", "E01", "E02", "H01", "H02");
        List<StrategyCard> definitions = new ArrayList<>(ordinary.stream().map(CARDS::getById).toList());
        definitions.add(CARDS.getById("L01"));
        definitions.add(CARDS.getById("L06"));
        new StandardStrategyTest(map, new StrategyCatalog(definitions, ordinary, List.of()), 83).redraw();
        var redrawCards = new StrategyCatalog(definitions, ordinary, List.of());
        new StandardStrategyTest(map, redrawCards, 83).twoRedraws();
        new StandardStrategyTest(map, redrawCards, 83).failureAfterClaim();
        checkPoolBounds();
        for (WeaponKind kind : WeaponKind.values()) {
            for (boolean dual : List.of(false, true)) {
                Set<String> seen = new HashSet<>();
                for (int seed = 0; seed < 100; seed++) {
                    var game = new StandardStrategyTest(map, CARDS, seed);
                    StrategyOffer offer = game.draw(kind, dual);
                    check(new StandardStrategyTest(map, CARDS, seed).draw(kind, dual).cards().equals(offer.cards()),
                        "Seed replay");
                    check(offer.cards().stream().distinct().count() == 5, "Duplicates");
                    for (StrategyCard card : offer.cards()) seen.add(card.id());
                }
                check(seen.size() == (dual ? 18 : 15) && seen.containsAll(List.of("F01", "P02",
                    kind == SWORD ? "S03" : "B03")) && seen.contains("H02") == dual
                    && !seen.contains("E01") && !seen.contains("E02"), "Wrong pool " + seen);
            }
        }
        List<String> ids = List.of("U08", "F01", "U01", "U05", "U02");
        var small = new StrategyCatalog(ids.stream().map(CARDS::getById).toList(), ids, List.of());
        new StandardStrategyTest(map, small, 0).cached();
        new StandardStrategyTest(map, small, 0).shortPool();
        var shortIds = ids.subList(0, 3);
        List<StrategyCard> cards = new ArrayList<>(shortIds.stream().map(CARDS::getById).toList());
        cards.add(CARDS.getById("L01"));
        var shortGame = new StandardStrategyTest(map, new StrategyCatalog(cards, shortIds, List.of()), 0);
        shortGame.sword[1] = POISON;
        String reward = shortGame.reward(2);
        check(shortGame.generator.drawPentagramFive(reward) == null
            && shortGame.generator.getOfferFailure(reward).contains("3 available, 4 required")
            && shortGame.generator.pendingEliteRewards(shortGame.run).containsValue(reward), "Short with pity");
        new StandardStrategyTest(map, CARDS, 0).special();
        System.out.println("PASS: standard strategy, " + checks + " checks.");
    }

    // 每次购买或精英选卡最多排除一个 ID。按商店满售、前两次奖励已选作保守估计。
    private static void checkPoolBounds() {
        for (WeaponKind weapon : WeaponKind.values()) {
            var pool = CARDS.candidatesFor(StrategySource.NORMAL, weapon);
            check(pool.size() == 19 && pool.stream().noneMatch(card -> card.category() == StrategyCategory.CHALLENGE
                || card.synergyType() != null || card.category() == StrategyCategory.MERCHANT_ONLY), "Normal only");
            for (ElementType first : ElementType.values()) {
                long single = pool.stream().filter(card -> card.elementType() == null || card.elementType() == first).count();
                check(single == 13 && single - 4 >= 5, "First stage supply");
                for (ElementType other : ElementType.values()) {
                    if (first == other) continue;
                    long dual = single + pool.stream().filter(card -> card.elementType() == other).count();
                    check(dual == 15 && dual - 8 - 2 >= 5, "Third stage supply");
                }
            }
        }
    }

    private static void catalogAndWeights() {
        Set<String> ids = new HashSet<>();
        for (StrategyCategory type : StrategyCategory.values()) {
            for (StrategyCard card : CARDS.findByCategory(type)) check(ids.add(card.id()), "Duplicate ID");
        }
        check(ids.size() == 39, "Card total");
        for (String prefix : "UPFEHSBLCM".split("")) {
            int total = switch (prefix) {
                case "U" -> 8;
                case "S", "B" -> 3;
                case "L", "C" -> 6;
                case "M" -> 5;
                default -> 2;
            };
            for (int i = 1; i <= total; i++) {
                StrategyCard card = CARDS.getById(prefix + "0" + i);
                StrategyCategory expected = switch (prefix) {
                    case "U" -> StrategyCategory.UNIVERSAL;
                    case "B", "S" -> StrategyCategory.WEAPON;
                    case "C" -> StrategyCategory.CHALLENGE;
                    case "M" -> StrategyCategory.MERCHANT_ONLY;
                    default -> StrategyCategory.ATTRIBUTE;
                };
                check(card.category() == expected && (expected != StrategyCategory.CHALLENGE || card.rarity() == 3),
                    "Category " + card.id());
            }
        }
        for (SynergyType pair : SynergyType.values()) check(CARDS.findSynergy(pair).rarity() == 4, "Missing pair");
        var three = List.of(CARDS.getById("U01"), CARDS.getById("U05"), CARDS.getById("U08"));
        for (int i = 0; i < 10; i++) {
            int roll = i;
            Random edge = new Random(0) {
                @Override public int nextInt(int bound) {
                    check(bound == 10, "Weight sum");
                    return roll;
                }
            };
            var pool = new ArrayList<>(three);
            StrategyCard pick = StrategyOfferGenerator.takeWeighted(pool, edge);
            check(pick == three.get(i < 5 ? 0 : i < 8 ? 1 : 2) && !pool.contains(pick), "Boundary " + i);
        }
        Random random = new Random(83);
        int[] hits = new int[3];
        for (int i = 0; i < 30000; i++) {
            hits[StrategyOfferGenerator.takeWeighted(new ArrayList<>(three), random).rarity() - 1]++;
        }
        System.out.println("Weight sample: " + java.util.Arrays.toString(hits));
        check(Math.abs(hits[0] - 15000) < 500 && Math.abs(hits[1] - 9000) < 500
            && Math.abs(hits[2] - 6000) < 500, "Weight trend");
    }

    private String reward(int number) {
        RoomRef entry = new RoomRef(1, 1);
        RoomRef elite = new RoomRef(1, number);
        if (!run.getState(entry).completed()) check(run.onRoomCleared(entry).success(), "Entry");
        check(run.enterRoom(entry).success() && run.enterRoom(elite).success(), "Move");
        check(run.onRoomCleared(elite).success() && run.claimRoomReward(elite, () -> true).success(), "Reward");
        return generator.registerCurrentEliteReward();
    }

    private StrategyOffer draw(WeaponKind kind, boolean dual) {
        target = kind;
        if (dual) {
            sword[1] = PHYSICAL;
            bow[1] = FIRE;
        }
        StrategyOffer offer = generator.drawPentagramFive(reward(2));
        String pair = kind == SWORD ? "L05" : "L01";
        check(dual ? offer.cards().getFirst().id().equals(pair) : offer.guaranteedSynergy() == null, "Pity");
        check(offer.cards().stream().allMatch(card -> card.supports(kind)), "Weapon");
        return offer;
    }

    private void cached() {
        IStrategyService api = generator;
        StrategyOffer one = api.drawPentagramFive(reward(2));
        StrategyOffer two = api.drawPentagramFive(reward(4));
        String id = one.offerId();
        b.rejectPreparation = true;
        check(!api.selectStrategyCard(id, "U08").success() && api.getAcquiredCount("U08") == 0, "Prepare");
        b.rejectPreparation = false;
        c.rejectApplication = true;
        check(!api.selectStrategyCard(id, "U08").success() && api.getAcquiredCount("U08") == 0, "Apply");
        c.rejectApplication = false;
        b.onRefresh = () -> { throw new IllegalStateException("refresh"); };
        try {
            api.selectStrategyCard(id, "U08");
            throw new AssertionError("Expected failure");
        } catch (IllegalStateException expected) {
            check(api.getAcquiredCount("U08") == 0 && b.applied.isEmpty(), "Rollback");
        }
        b.onRefresh = () -> {};
        check(api.selectStrategyCard(id, "U08").success() && api.getRemainingCount("U08") == 0, "Retry");
        target = BOW;
        sword[0] = PHYSICAL;
        check(api.drawPentagramFive(two.rewardId()) == two && two.targetWeapon() == SWORD, "Cache");
        check(!api.selectStrategyCard(two.offerId(), "U08").success(), "Cap");
        check(!api.selectStrategyCard(two.offerId(), "F01").success(), "Stale element");
        check(api.getOfferFailure(two.rewardId()) == null && api.selectStrategyCard(two.offerId(), "U01").success()
            && api.getRemainingCount("U01") == 2, "Remaining choice");
    }

    private void shortPool() {
        String id = reward(2);
        sword[0] = POISON;
        check(generator.getAcquiredCount("U08") == 0 && generator.drawPentagramFive(id) == null
            && generator.getOfferFailure(id).contains("4 available, 5 required"), "Short pool");
        bow[0] = FIRE;
        StrategyOffer offer = generator.drawPentagramFive(id);
        check(offer != null && generator.getOfferFailure(id) == null, "Retry");
    }

    private void twoRedraws() {
        sword[1] = POISON;
        String id = reward(2);
        StrategyOffer first = generator.drawPentagramFive(id);
        sword = new ElementType[]{ELECTRIC, PHYSICAL};
        bow[0] = ELECTRIC;
        StrategyOffer second = generator.redrawPentagramFive(first.offerId());
        sword = new ElementType[]{FIRE, POISON};
        bow[0] = FIRE;
        StrategyOffer third = generator.redrawPentagramFive(second.offerId());
        check(generator.getOfferStatus(first) == OfferStatus.INVALIDATED
            && generator.getOfferStatus(second) == OfferStatus.INVALIDATED && third.rewardId().equals(id),
            "Two replacements");
        for (StrategyOffer offer : List.of(first, second, third)) {
            check(generator.selectStrategyCard(offer.offerId(), "F01").success() == (offer == third),
                "Only latest offer can claim");
        }
        check(!generator.selectStrategyCard(third.offerId(), "F01").success()
            && generator.getAcquiredCount("F01") == 1 && generator.drawPentagramFive(id) == null,
            "Two redraws still grant once");
    }

    private void failureAfterClaim() {
        sword[1] = POISON;
        String id = reward(2);
        StrategyOffer original = generator.drawPentagramFive(id);
        String offer = original.offerId();
        sword = new ElementType[]{ELECTRIC, null};
        bow[0] = ELECTRIC;
        check(generator.redrawPentagramFive(offer) == null, "Short redraw");
        String reason = generator.getOfferFailure(id);
        check(reason.contains("2 available, 5 required"), "Expected shortage");
        String other = reward(4);
        check(generator.drawPentagramFive(other) == null, "Independent shortage");

        bow[0] = FIRE;
        c.rejectApplication = true;
        check(!generator.selectStrategyCard(offer, "F01").success(), "Reject application");
        c.rejectApplication = false;
        bow[0] = ELECTRIC;
        check(reason.equals(generator.getOfferFailure(id)), "Rejected claim lost diagnostic");

        bow[0] = FIRE;
        b.onRefresh = () -> { throw new IllegalStateException("refresh"); };
        try {
            generator.selectStrategyCard(offer, "F01");
            throw new AssertionError("Expected refresh failure");
        } catch (IllegalStateException expected) {
            bow[0] = ELECTRIC;
            check("refresh".equals(expected.getMessage()) && reason.equals(generator.getOfferFailure(id)),
                "Rollback lost diagnostic");
        }
        b.onRefresh = () -> {};
        bow[0] = FIRE;
        check(generator.getOfferFailure(id) == null, "Choice restored");
        var result = generator.selectStrategyCard(offer, "F01");
        boolean pending = generator.pendingEliteRewards(run).containsValue(id);
        System.out.println("FIX-20 F01=" + result + " after=" + generator.getOfferStatus(original)
            + " pending=" + pending + " error=" + generator.getOfferFailure(id));
        check(result.success() && generator.getOfferStatus(original) == OfferStatus.COMPLETED
            && !pending && generator.getOfferFailure(id) == null, "Completed reward retained failure");
        check(reason.equals(generator.getOfferFailure(other)), "Other reward diagnostic lost");
    }

    private void redraw() {
        IStrategyService api = generator;
        sword[1] = POISON;
        String reward = reward(2);
        StrategyOffer old = api.drawPentagramFive(reward);
        String id = old.offerId();
        check(old.cards().getFirst().id().equals("L01"), "Original pity");
        target = BOW;
        sword = new ElementType[]{ELECTRIC, null};
        bow[0] = ELECTRIC;
        check(api.redrawPentagramFive(id) == null && api.getOfferFailure(reward).contains("2 available"),
            "Short redraw");
        check(api.drawPentagramFive(reward) == old && generator.pendingEliteRewards(run).containsValue(reward),
            "Keep old after shortage");
        sword[1] = PHYSICAL;
        bow[0] = FIRE;
        check(api.redrawPentagramFive(id) == null && api.getOfferFailure(reward) == null, "Eligibility restored");
        bow[0] = ELECTRIC;
        onRead = () -> { throw new IllegalStateException("slot offline"); };
        try {
            api.redrawPentagramFive(id);
            throw new AssertionError("Missing read failure");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().equals("slot offline") && api.drawPentagramFive(reward) == old,
                "Keep old after exception");
        }
        onRead = () -> {
            onRead = () -> {};
            check(api.redrawPentagramFive(id) == null && api.drawPentagramFive(reward) == old,
                "Reentrant redraw");
            check(!api.selectStrategyCard(id, "P01").success(), "Reentrant selection");
        };
        StrategyOffer fresh = api.redrawPentagramFive(id);
        check(fresh.rewardId().equals(reward) && !fresh.offerId().equals(id) && fresh.targetWeapon() == SWORD
            && fresh.cards().getFirst().id().equals("L06"), "Target or new pity");
        check(api.getOfferStatus(old) == OfferStatus.INVALIDATED && api.getOfferStatus(fresh) == OfferStatus.OFFERED
            && api.getOfferFailure(reward) == null, "Replace only on success");
        sword = new ElementType[]{FIRE, POISON};
        bow[0] = FIRE;
        check(api.redrawPentagramFive(id) == null && !api.selectStrategyCard(id, "L01").success()
            && api.drawPentagramFive(reward) == fresh, "Stale ID after eligibility restored");
        sword = new ElementType[]{ELECTRIC, PHYSICAL};
        check(api.selectStrategyCard(fresh.offerId(), "L06").success()
            && !api.selectStrategyCard(fresh.offerId(), "L06").success()
            && api.getOfferStatus(fresh) == OfferStatus.COMPLETED && api.redrawPentagramFive(fresh.offerId()) == null
            && api.drawPentagramFive(reward) == null, "One claim");
    }

    private void special() {
        StrategyOffer start = generator.openStartingChallengeOffer();
        check(generator.redrawPentagramFive(start.offerId()) == null, "Challenge redraw");
        String id = start.cards().getFirst().id();
        check(start.cards().size() == 5 && generator.selectStartingChallenges(start.offerId(), Set.of(id)).success()
            && generator.getRemainingCount(id) == 0, "Challenge");
        StrategyOffer orb = generator.onMerchantStrategyOrbPickedUp("orb");
        check(generator.redrawPentagramFive(orb.offerId()) == null, "Orb redraw");
        check(orb.cards().stream().map(StrategyCard::id).toList().equals(List.of("M01", "M02", "M03", "M04", "M05"))
            && generator.selectStrategyCard(orb.offerId(), "M01").success()
            && generator.getRemainingCount("M01") == 0, "Orb");
        StrategyOffer pity = draw(SWORD, true);
        check(generator.selectStrategyCard(pity.offerId(), "L05").success()
            && generator.getAcquiredCount("L05") == 1 && generator.getRemainingCount("L05") == 0, "Pair");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
}
