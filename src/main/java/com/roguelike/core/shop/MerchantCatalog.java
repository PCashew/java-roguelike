package com.roguelike.core.shop;

import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyCatalog;
import com.roguelike.core.strategy.StrategyCategory;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 单价、剂量、在售商品由外部配置。策略只引用统一目录中的 ID。 */
public final class MerchantCatalog {
    public enum Kind { HP, MANA, STRATEGY }

    public record Item(String itemId, int price, Kind kind, BigDecimal amount, String cardId) {
        public Item {
            if (itemId == null || itemId.isBlank() || price < 0 || kind == null) {
                throw new IllegalArgumentException("Invalid merchant item");
            }
            if (kind == Kind.STRATEGY) {
                if (amount != null || cardId == null || cardId.isBlank()) {
                    throw new IllegalArgumentException("Expected strategy ID only");
                }
            } else if (cardId != null || amount == null || amount.signum() <= 0) {
                throw new IllegalArgumentException("Expected positive potion amount only");
            }
        }
    }

    private final Map<String, Item> items = new LinkedHashMap<>();
    private final StrategyCatalog cards;

    public MerchantCatalog(StrategyCatalog cards, List<Item> definitions) {
        this.cards = Objects.requireNonNull(cards);
        for (Item item : definitions) {
            if (items.putIfAbsent(item.itemId(), item) != null) {
                throw new IllegalArgumentException("Duplicate item: " + item.itemId());
            }
            if (item.kind() == Kind.STRATEGY) {
                StrategyCard card = cards.getById(item.cardId());
                if (card == null || card.synergyType() != null ||
                    (card.category() != StrategyCategory.ATTRIBUTE && card.category() != StrategyCategory.UNIVERSAL)) {
                    throw new IllegalArgumentException("Not for sale: " + item.cardId());
                }
            }
        }
    }

    public List<Item> items() {
        return List.copyOf(items.values());
    }

    Item find(String id) {
        return items.get(id);
    }

    StrategyCard card(Item item) {
        return cards.getById(item.cardId());
    }

    /** 只在 D 的扣费回调中创建，不向界面暴露免费应用指定卡牌的入口。 */
    public static final class StrategySale {
        private StrategyApplication selection;

        StrategySale(StrategyApplication selection) {
            this.selection = selection;
        }

        public StrategyApplication take() {
            StrategyApplication result = selection;
            selection = null;
            return result;
        }
    }
}
