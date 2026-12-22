package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.RoomState;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.shop.MerchantCatalog.StrategySale;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** 每局一个实例，管理候选、联动资格和选择提交。实际效果由 B/C 的批次执行。 */
public final class StrategyOfferGenerator {
    private final StrategyCatalog catalog;
    private final DungeonRuntime dungeon;
    private final Supplier<WeaponKind> currentWeapon;
    private final Predicate<String> merchantRewardAvailable;
    private final Random random;
    private SynergyState synergies;
    private final StrategyBatchPreparer prepareB;
    private final StrategyBatchPreparer prepareC;
    private final Runnable rebuildBakedStats;
    private final Map<String, List<StrategyApplication>> selections = new HashMap<>();
    private boolean rollbackFailed;
    private boolean selecting;
    private final Map<RoomRef, String> eliteRewards = new HashMap<>();
    private final Map<String, StrategyOffer> offers = new HashMap<>();
    private final Set<String> generatingRewards = new HashSet<>();

    public StrategyOfferGenerator(StrategyCatalog catalog, DungeonRuntime dungeon,
                                  Supplier<WeaponKind> currentWeapon,
                                  Predicate<String> merchantRewardAvailable, Random random) {
        // 兼容第一部分的候选预览。未接入提交方时仅允许跳过开局挑战。
        this(catalog, dungeon, currentWeapon, merchantRewardAvailable, random,
            (kind, slot) -> null, StrategyOfferGenerator::unavailable, StrategyOfferGenerator::unavailable,
            () -> { throw new IllegalStateException("No panel connected"); });
    }

    private static StrategyPreparation unavailable(List<StrategyApplication> cards) {
        return new StrategyPreparation(false, "No batch preparer connected", null);
    }

    /** 注入 C 的刻印查询、B/C 的批次准备方法和 B 的最终面板刷新方法。 */
    public StrategyOfferGenerator(StrategyCatalog catalog, DungeonRuntime dungeon,
                                  Supplier<WeaponKind> currentWeapon,
                                  Predicate<String> merchantRewardAvailable, Random random,
                                  BiFunction<WeaponKind, Integer, ElementType> inscription,
                                  StrategyBatchPreparer prepareB, StrategyBatchPreparer prepareC,
                                  Runnable rebuildBakedStats) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.dungeon = Objects.requireNonNull(dungeon, "dungeon");
        this.currentWeapon = Objects.requireNonNull(currentWeapon, "currentWeapon");
        this.merchantRewardAvailable = Objects.requireNonNull(merchantRewardAvailable, "merchantRewardAvailable");
        this.random = Objects.requireNonNull(random, "random");
        this.prepareB = Objects.requireNonNull(prepareB, "prepareB");
        this.prepareC = Objects.requireNonNull(prepareC, "prepareC");
        this.rebuildBakedStats = Objects.requireNonNull(rebuildBakedStats, "rebuildBakedStats");
        this.synergies = new SynergyState(inscription);
    }

    public Set<SynergyType> getOwnedSynergies() {
        return synergies.owned();
    }

    public SynergyType getPendingSynergy(WeaponKind kind) {
        synergies.sync(kind);
        return synergies.pending(kind);
    }

    public SynergyType getActiveSynergy(WeaponKind kind) {
        return synergies.active(kind);
    }

    /** 可作为 Consumer<WeaponKind> 交给 C。通知只同步指定武器，不改动已打开的候选。 */
    public void onInscriptionsChanged(WeaponKind kind) {
        synergies.sync(kind);
    }

    private void checkRollbackState() {
        if (rollbackFailed) {
            throw new IllegalStateException("Previous rollback failed; stop this run");
        }
    }

    public void requireSameRun(DungeonRuntime run) {
        if (run != dungeon) throw new IllegalArgumentException("Different dungeon run");
    }

    /** 清场前只检查登记通道，房间完成和金币到账仍在实际登记时核验。 */
    public boolean canRegisterEliteReward() {
        checkRollbackState();
        return !selecting && dungeon.rewardFailure() == null;
    }

    /** 正常重复登记返回原编号。提交及回滚期间拒绝登记，不写入奖励表。 */
    public String registerCurrentEliteReward() {
        if (!canRegisterEliteReward()) {
            return null;
        }
        RoomRef room = dungeon.getCurrentRoomRef();
        RoomState state = dungeon.getState(room);
        if (dungeon.getCurrentRoom().type() != RoomType.ELITE || !state.completed() || !state.rewardGranted()) {
            return null;
        }
        return eliteRewards.computeIfAbsent(room, key -> "elite/" + UUID.randomUUID());
    }

    /** 只读查询，不打开候选，也不为其他局返回奖励。 */
    public Map<RoomRef, String> pendingEliteRewards(DungeonRuntime run) {
        requireSameRun(run);
        Map<RoomRef, String> pending = new HashMap<>();
        eliteRewards.forEach((room, id) -> {
            StrategyOffer offer = offers.get(id);
            if (offer == null || offer.status() == OfferStatus.OFFERED) pending.put(room, id);
        });
        return Map.copyOf(pending);
    }

    public StrategyOffer drawPentagramFive(String rewardId) {
        if (!eliteRewards.containsValue(rewardId)) {
            return null;
        }
        return open(rewardId, StrategySource.NORMAL);
    }

    public StrategyOffer openStartingChallengeOffer() {
        return open("starting", StrategySource.STARTING_CHALLENGE);
    }

    /**
     * A 检查拾取条件后调用。仅返回候选，不确认拾取或删除实体。
     * 返回 null 或抛出异常时，A 保留策略球以便重试。
     */
    public StrategyOffer onMerchantStrategyOrbPickedUp(String encounterId) {
        return prepareMerchantStrategyOffer(encounterId);
    }

    /** 仅首次准备时检查 D 的行商战奖励资格。A 确认拾取后仍能重开原候选。 */
    private StrategyOffer prepareMerchantStrategyOffer(String encounterId) {
        if (encounterId == null || encounterId.isBlank()) {
            return null;
        }
        return open(encounterId, StrategySource.MERCHANT_ONLY);
    }

    private StrategyOffer open(String id, StrategySource source) {
        String rewardId = source == StrategySource.MERCHANT_ONLY ? "merchant/" + id : id;
        checkRollbackState();
        StrategyOffer previous = offers.get(rewardId);
        if (previous != null) {
            return previous.status() == OfferStatus.OFFERED ? previous : null;
        }

        // 必须在任何外部查询前登记。嵌套调用不能移除外层的保护。
        if (selecting || !generatingRewards.add(rewardId)) {
            return null;
        }
        try {
            if (source == StrategySource.MERCHANT_ONLY && !merchantRewardAvailable.test(id)) {
                return null;
            }
            return generate(rewardId, source);
        } finally {
            generatingRewards.remove(rewardId);
        }
    }

    private StrategyOffer generate(String rewardId, StrategySource source) {
        WeaponKind target = currentWeapon.get();
        List<StrategyCard> pool = new ArrayList<>(catalog.candidatesFor(source, target));
        SynergyType guarantee = null;
        StrategyCard first = null;
        if (source == StrategySource.NORMAL) {
            guarantee = getPendingSynergy(target);
            if (guarantee != null) {
                first = catalog.findSynergy(guarantee);
                if (first == null || !first.supports(target)) {
                    return null; // 缺少对应联动时保留资格，不能退化成普通五张。
                }
            }
        }
        int required = first == null ? StrategyOffer.SIZE : StrategyOffer.SIZE - 1;
        if (pool.size() < required) {
            return null; // 不补重复卡、不保存半成品，也不消费资格。
        }
        if (source != StrategySource.MERCHANT_ONLY) {
            Collections.shuffle(pool, random);
        }
        if (first != null) {
            pool.add(0, first); // 普通池已排除联动卡，固定卡不参与洗牌。
        }
        StrategyOffer offer = new StrategyOffer(UUID.randomUUID().toString(), rewardId, source, target,
            pool.subList(0, StrategyOffer.SIZE), OfferStatus.OFFERED, guarantee);
        offers.put(rewardId, offer);
        return offer;
    }

    public ActionResult selectStrategyCard(String offerId, String cardId) {
        if (cardId == null) {
            return new ActionResult(false, "Missing card ID");
        }
        return select(offerId, Set.of(cardId), false);
    }

    /** 仅接受开局候选。空集合表示跳过，不调用 B/C。 */
    public ActionResult selectStartingChallenges(String offerId, Set<String> cardIds) {
        return select(offerId, cardIds, true);
    }

    private ActionResult select(String offerId, Set<String> cardIds, boolean starting) {
        checkRollbackState();
        if (selecting || !generatingRewards.isEmpty()) {
            return new ActionResult(false, "Strategy operation in progress");
        }
        StrategyOffer offer = findOffered(offerId);
        if (offer == null || starting != (offer.source() == StrategySource.STARTING_CHALLENGE)) {
            return new ActionResult(false, "Unavailable or mismatched offer");
        }
        if (cardIds == null) {
            return new ActionResult(false, "Missing selection");
        }
        selecting = true;
        try {
            Set<String> requested = new HashSet<>(cardIds);
            if (requested.size() > StrategyOffer.SIZE || requested.contains(null)) {
                return new ActionResult(false, "Invalid card IDs");
            }
            // 按候选原顺序组装，避免 Set 迭代顺序影响 B/C。只复查实际选择的卡。
            List<StrategyApplication> chosen = new ArrayList<>();
            WeaponKind target = offer.targetWeapon();
            for (StrategyCard card : offer.cards()) {
                if (!requested.remove(card.id())) {
                    continue;
                }
                if (!card.supports(target) || (starting && card.category() != StrategyCategory.CHALLENGE)) {
                    return new ActionResult(false, "Ineligible card");
                }
                if (offer.source() == StrategySource.NORMAL) {
                    synergies.sync(target);
                }
                if (card.synergyType() != null && card.synergyType() != synergies.pending(target)) {
                    return new ActionResult(false, "Synergy no longer eligible");
                }
                WeaponKind weapon = card.effectScope() == EffectScope.WEAPON ? target : null;
                chosen.add(new StrategyApplication(card, weapon));
            }
            if (!requested.isEmpty()) {
                return new ActionResult(false, "Card not in this offer");
            }
            return submit(offer, List.copyOf(chosen));
        } finally {
            selecting = false;
        }
    }

    private StrategyOffer findOffered(String offerId) {
        for (StrategyOffer offer : offers.values()) {
            if (offer.offerId().equals(offerId) && offer.status() == OfferStatus.OFFERED) {
                return offer;
            }
        }
        return null;
    }

    /** 购买前固定效果目标。只接受同一目录的普通通用或属性策略。 */
    public StrategyApplication merchantSelection(StrategyCard card) {
        checkRollbackState();
        if (selecting || !generatingRewards.isEmpty() || card == null || catalog.getById(card.id()) != card
            || card.synergyType() != null || (card.category() != StrategyCategory.UNIVERSAL
            && card.category() != StrategyCategory.ATTRIBUTE)) return null;
        WeaponKind kind = currentWeapon.get();
        if (kind == null || !card.supports(kind)) return null;
        return new StrategyApplication(card, card.effectScope() == EffectScope.WEAPON ? kind : null);
    }

    /** 由行商在 A 的扣费回调内调用，复用原批次及回滚，不占用任何候选。 */
    public ActionResult submitMerchantStrategy(StrategySale sale) {
        checkRollbackState();
        StrategyApplication selection = sale.take();
        if (selection == null || selecting || !generatingRewards.isEmpty()) {
            return new ActionResult(false, "Unavailable merchant selection");
        }
        selecting = true;
        try {
            return submit(null, List.of(selection));
        } finally {
            selecting = false;
        }
    }

    private ActionResult submit(StrategyOffer offer, List<StrategyApplication> chosen) {
        List<PreparedStrategyBatch> batches = new ArrayList<>(2);
        SynergyState before = new SynergyState(synergies);
        ActionResult result;
        try {
            result = chosen.isEmpty() ? new ActionResult(true, "") : prepareAndApply(chosen, batches);
            if (result.success()) {
                if (offer != null) {
                    selections.put(offer.offerId(), chosen);
                    offers.put(offer.rewardId(), new StrategyOffer(offer.offerId(), offer.rewardId(), offer.source(),
                        offer.targetWeapon(), offer.cards(), OfferStatus.COMPLETED, offer.guaranteedSynergy()));
                }
                for (StrategyApplication application : chosen) {
                    SynergyType pair = application.card().synergyType();
                    if (pair != null) {
                        synergies.acquire(pair);
                    }
                }
                if (!chosen.isEmpty()) {
                    for (WeaponKind kind : WeaponKind.values()) {
                        synergies.sync(kind);
                    }
                    rebuildBakedStats.run();
                }
                return result;
            }
        } catch (RuntimeException | Error failure) {
            // 同步或刷新抛异常时，D 的已完成标记和联动记录也必须恢复。
            if (offer != null) {
                offers.put(offer.rewardId(), offer);
                selections.remove(offer.offerId());
            }
            synergies = before;
            rollback(batches, failure);
            throw failure;
        }
        synergies = before;
        rollback(batches, new IllegalStateException(result.reason()));
        return result;
    }

    private ActionResult prepareAndApply(List<StrategyApplication> chosen, List<PreparedStrategyBatch> batches) {
        for (StrategyBatchPreparer module : List.of(prepareB, prepareC)) {
            StrategyPreparation preparation = module.prepareStrategyBatch(chosen);
            if (!preparation.success()) {
                return new ActionResult(false, preparation.reason());
            }
            batches.add(preparation.batch());
        }
        for (PreparedStrategyBatch batch : batches) {
            ActionResult result = batch.apply();
            if (!result.success()) {
                return result;
            }
        }
        return new ActionResult(true, "");
    }

    private void rollback(List<PreparedStrategyBatch> batches, Throwable failure) {
        IllegalStateException incomplete = null;
        for (int i = batches.size() - 1; i >= 0; i--) {
            try {
                batches.get(i).rollback();
            } catch (RuntimeException | Error error) {
                if (incomplete == null) {
                    incomplete = new IllegalStateException("Strategy rollback failed", failure);
                }
                incomplete.addSuppressed(error);
            }
        }
        if (incomplete != null) {
            rollbackFailed = true;
            throw incomplete;
        }
    }
}
