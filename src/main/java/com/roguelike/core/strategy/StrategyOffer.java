package com.roguelike.core.strategy;

import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** 本次候选的只读快照。targetWeapon 与卡牌的效果范围相互独立。 */
public record StrategyOffer(
    String offerId, String rewardId, StrategySource source, WeaponKind targetWeapon,
    List<StrategyCard> cards, OfferStatus status, SynergyType guaranteedSynergy
) {
    public static final int SIZE = 5;

    public StrategyOffer {
        if (offerId == null || offerId.isBlank() || rewardId == null || rewardId.isBlank()) {
            throw new IllegalArgumentException("Offer and reward IDs are required");
        }
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(targetWeapon, "targetWeapon");
        Objects.requireNonNull(status, "status");
        cards = List.copyOf(cards);
        if (cards.size() != SIZE) {
            throw new IllegalArgumentException("Expected five cards");
        }
        Set<String> ids = new HashSet<>();
        for (StrategyCard card : cards) {
            if (!ids.add(card.id()) || !card.supports(targetWeapon)) {
                throw new IllegalArgumentException("Duplicate or incompatible card: " + card.id());
            }
        }
        if (guaranteedSynergy != null && (source != StrategySource.NORMAL
            || cards.get(0).synergyType() != guaranteedSynergy)) {
            throw new IllegalArgumentException("Invalid guaranteed synergy");
        }
    }
}
