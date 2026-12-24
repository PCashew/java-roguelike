package com.roguelike.core.strategy;

import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Objects;

/** 玩家级效果没有目标武器，武器级效果使用打开候选时固定的武器。 */
public record StrategyApplication(StrategyCard card, WeaponKind targetWeapon) {
    public StrategyApplication {
        Objects.requireNonNull(card, "card");
        if (card.effectScope() == EffectScope.PLAYER) {
            if (targetWeapon != null) {
                throw new IllegalArgumentException("Player effect cannot target a weapon");
            }
        } else if (targetWeapon == null || !card.supports(targetWeapon)) {
            throw new IllegalArgumentException("Missing or incompatible target weapon");
        }
    }
}
