package com.roguelike.core.element;

import com.roguelike.core.entity.ICombatTarget;
import java.util.Objects;

/** 单个目标的属性状态（毒/火种/麻痹/震颤瘫痪）。由 ElementCombatSystem 独占维护。 */
final class ElementStatus {
    final ICombatTarget target;
    int poisonStacks;
    double poisonRemaining;
    double poisonTickTimer;
    int poisonDefenseShredded;
    int fireSeeds;
    double paralysisRemaining;
    double tremorStunRemaining;
    boolean dead;

    ElementStatus(ICombatTarget target) {
        this.target = Objects.requireNonNull(target, "target");
    }

    boolean isParalyzedOrStunned() {
        return paralysisRemaining > 0.0 || tremorStunRemaining > 0.0;
    }

    void clearPoison() {
        poisonStacks = 0;
        poisonRemaining = 0.0;
        poisonTickTimer = 0.0;
    }

    ElementStatusView view() {
        return new ElementStatusView(target.getId(), poisonStacks, poisonRemaining, fireSeeds,
            paralysisRemaining > 0.0, tremorStunRemaining > 0.0, poisonDefenseShredded, dead);
    }
}
