package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.weapon.WeaponKind;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;

/** 每局一份。只保存已获取和待保底，刻印由 C 提供，激活状态按实际槽位判断。 */
final class SynergyState {
    private final BiFunction<WeaponKind, Integer, ElementType> inscription;
    private final Set<SynergyType> owned = EnumSet.noneOf(SynergyType.class);
    private final EnumMap<WeaponKind, SynergyType> pending = new EnumMap<>(WeaponKind.class);

    SynergyState(BiFunction<WeaponKind, Integer, ElementType> inscription) {
        this.inscription = Objects.requireNonNull(inscription, "inscription");
        for (WeaponKind kind : WeaponKind.values()) {
            sync(kind);
        }
    }

    /** 在提交前保存 D 的本局状态，异常恢复时不再调用外部刻印查询。 */
    SynergyState(SynergyState original) {
        inscription = original.inscription;
        owned.addAll(original.owned);
        pending.putAll(original.pending);
    }

    SynergyType readPair(WeaponKind kind) {
        Objects.requireNonNull(kind, "kind");
        return SynergyType.resolve(inscription.apply(kind, 0), inscription.apply(kind, 1));
    }

    boolean hasElement(ElementType element) {
        for (WeaponKind kind : WeaponKind.values()) {
            if (inscription.apply(kind, 0) == element || inscription.apply(kind, 1) == element) return true;
        }
        return false;
    }

    void sync(WeaponKind kind) {
        SynergyType pair = readPair(kind);
        if (pair == null || owned.contains(pair)) {
            pending.remove(kind);
        } else {
            pending.put(kind, pair);
        }
    }

    Set<SynergyType> owned() {
        return Set.copyOf(owned);
    }

    SynergyType pending(WeaponKind kind) {
        return pending.get(Objects.requireNonNull(kind, "kind"));
    }

    SynergyType active(WeaponKind kind) {
        SynergyType pair = readPair(kind);
        return owned.contains(pair) ? pair : null;
    }

    void acquire(SynergyType pair) {
        if (owned.add(pair)) {
            pending.values().removeIf(value -> value == pair);
        }
    }
}
