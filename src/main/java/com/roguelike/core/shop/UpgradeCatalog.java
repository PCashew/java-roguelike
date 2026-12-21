package com.roguelike.core.shop;

import com.roguelike.core.weapon.UpgradeRequest;
import com.roguelike.core.weapon.WeaponKind;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 只管理商品、单价及适用武器，具体强化规则交给 C。 */
public final class UpgradeCatalog {
    /** weaponRestriction 为 null 表示两种武器都可用。 */
    public record Option(String optionId, int unitPrice, WeaponKind weaponRestriction) {
        public Option {
            if (optionId == null || optionId.isBlank() || unitPrice < 0) {
                throw new IllegalArgumentException("Invalid upgrade option");
            }
        }

        boolean supports(WeaponKind kind) {
            return weaponRestriction == null || weaponRestriction == kind;
        }
    }

    private final Map<String, Option> options = new LinkedHashMap<>();

    public UpgradeCatalog(List<Option> definitions) {
        for (Option option : definitions) {
            if (options.putIfAbsent(option.optionId(), option) != null) {
                throw new IllegalArgumentException("Duplicate option: " + option.optionId());
            }
        }
    }

    public List<Option> optionsFor(WeaponKind kind) {
        Objects.requireNonNull(kind, "kind");
        return options.values().stream().filter(option -> option.supports(kind)).toList();
    }

    int totalCost(WeaponKind kind, List<UpgradeRequest> requests) {
        Objects.requireNonNull(kind, "kind");
        int total = 0;
        for (UpgradeRequest request : requests) {
            Option option = options.get(request.optionId());
            if (option == null || !option.supports(kind) || request.quantity() <= 0) {
                throw new IllegalArgumentException("Invalid upgrade for target weapon");
            }
            int cost = Math.multiplyExact(option.unitPrice(), request.quantity());
            total = Math.addExact(total, cost);
        }
        return total;
    }
}
