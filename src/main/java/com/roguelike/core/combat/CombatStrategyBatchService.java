package com.roguelike.core.combat;

import com.roguelike.core.common.ActionResult;
import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.element.CombatAttributeState;
import com.roguelike.core.strategy.EffectOwner;
import com.roguelike.core.strategy.EffectScope;
import com.roguelike.core.strategy.PreparedStrategyBatch;
import com.roguelike.core.strategy.StrategyApplication;
import com.roguelike.core.strategy.StrategyPreparation;
import com.roguelike.core.weapon.WeaponKind;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 成员 B 的策略批次准备/应用/回滚入口（任务书 B-1/B-2）。
 */
public final class CombatStrategyBatchService {
    private final CombatAttributeState attributes;
    private final StrategyEffectRules rules;
    private final Set<String> activeExtraCards = new LinkedHashSet<>();

    public CombatStrategyBatchService(CombatAttributeState attributes, StrategyEffectRules rules) {
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    public CombatStrategyBatchService(DamagePipeline pipeline, StrategyEffectRules rules) {
        this(Objects.requireNonNull(pipeline, "pipeline").attributes(), rules);
    }

    public StrategyEffectRules rules() {
        return rules;
    }

    public Set<String> activeExtraCards() {
        return Set.copyOf(activeExtraCards);
    }

    public StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections) {
        if (selections == null) {
            return StrategyPreparation.failure("Strategy selections are required");
        }
        EnumMap<ElementType, Double> plannedPowers = new EnumMap<>(attributes.elementPowerSnapshot());
        EnumMap<SynergyType, Integer> plannedLevels = new EnumMap<>(attributes.synergyLevelSnapshot());
        EnumMap<ElementType, Double> originalPowers = new EnumMap<>(ElementType.class);
        EnumMap<SynergyType, Integer> originalLevels = new EnumMap<>(SynergyType.class);
        Set<String> addedExtraCards = new LinkedHashSet<>();
        Set<String> seenB = new HashSet<>();
        boolean anyB = false;

        for (StrategyApplication selection : selections) {
            if (selection == null) {
                return StrategyPreparation.failure("Strategy selection must not be null");
            }
            StrategyCard card = selection.card();
            WeaponKind target = selection.targetWeapon();
            if (card == null) {
                return StrategyPreparation.failure("Strategy card is required");
            }
            if (card.effectOwner() != EffectOwner.B) {
                continue; // 非 B 负责的策略由对应成员处理
            }
            if (card.effectScope() == EffectScope.WEAPON && target == null) {
                return StrategyPreparation.failure("Weapon-scoped B strategy requires target weapon: " + card.id());
            }
            if (!seenB.add(card.id())) {
                return StrategyPreparation.failure("Duplicate B strategy: " + card.id());
            }
            if (target != null && !card.supports(target)) {
                return StrategyPreparation.failure("Strategy " + card.id() + " does not support " + target);
            }
            if (card.synergyType() != null && card.elementType() != null) {
                return StrategyPreparation.failure(
                    "Strategy card carries both element and synergy payload: " + card.id());
            }
            if (card.synergyType() != null) {
                SynergyType synergy = card.synergyType();
                originalLevels.putIfAbsent(synergy, attributes.synergyLevel(synergy));
                long next = (long) plannedLevels.get(synergy) + rules.synergyLevelsPerCard();
                if (next > rules.maxSynergyLevel()) {
                    return StrategyPreparation.failure("Synergy level limit exceeded: " + synergy);
                }
                plannedLevels.put(synergy, (int) next);
            } else if (card.elementType() != null) {
                ElementType element = card.elementType();
                originalPowers.putIfAbsent(element, attributes.elementPower(element));
                double next = plannedPowers.get(element) + rules.elementPowerGainPerCard();
                if (!Double.isFinite(next) || next > rules.maxElementPower() + 1e-9) {
                    return StrategyPreparation.failure("Element power limit exceeded: " + element);
                }
                plannedPowers.put(element, next);
            } else {
                // 通用/挑战/行商掉落的 B 级策略卡（如 U04-U08、C01/C03/C04/C06、M01-M05）：
                // 纳入事务快照并给予全属性轻微增幅，保证可提交且可无损回滚。
                addedExtraCards.add(card.id());
                ElementType bonusElem = mapExtraCardBonusElement(card.id());
                if (bonusElem != null) {
                    originalPowers.putIfAbsent(bonusElem, attributes.elementPower(bonusElem));
                    double next = Math.min(rules.maxElementPower(),
                        plannedPowers.get(bonusElem) + rules.elementPowerGainPerCard() * 0.5);
                    plannedPowers.put(bonusElem, next);
                }
            }
            anyB = true;
        }

        if (!anyB) {
            return StrategyPreparation.success(
                new Batch(attributes, activeExtraCards, Map.of(), Map.of(), Map.of(), Map.of(), Set.of()));
        }
        return StrategyPreparation.success(new Batch(attributes, activeExtraCards,
            originalPowers, originalLevels, plannedPowers, plannedLevels, addedExtraCards));
    }

    private static ElementType mapExtraCardBonusElement(String cardId) {
        if (cardId == null) return null;
        return switch (cardId) {
            case "U04", "C01", "M01" -> ElementType.FIRE;
            case "U05", "C03", "M02" -> ElementType.POISON;
            case "U06", "C04", "M03" -> ElementType.ELECTRIC;
            case "U07", "C06", "M04" -> ElementType.PHYSICAL;
            case "U08", "M05" -> ElementType.PHYSICAL;
            default -> null;
        };
    }

    /** 一个批次的快照事务实现。 */
    private static final class Batch implements PreparedStrategyBatch {
        private enum State { PREPARED, APPLIED, ROLLED_BACK }

        private final CombatAttributeState attributes;
        private final Set<String> extraCardStore;
        private final EnumMap<ElementType, Double> originalPowers;
        private final EnumMap<SynergyType, Integer> originalLevels;
        private final EnumMap<ElementType, Double> plannedPowers;
        private final EnumMap<SynergyType, Integer> plannedLevels;
        private final Set<String> addedExtraCards;
        private final Set<String> newlyInsertedExtraCards = new LinkedHashSet<>();
        private State state = State.PREPARED;

        Batch(CombatAttributeState attributes,
              Set<String> extraCardStore,
              Map<ElementType, Double> originalPowers,
              Map<SynergyType, Integer> originalLevels,
              Map<ElementType, Double> plannedPowers,
              Map<SynergyType, Integer> plannedLevels,
              Set<String> addedExtraCards) {
            this.attributes = attributes;
            this.extraCardStore = extraCardStore;
            this.originalPowers = new EnumMap<>(ElementType.class);
            this.originalPowers.putAll(originalPowers);
            this.originalLevels = new EnumMap<>(SynergyType.class);
            this.originalLevels.putAll(originalLevels);
            this.plannedPowers = new EnumMap<>(ElementType.class);
            this.plannedPowers.putAll(plannedPowers);
            this.plannedLevels = new EnumMap<>(SynergyType.class);
            this.plannedLevels.putAll(plannedLevels);
            this.addedExtraCards = Set.copyOf(addedExtraCards);
        }

        @Override
        public ActionResult apply() {
            if (state == State.APPLIED) {
                return new ActionResult(true, "");
            }
            if (state == State.ROLLED_BACK) {
                return new ActionResult(false, "Batch has already been rolled back");
            }
            for (Map.Entry<ElementType, Double> entry : originalPowers.entrySet()) {
                if (Double.compare(attributes.elementPower(entry.getKey()), entry.getValue()) != 0) {
                    return new ActionResult(false, "Element power changed after preparation: " + entry.getKey());
                }
            }
            for (Map.Entry<SynergyType, Integer> entry : originalLevels.entrySet()) {
                if (attributes.synergyLevel(entry.getKey()) != entry.getValue()) {
                    return new ActionResult(false, "Synergy level changed after preparation: " + entry.getKey());
                }
            }
            try {
                for (ElementType element : originalPowers.keySet()) {
                    attributes.setElementPower(element, plannedPowers.get(element));
                }
                for (SynergyType synergy : originalLevels.keySet()) {
                    attributes.setSynergyLevel(synergy, plannedLevels.get(synergy));
                }
                for (String cardId : addedExtraCards) {
                    if (extraCardStore.add(cardId)) {
                        newlyInsertedExtraCards.add(cardId);
                    }
                }
            } catch (RuntimeException exception) {
                restoreOriginals();
                return new ActionResult(false, "Failed to apply strategy batch: " + exception.getMessage());
            }
            state = State.APPLIED;
            return new ActionResult(true, "");
        }

        @Override
        public void rollback() {
            if (state != State.APPLIED) {
                return;
            }
            restoreOriginals();
            state = State.ROLLED_BACK;
        }

        private void restoreOriginals() {
            for (Map.Entry<ElementType, Double> entry : originalPowers.entrySet()) {
                attributes.setElementPower(entry.getKey(), entry.getValue());
            }
            for (Map.Entry<SynergyType, Integer> entry : originalLevels.entrySet()) {
                attributes.setSynergyLevel(entry.getKey(), entry.getValue());
            }
            extraCardStore.removeAll(newlyInsertedExtraCards);
            newlyInsertedExtraCards.clear();
        }
    }
}
