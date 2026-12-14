package com.roguelike.core.dungeon;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.strategy.EffectOwner;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.StrategyCategory;
import com.roguelike.core.weapon.WeaponKind;
import java.util.Objects;

/** 静态定义。属性、联动和武器限制可为空，实际效果由 effectOwner 对应模块执行。 */
public record StrategyCard(
    String id, String name, StrategyCategory category, int rarity, String description,
    ElementType elementType, SynergyType synergyType, WeaponKind weaponRestriction,
    EffectOwner effectOwner, EffectScope effectScope
) {
    public StrategyCard {
        if (id == null || id.isBlank() || !id.equals(id.strip())) {
            throw new IllegalArgumentException("Expected a nonblank card ID without surrounding spaces");
        }
        if (rarity < 1 || rarity > 4) {
            throw new IllegalArgumentException("Rarity must be 1..4");
        }
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(effectOwner, "effectOwner");
        Objects.requireNonNull(effectScope, "effectScope");
        if (category == StrategyCategory.MERCHANT_ONLY && synergyType != null) {
            throw new IllegalArgumentException("Merchant-only cards cannot grant synergies: " + id);
        }
        boolean requiresB = category == StrategyCategory.ATTRIBUTE || synergyType != null;
        boolean requiresC = category == StrategyCategory.WEAPON;
        if ((requiresB && effectOwner != EffectOwner.B) || (requiresC && effectOwner != EffectOwner.C)) {
            throw new IllegalArgumentException("Incorrect effect owner for " + id);
        }
    }

    public boolean supports(WeaponKind weapon) {
        return weaponRestriction == null || weaponRestriction == weapon;
    }
}
