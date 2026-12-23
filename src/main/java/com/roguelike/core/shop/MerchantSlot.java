package com.roguelike.core.shop;

import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.dungeon.StrategyCard;

/** 空位 item、card 为空。编号、价格和类型取自 item，品质取自 card。 */
public record MerchantSlot(RoomRef room, long visit, int position, MerchantCatalog.Item item,
                           String name, StrategyCard card, int remaining, String reason, boolean canAttemptPurchase) {
    public MerchantSlot(RoomRef room, long visit, int position, MerchantCatalog.Item item,
                        String name, StrategyCard card, int remaining, String reason) {
        this(room, visit, position, item, name, card, remaining, reason,
            item != null && remaining > 0 && reason.isEmpty());
    }

    public boolean canBuy() {
        return canAttemptPurchase && reason.isEmpty();
    }
}
