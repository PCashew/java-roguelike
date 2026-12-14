package com.roguelike.core.strategy;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.RoomType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.DungeonRuntime;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.RoomState;
import com.roguelike.core.dungeon.StrategyCard;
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
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** 每局一个实例，管理候选、联动资格和单选校验。实际效果由外部提交。 */
public final class StrategyOfferGenerator {
    private final StrategyCatalog catalog;
    private final DungeonRuntime dungeon;
    private final Supplier<WeaponKind> currentWeapon;
    private final Predicate<String> merchantRewardAvailable;
    private final Random random;
    private final SynergyState synergies;
    private final BiPredicate<StrategyCard, WeaponKind> commitSelection;
    private boolean selecting;
    private final Map<RoomRef, String> eliteRewards = new HashMap<>();
    private final Map<String, StrategyOffer> offers = new HashMap<>();
    private final Set<String> generatingRewards = new HashSet<>();

    public StrategyOfferGenerator(StrategyCatalog catalog, DungeonRuntime dungeon,
                                  Supplier<WeaponKind> currentWeapon,
                                  Predicate<String> merchantRewardAvailable, Random random) {
        // 兼容第一部分仅预览候选的调用，未接入提交方时不能消费奖励。
        this(catalog, dungeon, currentWeapon, merchantRewardAvailable, random,
            (kind, slot) -> null, (card, target) -> false);
    }

    /** inscription 读取 C 的槽位。commitSelection 仅在单选通过复查后调用，成功才返回 true。 */
    public StrategyOfferGenerator(StrategyCatalog catalog, DungeonRuntime dungeon,
                                  Supplier<WeaponKind> currentWeapon,
                                  Predicate<String> merchantRewardAvailable, Random random,
                                  BiFunction<WeaponKind, Integer, ElementType> inscription,
                                  BiPredicate<StrategyCard, WeaponKind> commitSelection) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.dungeon = Objects.requireNonNull(dungeon, "dungeon");
        this.currentWeapon = Objects.requireNonNull(currentWeapon, "currentWeapon");
        this.merchantRewardAvailable = Objects.requireNonNull(merchantRewardAvailable, "merchantRewardAvailable");
        this.random = Objects.requireNonNull(random, "random");
        this.commitSelection = Objects.requireNonNull(commitSelection, "commitSelection");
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

    /** 在精英房 claimRoomReward 成功后由 D 调用，重复登记同一房间只得到同一个编号。 */
    public String registerCurrentEliteReward() {
        RoomRef room = dungeon.getCurrentRoomRef();
        RoomState state = dungeon.getState(room);
        if (dungeon.getCurrentRoom().type() != RoomType.ELITE || !state.completed() || !state.rewardGranted()) {
            return null;
        }
        return eliteRewards.computeIfAbsent(room, key -> "elite/" + UUID.randomUUID());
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
        StrategyOffer previous = offers.get(rewardId);
        if (previous != null) {
            return previous.status() == OfferStatus.OFFERED ? previous : null;
        }

        // 必须在任何外部查询前登记。嵌套调用不能移除外层的保护。
        if (!generatingRewards.add(rewardId)) {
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

    /** 只接受原候选中的单张卡。开局挑战由后续多选入口处理。 */
    public ActionResult selectStrategyCard(String offerId, String cardId) {
        if (selecting) {
            return new ActionResult(false, "Selection already in progress");
        }
        StrategyOffer offer = findOffered(offerId);
        if (offer == null || offer.source() == StrategySource.STARTING_CHALLENGE) {
            return new ActionResult(false, "Not an available single-choice offer");
        }
        for (StrategyCard card : offer.cards()) {
            if (card.id().equals(cardId)) {
                selecting = true;
                try {
                    return selectFromOffer(offer, card);
                } finally {
                    selecting = false;
                }
            }
        }
        return new ActionResult(false, "Card not in this offer");
    }

    private StrategyOffer findOffered(String offerId) {
        for (StrategyOffer offer : offers.values()) {
            if (offer.offerId().equals(offerId) && offer.status() == OfferStatus.OFFERED) {
                return offer;
            }
        }
        return null;
    }

    private ActionResult selectFromOffer(StrategyOffer offer, StrategyCard card) {
        WeaponKind target = offer.targetWeapon();
        // 即使漏掉刻印通知，也按原目标武器复查。只拒绝失效卡，不替换整份候选。
        if (offer.source() == StrategySource.NORMAL) {
            synergies.sync(target);
        }
        SynergyType pair = card.synergyType();
        if (!card.supports(target) || (pair != null && pair != synergies.pending(target))) {
            return new ActionResult(false, "Card no longer eligible");
        }
        if (!commitSelection.test(card, target)) {
            return new ActionResult(false, "Selection not committed");
        }
        offers.put(offer.rewardId(), new StrategyOffer(offer.offerId(), offer.rewardId(), offer.source(),
            offer.targetWeapon(), offer.cards(), OfferStatus.COMPLETED, offer.guaranteedSynergy()));
        if (pair != null) {
            synergies.acquire(pair);
        }
        return new ActionResult(true, "");
    }
}
