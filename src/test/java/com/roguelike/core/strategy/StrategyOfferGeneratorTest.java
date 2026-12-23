package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.StrategyTestMap;
import com.roguelike.core.dungeon.DungeonMap;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomGraph;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 全部卡牌仅是自检数据，没有正式效果、权重或游戏数值。 */
public final class StrategyOfferGeneratorTest {
    private static final List<String> NORMAL = List.of("u1", "u2", "u3", "u4", "sword", "bow", "fire");
    private static final List<String> MERCHANT = List.of("m5", "m2", "m1", "m4", "m3");
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length == 0 ? "." : args[0]);
        List<RoomGraph> layouts = new ArrayList<>();
        for (int stage = 1; stage <= 3; stage++) {
            layouts.add(RoomGraph.load(root.resolve("src/test/resources/dungeon/preview/stage-" + stage + ".properties")));
        }
        DungeonMap map = StrategyTestMap.withTwoElites(layouts);
        StrategyCatalog catalog = testCatalog();
        InscriptionSelectionTest.run(catalog);
        testRoomRewards(map, catalog);
        testShortPoolAndRetry(map);
        testMerchantAndChallenge(map, catalog);
        testMerchantOrbPickup(map);
        testFailedPreparationAndNewRun(map, catalog);
        testGenerationReentry(map, catalog);
        testGenerationRetry(map, catalog);
        testRandomPools(map, catalog);
        StandardStrategyTest.run(map);
        SynergyTest.run(map, fixtures(), NORMAL, MERCHANT);
        StrategyBatchTest.run(map, fixtures(), NORMAL, MERCHANT);
        System.out.println("PASS: strategy offers, " + checks + " checks (100 seeds included).");
    }

    private static StrategyCard card(String id, StrategyCategory category, WeaponKind weapon, SynergyType synergy) {
        boolean weaponCard = category == StrategyCategory.WEAPON;
        ElementType element = category == StrategyCategory.ATTRIBUTE && synergy == null ? ElementType.FIRE : null;
        return new StrategyCard(id, "TEST " + id, category, 1, "TEST ONLY", element, synergy, weapon,
            weaponCard ? EffectOwner.C : EffectOwner.B, weaponCard ? EffectScope.WEAPON : EffectScope.PLAYER);
    }

    private static List<StrategyCard> fixtures() {
        List<StrategyCard> cards = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            cards.add(card("u" + i, StrategyCategory.UNIVERSAL, null, null));
        }
        cards.add(card("fire", StrategyCategory.ATTRIBUTE, null, null));
        cards.add(card("sword", StrategyCategory.WEAPON, WeaponKind.SWORD, null));
        cards.add(card("bow", StrategyCategory.WEAPON, WeaponKind.BOW, null));
        cards.add(card("pair", StrategyCategory.ATTRIBUTE, null, SynergyType.POISON_FIRE));
        for (int i = 1; i <= 6; i++) {
            cards.add(card("c" + i, StrategyCategory.CHALLENGE, null, null));
        }
        for (int i = 1; i <= 5; i++) {
            cards.add(card("m" + i, StrategyCategory.MERCHANT_ONLY, null, null));
        }
        return cards;
    }

    private static StrategyCatalog testCatalog() {
        List<StrategyCard> cards = fixtures();
        List<String> ids = new ArrayList<>(NORMAL);
        StrategyCatalog catalog = new StrategyCatalog(cards, ids, MERCHANT);
        cards.clear();
        ids.clear();
        check(catalog.getById("fire").elementType() == ElementType.FIRE, "Lost card definition");
        check(catalog.getById("unknown") == null, "Unknown ID");
        check(catalog.findByCategory(StrategyCategory.WEAPON).size() == 2, "Wrong weapon count");
        check(catalog.findSynergy(SynergyType.POISON_FIRE) == catalog.getById("pair"), "Wrong synergy");
        check(catalog.findSynergy(SynergyType.FIRE_ELECTRIC) == null, "Invented synergy card");
        for (SynergyType pair : SynergyType.values()) {
            rejects(IllegalArgumentException.class, () -> card("bad", StrategyCategory.MERCHANT_ONLY, null, pair));
        }
        List<StrategyCard> pool = catalog.candidatesFor(StrategySource.NORMAL, WeaponKind.SWORD);
        check(pool.size() == 6 && pool.contains(catalog.getById("sword")), "Wrong normal pool");
        check(!pool.contains(catalog.getById("bow")) && !pool.contains(catalog.getById("pair")), "Bad filter");
        check(catalog.getById("sword").effectOwner() == EffectOwner.C, "Weapon owner");
        check(catalog.getById("sword").effectScope() == EffectScope.WEAPON, "Weapon scope");
        rejects(UnsupportedOperationException.class, pool::clear);
        rejects(IllegalArgumentException.class, () -> card(" ", StrategyCategory.UNIVERSAL, null, null));
        rejects(IllegalArgumentException.class, () -> new StrategyCatalog(List.of(catalog.getById("u1"),
            card("u1", StrategyCategory.CHALLENGE, null, null)), List.of(), List.of()));
        rejects(IllegalArgumentException.class, () -> new StrategyCatalog(List.of(catalog.getById("pair"),
            card("pair2", StrategyCategory.ATTRIBUTE, null, SynergyType.POISON_FIRE)), List.of(), List.of()));
        for (List<String> bad : List.of(List.of("missing"), List.of("u1", "u1"), List.of("m1"), List.of("pair"))) {
            rejects(IllegalArgumentException.class, () -> new StrategyCatalog(fixtures(), bad, MERCHANT));
        }
        rejects(IllegalArgumentException.class, () -> new StrategyCatalog(fixtures(), NORMAL, List.of("m1")));
        rejects(IllegalArgumentException.class, () -> new StrategyCatalog(fixtures(), NORMAL, List.of("u1", "m1", "m2", "m3", "m4")));
        return catalog;
    }

    private static void testRoomRewards(DungeonMap map, StrategyCatalog catalog) {
        DungeonRuntime dungeon = new DungeonRuntime(map);
        WeaponKind[] current = {WeaponKind.SWORD};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, dungeon, () -> current[0],
            id -> false, new Random(7), (kind, slot) -> null,
            new TestStrategyModule(EffectOwner.B), new TestStrategyModule(EffectOwner.C), () -> {});
        RoomRef first = new RoomRef(1, 1);
        RoomRef elite = new RoomRef(1, 2);
        check(generator.drawPentagramFive(null) == null && generator.drawPentagramFive("made-up") == null, "Bad ID");
        check(dungeon.onRoomCleared(first).success() && dungeon.claimRoomReward(first, () -> true).success(), "Entry");
        check(generator.registerCurrentEliteReward() == null, "COMBAT must not grant a pentagram");
        check(dungeon.enterRoom(elite).success() && generator.registerCurrentEliteReward() == null, "Uncleared elite");
        check(dungeon.onRoomCleared(elite).success(), "Clear elite");
        check(!dungeon.claimRoomReward(elite, () -> false).success(), "Simulated failed payout");
        check(generator.registerCurrentEliteReward() == null, "Failed payout created a reward");
        check(dungeon.claimRoomReward(elite, () -> true).success(), "Grant elite reward");
        String reward = generator.registerCurrentEliteReward();
        check(reward != null && reward.equals(generator.registerCurrentEliteReward()), "Duplicate registration");
        StrategyOffer offer = generator.drawPentagramFive(reward);
        verify(offer, StrategySource.NORMAL, WeaponKind.SWORD);
        check(offer.rewardId().equals(reward), "Wrong reward");
        current[0] = WeaponKind.BOW;
        check(dungeon.enterRoom(first).success() && dungeon.enterRoom(elite).success(), "Return to elite");
        check(generator.drawPentagramFive(generator.registerCurrentEliteReward()) == offer, "Rerolled on return");
        check(offer.targetWeapon() == WeaponKind.SWORD, "Weapon changed");
        String cardId = offer.cards().get(0).id();
        check(!generator.selectStrategyCard("bad ID", cardId).success(), "Accepted stale offer");
        check(generator.selectStrategyCard(offer.offerId(), cardId).success()
            && !generator.selectStrategyCard(offer.offerId(), cardId).success(), "Completed twice");
        check(generator.drawPentagramFive(generator.registerCurrentEliteReward()) == null, "Reopened completed normal");
        check(dungeon.enterRoom(first).success() && dungeon.enterRoom(new RoomRef(1, 4)).success(), "Second elite");
        RoomRef other = dungeon.getCurrentRoomRef();
        check(dungeon.onRoomCleared(other).success() && dungeon.claimRoomReward(other, () -> true).success(), "Grant second");
        StrategyOffer next = generator.drawPentagramFive(generator.registerCurrentEliteReward());
        verify(next, StrategySource.NORMAL, WeaponKind.BOW);
        check(!next.offerId().equals(offer.offerId()) && !next.rewardId().equals(reward), "Rewards collided");
    }

    private static void testShortPoolAndRetry(DungeonMap map) {
        DungeonRuntime dungeon = new DungeonRuntime(map);
        StrategyCatalog catalog = new StrategyCatalog(fixtures(), NORMAL.subList(0, 5), List.of());
        WeaponKind[] current = {WeaponKind.BOW};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, dungeon, () -> current[0],
            id -> true, new Random(3));
        check(generator.onMerchantStrategyOrbPickedUp("boss") == null, "Missing fixed pool must fail");
        String id = firstReward(dungeon, generator);
        check(generator.drawPentagramFive(id) == null, "Four compatible cards must not fill five slots");
        current[0] = WeaponKind.SWORD;
        StrategyOffer offer = generator.drawPentagramFive(id);
        verify(offer, StrategySource.NORMAL, WeaponKind.SWORD);
        check(offer.cards().contains(catalog.getById("sword")), "Retry lost the sword card");
        List<StrategyCard> copy = new ArrayList<>(offer.cards());
        StrategyOffer snapshot = new StrategyOffer("id", "reward", offer.source(), current[0], copy, OfferStatus.OFFERED, null);
        copy.set(0, copy.get(1));
        check(snapshot.cards().equals(offer.cards()), "Mutable input leaked into snapshot");
        rejects(IllegalArgumentException.class, () ->
            new StrategyOffer("id", "reward", offer.source(), current[0], copy, OfferStatus.OFFERED, null));
    }

    private static void testMerchantAndChallenge(DungeonMap map, StrategyCatalog catalog) {
        Set<String> available = new HashSet<>();
        WeaponKind[] current = {WeaponKind.BOW};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, new DungeonRuntime(map),
            () -> current[0], available::contains, new Random(5), (kind, slot) -> null,
            new TestStrategyModule(EffectOwner.B), new TestStrategyModule(EffectOwner.C), () -> {});
        check(generator.onMerchantStrategyOrbPickedUp(null) == null && generator.onMerchantStrategyOrbPickedUp(" ") == null,
            "Empty encounter ID");
        check(generator.onMerchantStrategyOrbPickedUp("starting") == null, "Unknown encounter granted cards");
        StrategyOffer challenge = generator.openStartingChallengeOffer();
        verify(challenge, StrategySource.STARTING_CHALLENGE, WeaponKind.BOW);
        available.add("starting");
        StrategyOffer merchant = generator.onMerchantStrategyOrbPickedUp("starting");
        verify(merchant, StrategySource.MERCHANT_ONLY, WeaponKind.BOW);
        check(merchant.cards().stream().map(StrategyCard::id).toList().equals(MERCHANT), "Wrong fixed order");
        check(generator.drawPentagramFive(merchant.rewardId()) == null
            && generator.drawPentagramFive(challenge.rewardId()) == null, "Cross-source reuse");
        available.clear();
        current[0] = WeaponKind.SWORD;
        check(generator.onMerchantStrategyOrbPickedUp("starting") == merchant, "Lost offer after pickup");
        check(generator.openStartingChallengeOffer() == challenge, "Rerolled challenges");
        // 单选入口不能完成或消耗挑战候选。
        check(!generator.selectStrategyCard(challenge.offerId(), challenge.cards().get(0).id()).success()
            && generator.openStartingChallengeOffer() == challenge, "Single choice consumed challenges");
        available.add("starting");
        check(generator.selectStrategyCard(merchant.offerId(), merchant.cards().get(0).id()).success()
            && generator.onMerchantStrategyOrbPickedUp("starting") == null,
            "Merchant reward reissued");
        available.add("second");
        StrategyOffer other = generator.onMerchantStrategyOrbPickedUp("second");
        check(!other.offerId().equals(merchant.offerId()) && other.cards().equals(merchant.cards()), "Merchant order changed");
    }

    private static void testMerchantOrbPickup(DungeonMap map) {
        // 仅本用例限制一张测试卡，模拟首次不足五张、随后恢复可用的情况。
        List<StrategyCard> cards = fixtures();
        cards.removeIf(card -> card.id().equals("m1"));
        cards.add(card("m1", StrategyCategory.MERCHANT_ONLY, WeaponKind.SWORD, null));
        StrategyCatalog catalog = new StrategyCatalog(cards, NORMAL, MERCHANT);
        Set<String> available = new HashSet<>(Set.of("orb"));
        WeaponKind[] current = {WeaponKind.BOW};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, new DungeonRuntime(map),
            () -> current[0], available::contains, new Random(9), (kind, slot) -> null,
            new TestStrategyModule(EffectOwner.B), new TestStrategyModule(EffectOwner.C), () -> {});

        check(generator.onMerchantStrategyOrbPickedUp("unknown") == null, "Invalid encounter created offer");
        check(generator.onMerchantStrategyOrbPickedUp("orb") == null, "Incomplete merchant pool was accepted");
        current[0] = WeaponKind.SWORD;
        StrategyOffer offer = generator.onMerchantStrategyOrbPickedUp("orb");
        verify(offer, StrategySource.MERCHANT_ONLY, WeaponKind.SWORD);
        check(offer.cards().stream().map(StrategyCard::id).toList().equals(MERCHANT), "Fixed order changed");
        check(generator.onMerchantStrategyOrbPickedUp("orb") == offer, "Duplicate before pickup confirmation");

        // 模拟 A 确认拾取后移除实体，界面重开仍使用同一候选。
        available.remove("orb");
        current[0] = WeaponKind.BOW;
        check(generator.onMerchantStrategyOrbPickedUp("orb") == offer, "Lost offer after pickup confirmation");
        String cardId = offer.cards().get(0).id();
        check(generator.selectStrategyCard(offer.offerId(), cardId).success(), "First completion failed");
        available.add("orb");
        current[0] = WeaponKind.SWORD;
        check(!generator.selectStrategyCard(offer.offerId(), cardId).success(), "Completed the same reward twice");
        check(generator.onMerchantStrategyOrbPickedUp("orb") == null, "Completed encounter issued another offer");
    }

    private static void testFailedPreparationAndNewRun(DungeonMap map, StrategyCatalog catalog) {
        DungeonRuntime first = new DungeonRuntime(map);
        int[] reads = {0};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, first, () -> {
            if (++reads[0] == 1) {
                throw new IllegalStateException("Test weapon lookup failure");
            }
            return WeaponKind.SWORD;
        }, "boss"::equals, new Random(8));
        rejects(IllegalStateException.class, () -> generator.onMerchantStrategyOrbPickedUp("boss"));
        StrategyOffer retry = generator.onMerchantStrategyOrbPickedUp("boss");
        verify(retry, StrategySource.MERCHANT_ONLY, WeaponKind.SWORD);
        check(generator.onMerchantStrategyOrbPickedUp("boss") == retry && reads[0] == 2, "Repeated weapon lookup");
        String oldReward = firstReward(first, generator);
        StrategyOffer oldOffer = generator.drawPentagramFive(oldReward);

        DungeonRuntime second = new DungeonRuntime(map);
        StrategyOfferGenerator nextRun = new StrategyOfferGenerator(catalog, second, () -> WeaponKind.SWORD,
            id -> false, new Random(8), (kind, slot) -> null,
            new TestStrategyModule(EffectOwner.B), new TestStrategyModule(EffectOwner.C), () -> {});
        String newReward = firstReward(second, nextRun);
        check(!oldReward.equals(newReward) && nextRun.drawPentagramFive(oldReward) == null, "Stale room reward");
        check(nextRun.drawPentagramFive(newReward) != null
            && !nextRun.selectStrategyCard(oldOffer.offerId(), oldOffer.cards().get(0).id()).success(), "Stale offer");
        check(nextRun.onMerchantStrategyOrbPickedUp("boss") == null, "Merchant reward survived restart");
    }

    private static String firstReward(DungeonRuntime dungeon, StrategyOfferGenerator generator) {
        RoomRef elite = new RoomRef(1, 2);
        check(dungeon.onRoomCleared(dungeon.getCurrentRoomRef()).success() && dungeon.enterRoom(elite).success()
            && dungeon.onRoomCleared(elite).success() && dungeon.claimRoomReward(elite, () -> true).success(), "Test elite");
        return generator.registerCurrentEliteReward();
    }

    private static void testGenerationReentry(DungeonMap map, StrategyCatalog catalog) {
        // 让外部查询在首次调用时再次请求相同奖励。按编号保护不能阻塞其他奖励。
        class Queries {
            Runnable weapon = () -> {};
            Runnable inscription = () -> {};
            Runnable merchant = () -> {};
            int commits;
        }
        Queries queries = new Queries();
        TestStrategyModule b = new TestStrategyModule(EffectOwner.B);
        b.onApply = () -> queries.commits++;
        DungeonRuntime dungeon = new DungeonRuntime(map);
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, dungeon,
            () -> { queries.weapon.run(); return WeaponKind.SWORD; },
            id -> { queries.merchant.run(); return true; }, new Random(11),
            (kind, slot) -> { queries.inscription.run(); return null; },
            b, new TestStrategyModule(EffectOwner.C), () -> {});
        String reward = firstReward(dungeon, generator);
        queries.weapon = () -> {
            queries.weapon = () -> {};
            check(generator.drawPentagramFive(reward) == null, "Nested normal draw from weapon lookup");
            check(generator.onMerchantStrategyOrbPickedUp("other") != null, "Unrelated reward blocked");
        };
        queries.inscription = () -> {
            queries.inscription = () -> {};
            check(generator.drawPentagramFive(reward) == null, "Nested normal draw from inscription lookup");
        };
        StrategyOffer normal = generator.drawPentagramFive(reward);
        check(normal != null && generator.drawPentagramFive(reward) == normal, "Lost normal offer");
        String cardId = normal.cards().get(0).id();
        check(generator.selectStrategyCard(normal.offerId(), cardId).success()
            && !generator.selectStrategyCard(normal.offerId(), cardId).success()
            && queries.commits == 1 && generator.drawPentagramFive(reward) == null, "Normal reward repeated");

        queries.weapon = () -> {
            queries.weapon = () -> {};
            check(generator.openStartingChallengeOffer() == null, "Nested starting challenge");
        };
        StrategyOffer start = generator.openStartingChallengeOffer();
        check(start != null && generator.openStartingChallengeOffer() == start, "Lost starting offer");

        queries.merchant = () -> {
            queries.merchant = () -> {};
            check(generator.onMerchantStrategyOrbPickedUp("orb") == null, "Nested merchant eligibility check");
        };
        queries.weapon = () -> {
            queries.weapon = () -> {};
            check(generator.onMerchantStrategyOrbPickedUp("orb") == null, "Nested merchant weapon lookup");
        };
        StrategyOffer orb = generator.onMerchantStrategyOrbPickedUp("orb");
        check(orb != null && generator.onMerchantStrategyOrbPickedUp("orb") == orb, "Lost merchant offer");
        check(generator.selectStrategyCard(orb.offerId(), orb.cards().get(0).id()).success()
            && queries.commits == 2 && generator.onMerchantStrategyOrbPickedUp("orb") == null, "Orb repeated");
    }

    private static void testGenerationRetry(DungeonMap map, StrategyCatalog catalog) {
        DungeonRuntime dungeon = new DungeonRuntime(map);
        boolean[] fail = {false};
        StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, dungeon, () -> WeaponKind.SWORD,
            id -> {
                if (fail[0]) throw new IllegalStateException("Test eligibility failure");
                return true;
            }, new Random(12), (kind, slot) -> {
                if (fail[0]) throw new IllegalStateException("Test inscription failure");
                return null;
            },
            new TestStrategyModule(EffectOwner.B), new TestStrategyModule(EffectOwner.C), () -> {});
        String reward = firstReward(dungeon, generator);
        fail[0] = true;
        rejects(IllegalStateException.class, () -> generator.drawPentagramFive(reward));
        rejects(IllegalStateException.class, () -> generator.onMerchantStrategyOrbPickedUp("orb"));
        fail[0] = false;
        check(generator.drawPentagramFive(reward) != null, "Normal reward lost after exception");
        check(generator.onMerchantStrategyOrbPickedUp("orb") != null, "Orb lost after exception");

        int[] reads = {0};
        StrategyOfferGenerator starting = new StrategyOfferGenerator(catalog, new DungeonRuntime(map), () -> {
            if (++reads[0] == 1) throw new IllegalStateException("Test weapon failure");
            return WeaponKind.BOW;
        }, id -> false, new Random(13));
        rejects(IllegalStateException.class, starting::openStartingChallengeOffer);
        check(starting.openStartingChallengeOffer() != null && reads[0] == 2, "Starting offer lost after exception");
    }

    private static void testRandomPools(DungeonMap map, StrategyCatalog catalog) {
        Set<List<StrategyCard>> draws = new HashSet<>();
        for (int seed = 0; seed < 100; seed++) {
            DungeonRuntime dungeon = new DungeonRuntime(map);
            StrategyOfferGenerator generator = new StrategyOfferGenerator(catalog, dungeon, () -> WeaponKind.BOW,
                "boss"::equals, new Random(seed));
            String id = firstReward(dungeon, generator);
            StrategyOffer normal = generator.drawPentagramFive(id);
            verify(normal, StrategySource.NORMAL, WeaponKind.BOW);
            draws.add(normal.cards());
            check(normal.cards().stream().allMatch(card -> NORMAL.contains(card.id())), "Non-normal card");
            StrategyOffer challenge = generator.openStartingChallengeOffer();
            verify(challenge, StrategySource.STARTING_CHALLENGE, WeaponKind.BOW);
            check(challenge.cards().stream().allMatch(card -> card.category() == StrategyCategory.CHALLENGE), "Not challenge");
            StrategyOffer merchant = generator.onMerchantStrategyOrbPickedUp("boss");
            verify(merchant, StrategySource.MERCHANT_ONLY, WeaponKind.BOW);
            check(merchant.cards().stream().map(StrategyCard::id).toList().equals(MERCHANT), "Merchant pool shuffled");
            check(generator.drawPentagramFive(id) == normal && generator.openStartingChallengeOffer() == challenge
                && generator.onMerchantStrategyOrbPickedUp("boss") == merchant, "Reopened with different cards");
        }
        check(draws.size() > 1, "Ordinary cards never shuffled");
    }

    private static void verify(StrategyOffer offer, StrategySource source, WeaponKind target) {
        check(offer != null && offer.source() == source && offer.status() == OfferStatus.OFFERED, "Wrong offer");
        check(offer.targetWeapon() == target && offer.guaranteedSynergy() == null, "Wrong context");
        check(offer.cards().size() == 5 && offer.cards().stream().map(StrategyCard::id).distinct().count() == 5, "Five unique IDs");
        check(offer.cards().stream().allMatch(card -> card.supports(target) && card.synergyType() == null), "Unqualified card");
        rejects(UnsupportedOperationException.class, () -> offer.cards().clear());
    }

    private static void rejects(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            check(type.isInstance(failure), "Unexpected failure: " + failure);
            return;
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
        checks++;
    }
}
