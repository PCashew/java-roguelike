package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.DungeonService;
import com.roguelike.core.dungeon.RoomEventType;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.strategy.InscriptionSelection.Phase;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

import static com.roguelike.core.common.ElementType.*;
import static com.roguelike.core.common.SynergyType.POISON_FIRE;
import static com.roguelike.core.weapon.WeaponKind.*;

final class InscriptionSelectionTest {
    private static int checks;
    private static final RoomRef ELITE = new RoomRef(1, 6);
    private final DungeonService map = new DungeonService("route-a", 750);
    private final Weapons weapons = new Weapons();
    private final TestStrategyModule b = new TestStrategyModule(EffectOwner.B);
    private final StrategyOfferGenerator generator;
    private final IStrategyService api;
    private final InscriptionSelection flow;
    private WeaponKind current = SWORD;
    private int refreshes;
    private int gold;

    private static final class Weapons implements InscriptionSelection.Slots {
        private final ElementType[][] values = new ElementType[2][2];
        private Consumer<WeaponKind> changed;
        private boolean reject;
        private int writes;
        private RuntimeException lostResponse;

        public ElementType getInscription(WeaponKind kind, int slot) {
            return values[kind.ordinal()][slot];
        }

        public boolean equipInscription(WeaponKind kind, int slot, ElementType element) {
            if (reject || getInscription(kind, 1 - slot) == element) return false;
            values[kind.ordinal()][slot] = element;
            writes++;
            changed.accept(kind);
            if (lostResponse != null) throw lostResponse;
            return true;
        }
    }

    private InscriptionSelectionTest(StrategyCatalog catalog) {
        map.initAct(1);
        b.onRefresh = () -> refreshes++;
        generator = new StrategyOfferGenerator(catalog, map.runtime(), () -> current, "orb"::equals,
            new Random(1), weapons, b, new TestStrategyModule(EffectOwner.C), b::rebuildBakedStats);
        api = generator;
        flow = generator.inscriptions();
        weapons.changed = api::onInscriptionsChanged;
        map.bindRewards(amount -> gold += amount, generator);
    }

    static void run(StrategyCatalog catalog) {
        for (int slotNumber = 1; slotNumber <= 4; slotNumber++) {
            new InscriptionSelectionTest(catalog).testFailure(slotNumber, false);
            new InscriptionSelectionTest(catalog).testFailure(slotNumber, true);
        }
        var first = new InscriptionSelectionTest(catalog);
        first.play(false);
        new InscriptionSelectionTest(catalog).differentPrimaries();
        var next = new InscriptionSelectionTest(catalog);
        check(next.api.getOwnedSynergies().isEmpty() && first.api.getOwnedSynergies().contains(POISON_FIRE));
        next.play(true);
        check(first.flow.completedSlots() == 4 && first.weapons.writes == 4);
        System.out.println("PASS: inscription selection, " + checks + " checks.");
    }

    private void rejectEarlyClear() {
        RoomRef entry = map.runtime().getCurrentRoomRef();
        int before = gold;
        Phase step = flow.phase();
        Set<ElementType> options = flow.choices();
        check(!map.onRoomCleared(entry).success());
        check(!map.runtime().onRoomCleared(entry).success());
        check(!map.runtime().getState(entry).completed() && !map.runtime().getState(entry).rewardGranted());
        check(before == gold && map.isDoorsLocked());
        check(step == flow.phase() && options.equals(flow.choices()));
    }

    // 分别在四个槽位模拟 B 刷新失败和 C 已写入但丢失响应。
    private void testFailure(int number, boolean lostResponse) {
        int slot = number <= 2 ? 0 : 1;
        WeaponKind kind = number % 2 == 1 ? SWORD : BOW;
        ElementType element = slot == 0 ? POISON : FIRE;
        StrategyOffer cached = null;
        if (slot == 1) {
            start(true);
            for (int id : new int[]{1, 2, 4, 6}) visit(1, id);
            cached = api.drawPentagramFive(map.getSnapshot().pendingEliteRewards().get(ELITE));
            check(cached != null && map.useFinalPortal(ELITE).success());
        }
        if (kind == BOW) check(flow.select(SWORD, slot, element).success());

        var cause = new IllegalStateException(lostResponse ? "equip" : "refresh");
        if (lostResponse) weapons.lostResponse = cause;
        else b.onRefresh = () -> { throw cause; };
        try {
            flow.select(kind, slot, element);
            throw new AssertionError("Missing inscription failure");
        } catch (IllegalStateException error) {
            check(error == cause && flow.failure() == cause);
        }
        check(flow.phase() == Phase.FAILED && !flow.readyForBattle() && flow.choices().isEmpty());
        check(weapons.getInscription(kind, slot) == element);
        check(flow.completedSlots() == (lostResponse ? number - 1 : number));
        check(!flow.select(kind, slot, element).success() && weapons.writes == number);
        check(!flow.select(BOW, slot, element).success() && weapons.writes == number);
        check(api.openStartingChallengeOffer() == null);
        rejectEarlyClear();
        if (cached != null) {
            try {
                api.selectStrategyCard(cached.offerId(), cached.cards().getFirst().id());
                throw new AssertionError("Selection after fatal failure");
            } catch (IllegalStateException error) {
                check(error.getCause() == cause);
            }
            check(map.getSnapshot().pendingEliteRewards().containsKey(ELITE));
        }
    }

    private void differentPrimaries() {
        check(flow.select(SWORD, 0, ELECTRIC).success());
        check(flow.select(BOW, 0, PHYSICAL).success());
        StrategyOffer offer = api.openStartingChallengeOffer();
        check(api.selectStartingChallenges(offer.offerId(), Set.of()).success());
        for (int id : new int[]{1, 2, 4, 6}) visit(1, id);
        check(map.useFinalPortal(ELITE).success());
        check(flow.choices().equals(Set.of(POISON, FIRE, PHYSICAL)));
        check(flow.select(SWORD, 1, PHYSICAL).success());
        check(flow.choices().equals(Set.of(POISON, FIRE, ELECTRIC)));
        check(flow.select(BOW, 1, ELECTRIC).success());
        check(api.getPendingSynergy(SWORD) == api.getPendingSynergy(BOW) && api.getPendingSynergy(BOW) != null);
    }

    private void start(boolean skip) {
        rejectEarlyClear();
        check(!flow.readyForBattle() && flow.phase() == Phase.SWORD_PRIMARY && flow.completedSlots() == 0);
        check(api.openStartingChallengeOffer() == null && !api.selectStartingChallenges("early", Set.of()).success());
        check(flow.choices().equals(Set.of(POISON, FIRE, ELECTRIC, PHYSICAL)));
        check(!flow.select(BOW, 0, POISON).success() && !flow.select(SWORD, 1, POISON).success());
        check(!flow.select(null, 0, FIRE).success() && !flow.select(SWORD, 0, null).success());
        check(!flow.select(SWORD, -1, FIRE).success() && !flow.select(SWORD, 2, FIRE).success());
        check(flow.select(SWORD, 0, POISON).success());
        check(flow.phase() == Phase.BOW_PRIMARY && flow.choices().size() == 4 && flow.choices().size() == 4);
        check(!flow.select(SWORD, 0, FIRE).success() && api.openStartingChallengeOffer() == null);
        rejectEarlyClear();
        weapons.reject = true;
        check(!flow.select(BOW, 0, POISON).success() && flow.completedSlots() == 1);
        check(weapons.writes == 1 && refreshes == 1 && weapons.getInscription(SWORD, 0) == POISON);
        weapons.reject = false;
        check(flow.select(BOW, 0, POISON).success() && refreshes == 2);
        check(!flow.readyForBattle() && flow.phase() == Phase.CHALLENGE && flow.choices().isEmpty());
        rejectEarlyClear();
        StrategyOffer start = api.openStartingChallengeOffer();
        check(start != null && !api.selectStartingChallenges(start.offerId(), Set.of("unknown")).success());
        check(!flow.readyForBattle() && !flow.select(SWORD, 1, FIRE).success());
        rejectEarlyClear();
        Set<String> picks = skip ? Set.of() : Set.of(start.cards().getFirst().id());
        check(api.selectStartingChallenges(start.offerId(), picks).success());
        check(flow.readyForBattle() && !api.selectStartingChallenges(start.offerId(), picks).success());
        check(refreshes == (skip ? 2 : 3) && api.openStartingChallengeOffer() == null);
        check(!map.useFinalPortal(ELITE).success() && !flow.select(SWORD, 1, FIRE).success());
    }

    private void visit(int stage, int id) {
        RoomRef room = new RoomRef(stage, id);
        if (id != 1) check(map.enterRoom(room).success());
        switch (map.runtime().getCurrentRoom().type()) {
            case COMBAT, ELITE, BOSS -> check(map.onRoomCleared(room).success());
            default -> {
                RoomEventType type = RoomEventType.valueOf(map.runtime().getCurrentRoom().type().name());
                check(map.onRoomEventOpened(room, type).success());
                check(map.onRoomEventCompleted(room, type).success());
            }
        }
    }

    private void play(boolean openEarly) {
        start(openEarly);
        for (int id : new int[]{1, 2, 4, 6}) visit(1, id);
        String reward = map.getSnapshot().pendingEliteRewards().get(ELITE);
        check(reward != null && map.isPortalOpen() && flow.choices().isEmpty());
        check(!map.useFinalPortal(new RoomRef(1, 4)).success() && !flow.select(SWORD, 1, FIRE).success());
        StrategyOffer early = openEarly ? api.drawPentagramFive(reward) : null;
        if (openEarly) check(early != null && early.guaranteedSynergy() == null);
        check(map.useFinalPortal(ELITE).success() && !map.useFinalPortal(ELITE).success());
        check(flow.phase() == Phase.SWORD_SECONDARY && !flow.readyForBattle());
        check(flow.choices().equals(Set.of(FIRE, ELECTRIC, PHYSICAL)));
        check(!flow.select(SWORD, 1, POISON).success() && !flow.select(BOW, 1, FIRE).success());
        rejectEarlyClear();
        current = BOW;
        StrategyOffer orb = generator.onMerchantStrategyOrbPickedUp("orb");
        check(orb != null && orb.source() == StrategySource.MERCHANT_ONLY);
        check(api.drawPentagramFive(reward) == early);
        check(reward.equals(map.getSnapshot().pendingEliteRewards().get(ELITE)));
        int before = refreshes;
        check(flow.select(SWORD, 1, FIRE).success() && !flow.readyForBattle());
        check(flow.phase() == Phase.BOW_SECONDARY && flow.choices().equals(Set.of(FIRE, ELECTRIC, PHYSICAL)));
        rejectEarlyClear();
        check(api.drawPentagramFive(reward) == early);
        current = SWORD;
        weapons.reject = true;
        check(!flow.select(BOW, 1, FIRE).success() && !flow.select(SWORD, 1, ELECTRIC).success());
        check(weapons.writes == 3 && refreshes == before + 1 && api.getPendingSynergy(SWORD) == POISON_FIRE);
        weapons.reject = false;
        check(!flow.select(BOW, 1, POISON).success() && flow.select(BOW, 1, FIRE).success());
        check(flow.readyForBattle() && flow.completedSlots() == 4 && refreshes == before + 2);
        check(!flow.select(BOW, 1, FIRE).success() && weapons.writes == 4);
        check(api.getPendingSynergy(BOW) == POISON_FIRE && api.getActiveSynergy(SWORD) == null);
        check(reward.equals(map.getSnapshot().pendingEliteRewards().get(ELITE)));
        check(gold == 50);
        if (openEarly) current = BOW;
        StrategyOffer offer = api.drawPentagramFive(reward);
        if (openEarly) {
            check(offer == early && offer.targetWeapon() == SWORD && offer.guaranteedSynergy() == null);
        } else {
            check(offer.guaranteedSynergy() == POISON_FIRE && offer.cards().getFirst().synergyType() == POISON_FIRE);
        }
        check(api.selectStrategyCard(offer.offerId(), offer.cards().getFirst().id()).success());
        check(!map.getSnapshot().pendingEliteRewards().containsKey(ELITE));
        for (WeaponKind kind : WeaponKind.values()) {
            check(api.getActiveSynergy(kind) == (openEarly ? null : POISON_FIRE));
            check(api.getPendingSynergy(kind) == (openEarly ? POISON_FIRE : null));
        }
        for (int id : new int[]{1, 2, 4, 6}) visit(2, id);
        check(gold == 50 + 3 * 29);
        check(map.useFinalPortal(new RoomRef(2, 6)).success());
        check(flow.readyForBattle() && flow.choices().isEmpty() && !flow.select(SWORD, 1, FIRE).success());
        check(weapons.writes == 4);
    }

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Inscription check " + (checks + 1));
        checks++;
    }
}
