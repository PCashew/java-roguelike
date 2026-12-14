package com.roguelike.core.strategy;

import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 卡牌定义只登记一次。普通池及商人固定顺序由内容数据指定，不在代码里猜测。 */
public final class StrategyCatalog {
    private final Map<String, StrategyCard> byId = new LinkedHashMap<>();
    private final List<StrategyCard> normal;
    private final List<StrategyCard> merchant;

    public StrategyCatalog(List<StrategyCard> cards, List<String> normalIds, List<String> merchantIds) {
        Set<SynergyType> synergies = new HashSet<>();
        for (StrategyCard card : cards) {
            if (byId.putIfAbsent(card.id(), card) != null) {
                throw new IllegalArgumentException("Duplicate card ID: " + card.id());
            }
            if (card.synergyType() != null && !synergies.add(card.synergyType())) {
                throw new IllegalArgumentException("Duplicate synergy: " + card.synergyType());
            }
        }
        normal = resolvePool(normalIds, false);
        merchant = resolvePool(merchantIds, true);
        if (!merchant.isEmpty() && merchant.size() != StrategyOffer.SIZE) {
            throw new IllegalArgumentException("Configure exactly five merchant cards or leave the pool empty");
        }
    }

    private List<StrategyCard> resolvePool(List<String> ids, boolean merchantOnly) {
        List<StrategyCard> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            StrategyCard card = byId.get(id);
            if (card == null || !seen.add(id)) {
                throw new IllegalArgumentException("Unknown or duplicate pool entry: " + id);
            }
            // 联动单独查询，未接入刻印资格前不能混进随机池或商人固定池。
            if (card.synergyType() != null || (card.category() == StrategyCategory.MERCHANT_ONLY) != merchantOnly) {
                throw new IllegalArgumentException("Card in wrong pool: " + id);
            }
            result.add(card);
        }
        return List.copyOf(result);
    }

    public StrategyCard getById(String id) {
        return byId.get(id);
    }

    public List<StrategyCard> findByCategory(StrategyCategory category) {
        return byId.values().stream().filter(card -> card.category() == category).toList();
    }

    public StrategyCard findSynergy(SynergyType synergy) {
        Objects.requireNonNull(synergy, "synergy");
        for (StrategyCard card : byId.values()) {
            if (card.category() != StrategyCategory.MERCHANT_ONLY && card.synergyType() == synergy) {
                return card;
            }
        }
        return null;
    }

    public List<StrategyCard> candidatesFor(StrategySource source, WeaponKind weapon) {
        Objects.requireNonNull(weapon, "weapon");
        List<StrategyCard> pool = switch (source) {
            case NORMAL -> normal;
            case STARTING_CHALLENGE -> findByCategory(StrategyCategory.CHALLENGE);
            case MERCHANT_ONLY -> merchant;
        };
        return pool.stream().filter(card -> card.synergyType() == null && card.supports(weapon)).toList();
    }
}
