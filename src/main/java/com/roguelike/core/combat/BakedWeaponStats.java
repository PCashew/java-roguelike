package com.roguelike.core.combat;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 面板预烘培快照（Pre-Baked Snapshot）。
 * 仅在【铁匠改造 / 镶嵌刻印 / 选取策略 / 联动同步】后由调用方触发 B 的 rebuildBakedStats() 刷新，
 * 战斗中只读。字段定义沿用 v1.2 接口契约，不新增含义。
 */
public record BakedWeaponStats(
    int baseAtk,                   // 武器实时白值 (剑初始19, 弓初始17)
    double actionMultiplier,       // 招式动作倍率 (剑1.0, 弓1.1, 次元斩/处决各自覆盖)
    boolean isArcaneBowMode,       // 是否为【奥术法弓】（true 时取消武器本体物理白板段）
    ElementType slot0Element,      // 主刻印属性 (可为 null)
    double slot0Coeff,             // 主刻印预烘培威力系数
    ElementType slot1Element,      // 副刻印属性 (可为 null)
    double slot1Coeff,             // 副刻印预烘培威力系数
    int armorPenetration,          // 命中优先削减物防值 (毒系融甲等)
    int resistShred,               // 命中优先削减魔抗值 (最低削至 -50)
    Set<SynergyType> activeSynergies // 当前已激活的唯一双属性联动
) {
    public BakedWeaponStats {
        if (!Double.isFinite(actionMultiplier) || actionMultiplier < 0.0) {
            throw new IllegalArgumentException("actionMultiplier must be finite and non-negative");
        }
        if (!Double.isFinite(slot0Coeff) || slot0Coeff < 0.0 || !Double.isFinite(slot1Coeff) || slot1Coeff < 0.0) {
            throw new IllegalArgumentException("slot coefficients must be finite and non-negative");
        }
        if (armorPenetration < 0 || resistShred < 0) {
            throw new IllegalArgumentException("shred values must be non-negative");
        }
        if (activeSynergies == null || activeSynergies.isEmpty()) {
            activeSynergies = Set.of();
        } else {
            EnumSet<SynergyType> copy = EnumSet.noneOf(SynergyType.class);
            copy.addAll(activeSynergies);
            activeSynergies = Collections.unmodifiableSet(copy);
        }
    }
}
