package com.roguelike.core.shop;

import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyCatalog;
import com.roguelike.core.strategy.StrategyCategory;
import com.roguelike.core.strategy.StrategyOfferGenerator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Random;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 正式货架按房间生成，固定商品列表供自定义测试使用。药水 amount 表示最大资源的比例。 */
public final class MerchantCatalog {
    public enum Kind { HP, MANA, STRATEGY }

    static final BigDecimal HP_RATE = new BigDecimal("0.30");
    static final BigDecimal MANA_RATE = new BigDecimal("0.50");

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
    private final Random random;

    public static MerchantCatalog standard(StrategyCatalog cards, Random random) {
        return new MerchantCatalog(cards, Objects.requireNonNull(random), List.of());
    }

    void verify(StrategyOfferGenerator strategies) {
        strategies.requireCatalog(cards);
    }

    // 空位用 null 表示，只保留在内部数组中。
    Item[] generate(StrategyOfferGenerator strategies) {
        if (random == null) return items.values().toArray(Item[]::new);
        Item[] slots = new Item[6];
        slots[0] = new Item("HP01", 20, Kind.HP, HP_RATE, null);
        slots[1] = new Item("MP01", 15, Kind.MANA, MANA_RATE, null);
        var common = pool(StrategyCategory.UNIVERSAL, strategies);
        var attributes = pool(StrategyCategory.ATTRIBUTE, strategies);
        for (int index = 2; index < slots.length; index++) {
            var pool = index >= 4 && !attributes.isEmpty() ? attributes : common;
            if (pool.isEmpty()) continue;
            StrategyCard card = StrategyOfferGenerator.takeWeighted(pool, random);
            int price = switch (card.rarity()) {
                case 1 -> 25;
                case 2 -> 40;
                case 3 -> 60;
                default -> throw new IllegalArgumentException(card.id());
            };
            slots[index] = new Item(card.id(), price, Kind.STRATEGY, null, card.id());
        }
        return slots;
    }

    private List<StrategyCard> pool(StrategyCategory category, StrategyOfferGenerator strategies) {
        var pool = new ArrayList<>(cards.findByCategory(category));
        pool.removeIf(card -> !strategies.canSell(card));
        return pool;
    }

    public MerchantCatalog(StrategyCatalog cards, List<Item> definitions) {
        this(cards, null, definitions);
    }

    private MerchantCatalog(StrategyCatalog cards, Random random, List<Item> definitions) {
        this.random = random;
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
