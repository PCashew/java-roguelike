package com.roguelike.core.element;

import com.roguelike.core.common.SynergyType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** 单次命中属性处理结果：结算标记、触发的联动与待应用的额外伤害。 */
public record ElementProcOutcome(
    boolean executionTriggered,
    boolean tremorBreak,
    boolean critical,
    Set<SynergyType> triggeredSynergies,
    List<PendingElementDamage> secondaryDamages
) {
    public ElementProcOutcome {
        if (triggeredSynergies == null || triggeredSynergies.isEmpty()) {
            triggeredSynergies = Set.of();
        } else {
            EnumSet<SynergyType> copy = EnumSet.noneOf(SynergyType.class);
            copy.addAll(triggeredSynergies);
            triggeredSynergies = Collections.unmodifiableSet(copy);
        }
        secondaryDamages = secondaryDamages == null ? List.of() : List.copyOf(secondaryDamages);
    }

    public static ElementProcOutcome empty() {
        return new ElementProcOutcome(false, false, false, Set.of(), List.of());
    }
}
