package com.roguelike.core.element;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * 成员 B 唯一维护的战斗属性效果状态：四系倍率与六种联动的效果层级。
 * 全局策略获取记录仍归成员 D；本类只存“实际战斗效果数值”，由策略批次 apply/rollback 修改。
 */
public final class CombatAttributeState {
    private final EnumMap<ElementType, Double> elementPower = new EnumMap<>(ElementType.class);
    private final EnumMap<SynergyType, Integer> synergyLevel = new EnumMap<>(SynergyType.class);

    public CombatAttributeState() {
        for (ElementType element : ElementType.values()) {
            elementPower.put(element, 1.0);
        }
        for (SynergyType synergy : SynergyType.values()) {
            synergyLevel.put(synergy, 0);
        }
    }

    public double elementPower(ElementType element) {
        return elementPower.get(Objects.requireNonNull(element, "element"));
    }

    public void setElementPower(ElementType element, double value) {
        Objects.requireNonNull(element, "element");
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException("element power must be finite and positive");
        }
        elementPower.put(element, value);
    }

    public int synergyLevel(SynergyType synergy) {
        return synergyLevel.get(Objects.requireNonNull(synergy, "synergy"));
    }

    public void setSynergyLevel(SynergyType synergy, int level) {
        Objects.requireNonNull(synergy, "synergy");
        if (level < 0) {
            throw new IllegalArgumentException("synergy level must be non-negative");
        }
        synergyLevel.put(synergy, level);
    }

    public Map<ElementType, Double> elementPowerSnapshot() {
        return Collections.unmodifiableMap(new EnumMap<>(elementPower));
    }

    public Map<SynergyType, Integer> synergyLevelSnapshot() {
        return Collections.unmodifiableMap(new EnumMap<>(synergyLevel));
    }
}
