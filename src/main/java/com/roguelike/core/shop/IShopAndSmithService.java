package com.roguelike.core.shop;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.dungeon.RoomRef;
import com.roguelike.core.strategy.StrategyOffer;
import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponKind;
import java.util.List;

/** 每局共享的铁匠与行商入口。 */
public interface IShopAndSmithService {
    ReforgePreview previewReforge(int slot, ElementType replacement);
    void cancelReforge();
    ActionResult confirmReforge(ReforgePreview preview);
    List<UpgradeCatalog.Entry> getUpgradeOptions();
    ActionResult openBlacksmith(WeaponKind targetWeapon);
    ActionResult previewAddUpgrade(String upgradeOptionId);
    ActionResult previewRemoveUpgrade(String upgradeOptionId);
    SmithPreview getBlacksmithPreview();
    int getCartTotalCost();
    ActionResult commitBlacksmithCart();
    void cancelBlacksmithCart();

    List<UpgradeRequest> getCartItems();
    int getGold();
    ActionResult finishBlacksmith();

    ActionResult openMerchant(RoomRef room);
    MerchantStatus getMerchantStatus();
    List<MerchantSlot> getMerchantShelf();
    int getPotionCount(MerchantCatalog.Kind kind);
    ActionResult usePotion(MerchantCatalog.Kind kind);
    PurchaseState tryBuyMerchantItem(String itemId);
    PurchaseState tryBuyMerchantItem(String itemId, String requestId);
    PurchaseState buyMerchantSlot(MerchantSlot slot, String requestId);
    void closeMerchant();
    ActionResult finishMerchant();
    void onMerchantRoomLeft(RoomRef room);
    ActionResult triggerMerchantBossFight();
    ActionResult cancelMerchantBossPrompt();
    MerchantDropBundle onMerchantBossDefeated(String encounterId, PlayerResourceSnapshot snapshot);
    boolean retryMerchantDrops(String encounterId);
    ActionResult onMerchantBattleCleared(String encounterId);
    StrategyOffer onMerchantStrategyOrbPickedUp(String encounterId);
}
