package com.roguelike.core.element;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.entity.ICombatTarget;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** 单次命中交给属性系统处理所需的数据。 */
public record ElementHitContext(
    ICombatTarget attacker,
    ICombatTarget defender,
    double weaponWhiteAttack,
    int defenseShredApplied,
    boolean physicalDamagePresent,
    Set<ElementType> hitElements,
    boolean dimensionalSlash,
    Set<SynergyType> activeSynergies
) {
    public ElementHitContext {
        Objects.requireNonNull(attacker, "attacker");
        Objects.requireNonNull(defender, "defender");
        if (!Double.isFinite(weaponWhiteAttack) || weaponWhiteAttack < 0.0) {
            throw new IllegalArgumentException("weaponWhiteAttack must be finite and non-negative");
        }
        if (defenseShredApplied < 0) {
            throw new IllegalArgumentException("defenseShredApplied must be non-negative");
        }
        hitElements = copyElements(hitElements);
        activeSynergies = copySynergies(activeSynergies);
    }

    private static Set<ElementType> copyElements(Set<ElementType> source) {
        if (source == null || source.isEmpty()) {
            return Set.of();
        }
        EnumSet<ElementType> copy = EnumSet.noneOf(ElementType.class);
        for (ElementType element : source) {
            if (element != null) {
                copy.add(element);
            }
        }
        return Collections.unmodifiableSet(copy);
    }

    private static Set<SynergyType> copySynergies(Set<SynergyType> source) {
        if (source == null || source.isEmpty()) {
            return Set.of();
        }
        EnumSet<SynergyType> copy = EnumSet.noneOf(SynergyType.class);
        for (SynergyType synergy : source) {
            if (synergy != null) {
                copy.add(synergy);
            }
        }
        return Collections.unmodifiableSet(copy);
    }
}
