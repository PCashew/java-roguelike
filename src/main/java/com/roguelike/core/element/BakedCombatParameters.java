package com.roguelike.core.element;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** 预烘培后的只读参数快照；applyHit / tick 只读本快照，不反复查询实时属性状态。 */
public final class BakedCombatParameters {
    private final EnumMap<ElementType, Double> elementPower;
    private final EnumMap<SynergyType, Double> synergyMultiplier;

    private BakedCombatParameters(EnumMap<ElementType, Double> elementPower,
                                  EnumMap<SynergyType, Double> synergyMultiplier) {
        this.elementPower = elementPower;
        this.synergyMultiplier = synergyMultiplier;
    }

    static BakedCombatParameters from(CombatAttributeState state, double synergyPowerPerLevel) {
        Objects.requireNonNull(state, "state");
        EnumMap<ElementType, Double> powers = new EnumMap<>(ElementType.class);
        for (ElementType element : ElementType.values()) {
            powers.put(element, state.elementPower(element));
        }
        EnumMap<SynergyType, Double> synergies = new EnumMap<>(SynergyType.class);
        for (SynergyType synergy : SynergyType.values()) {
            synergies.put(synergy, 1.0 + state.synergyLevel(synergy) * synergyPowerPerLevel);
        }
        return new BakedCombatParameters(powers, synergies);
    }

    public double elementPower(ElementType element) {
        return elementPower.get(Objects.requireNonNull(element, "element"));
    }

    public double synergyMultiplier(SynergyType synergy) {
        return synergyMultiplier.get(Objects.requireNonNull(synergy, "synergy"));
    }

    public Map<ElementType, Double> elementPowers() {
        return Collections.unmodifiableMap(new EnumMap<>(elementPower));
    }

    public Map<SynergyType, Double> synergyMultipliers() {
        return Collections.unmodifiableMap(new EnumMap<>(synergyMultiplier));
    }
}
