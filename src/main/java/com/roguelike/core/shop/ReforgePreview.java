package com.roguelike.core.shop;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.weapon.WeaponKind;
import java.util.EnumSet;
import java.util.Set;

/** 只读预览。组合推演不写入真实槽位，也不更新待保底。 */
public record ReforgePreview(WeaponKind target, int slot, ElementType replacement,
                             Pair before, Pair after, Set<ElementType> choices,
                             int cost, int gold, String reason) {
    public ReforgePreview {
        choices = Set.copyOf(choices);
    }

    public boolean canCommit() {
        return reason.isEmpty();
    }

    public record Pair(ElementType primary, ElementType secondary, SynergyType active, SynergyType pending) {
        public static Pair of(ElementType first, ElementType second, Set<SynergyType> owned) {
            SynergyType pair = SynergyType.resolve(first, second);
            boolean acquired = pair != null && owned.contains(pair);
            return new Pair(first, second, acquired ? pair : null, acquired ? null : pair);
        }

        public Set<ElementType> alternatives(int slot, boolean secondaryUnlocked) {
            if (primary == null || (slot != 0 && slot != 1)
                || (slot == 1 && (!secondaryUnlocked || secondary == null))) return Set.of();
            var choices = EnumSet.allOf(ElementType.class);
            choices.remove(primary);
            choices.remove(secondary);
            return choices;
        }
    }
}
