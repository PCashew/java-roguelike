package com.roguelike.core.weapon;

import java.util.Optional;

/**
 * 铁匠铺可售强化项目录（C 负责规则与数值，D 负责价格）。
 *
 * <p>ID 是 C 与 D 的稳定契约：D 的购物车 {@code UpgradeRequest.optionId}
 * 必须使用此处的 ID。每个强化项的初始等级为 0，最大等级见 {@link #maxLevel()}。</p>
 */
public enum WeaponUpgradeOption {
    SWORD_ATTACK("SWORD_ATTACK", WeaponKind.SWORD, Stat.ATTACK, 2.0, 5,
            "剑·锋刃淬火", "攻击白值 +2 / 级"),
    SWORD_ATTACK_SPEED("SWORD_ATTACK_SPEED", WeaponKind.SWORD, Stat.ATTACK_SPEED, 0.05, 5,
            "剑·轻量化", "攻击速度 +0.05 / 级"),
    SWORD_CRIT("SWORD_CRIT", WeaponKind.SWORD, Stat.CRITICAL_CHANCE, 0.02, 5,
            "剑·断骨刃", "暴击率 +2% / 级"),
    SWORD_RANGE("SWORD_RANGE", WeaponKind.SWORD, Stat.RANGE, 0.10, 5,
            "剑·长三尺", "攻击范围 +0.10 / 级"),
    SWORD_AWAKEN("SWORD_AWAKEN", WeaponKind.SWORD, Stat.AWAKEN, 0.0, 1,
            "拔刀剑·次元剑气", "解锁剑的唯一改装与右键交叉次元斩"),

    BOW_ATTACK("BOW_ATTACK", WeaponKind.BOW, Stat.ATTACK, 2.0, 5,
            "弓·强弦", "攻击白值 +2 / 级"),
    BOW_ATTACK_SPEED("BOW_ATTACK_SPEED", WeaponKind.BOW, Stat.ATTACK_SPEED, 0.05, 5,
            "弓·速射机括", "攻击速度 +0.05 / 级"),
    BOW_CRIT("BOW_CRIT", WeaponKind.BOW, Stat.CRITICAL_CHANCE, 0.02, 5,
            "弓·穿云簇", "暴击率 +2% / 级"),
    BOW_RANGE("BOW_RANGE", WeaponKind.BOW, Stat.RANGE, 0.30, 5,
            "弓·远望", "攻击范围 +0.30 / 级"),
    BOW_AWAKEN("BOW_AWAKEN", WeaponKind.BOW, Stat.AWAKEN, 0.0, 1,
            "魔导师·奥术法弓", "解锁弓的唯一改装与右键奥术障壁");

    /** 强化影响的属性维度。 */
    public enum Stat {
        ATTACK,
        ATTACK_SPEED,
        CRITICAL_CHANCE,
        RANGE,
        AWAKEN
    }

    private final String id;
    private final WeaponKind weaponKind;
    private final Stat stat;
    private final double perLevel;
    private final int maxLevel;
    private final String displayName;
    private final String description;

    WeaponUpgradeOption(String id, WeaponKind weaponKind, Stat stat, double perLevel,
                        int maxLevel, String displayName, String description) {
        this.id = id;
        this.weaponKind = weaponKind;
        this.stat = stat;
        this.perLevel = perLevel;
        this.maxLevel = maxLevel;
        this.displayName = displayName;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public WeaponKind weaponKind() {
        return weaponKind;
    }

    public Stat stat() {
        return stat;
    }

    public double perLevel() {
        return perLevel;
    }

    public int maxLevel() {
        return maxLevel;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    /**
     * 按 ID 查找某把武器可用的强化项。
     *
     * @return 找不到或武器不匹配时返回空
     */
    public static Optional<WeaponUpgradeOption> find(WeaponKind kind, String optionId) {
        if (kind == null || optionId == null) {
            return Optional.empty();
        }
        String normalized = optionId.trim();
        // 兼容成员 D 铁匠标准目录 SM01~SM06
        WeaponUpgradeOption mapped = switch (normalized) {
            case "SM01" -> kind == WeaponKind.SWORD ? SWORD_ATTACK : BOW_ATTACK;
            case "SM02" -> kind == WeaponKind.SWORD ? SWORD_ATTACK_SPEED : BOW_ATTACK_SPEED;
            case "SM03" -> kind == WeaponKind.SWORD ? SWORD_CRIT : BOW_CRIT;
            case "SM04" -> kind == WeaponKind.SWORD ? SWORD_RANGE : BOW_RANGE;
            case "SM05" -> kind == WeaponKind.SWORD ? SWORD_AWAKEN : null;
            case "SM06" -> kind == WeaponKind.BOW ? BOW_AWAKEN : null;
            default -> null;
        };
        if (mapped != null) {
            return Optional.of(mapped);
        }
        for (WeaponUpgradeOption option : values()) {
            if (option.weaponKind == kind && option.id.equals(normalized)) {
                return Optional.of(option);
            }
        }
        return Optional.empty();
    }
}
