package com.roguelike.core.shop;

import com.roguelike.core.dungeon.RoomRef;

/** 当前访问的只读快照。未打开交互时 room 为 null。 */
public record MerchantStatus(RoomRef room, MerchantState state, int insufficientGoldCount,
                             boolean shopsClosed, boolean visible, String encounterId) {}
