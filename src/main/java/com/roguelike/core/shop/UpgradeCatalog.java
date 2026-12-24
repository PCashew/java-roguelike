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
    public record Option(String optionId, int unitPrice, WeaponKind weaponRestriction,
                         String name, String effect, int limit) {
        public Option(String optionId, int unitPrice, WeaponKind weaponRestriction) {
            this(optionId, unitPrice, weaponRestriction, optionId, "", Integer.MAX_VALUE);
        }

        public Option {
            if (optionId == null || optionId.isBlank() || unitPrice < 0 || limit <= 0) {
                throw new IllegalArgumentException("Invalid upgrade option");
            }
        }

        boolean supports(WeaponKind kind) {
            return weaponRestriction == null || weaponRestriction == kind;
        }
    }

    public record Entry(Option option, int purchased, int inCart, int remaining, String reason) {
        public boolean canAdd() {
            return remaining > 0 && reason.isEmpty();
        }
    }

    public static UpgradeCatalog standard() {
        return new UpgradeCatalog(List.of(
            new Option("SM01", 25, null, "武器锻造", "基础攻击白值 +3", 5),
            new Option("SM02", 25, null, "轻量改造", "基础攻击速度 +10%", 4),
            new Option("SM03", 30, null, "精密打磨", "暴击率 +5 个百分点", 4),
            new Option("SM04", 20, null, "延伸改造", "基础攻击范围 +10%", 3),
            new Option("SM05", 80, WeaponKind.SWORD, "拔刀剑·次元剑气", "挥砍同步产生穿透剑气", 1),
            new Option("SM06", 80, WeaponKind.BOW, "魔导师·奥术法弓", "消耗法力发射属性箭", 1)));
    }

    Option find(String id) {
        return options.get(id);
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
