package com.roguelike.core.weapon;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * C 负责的武器类策略效果目录。
 *
 * <p>D 的策略卡 {@code StrategyCard.category} 为 {@code "WEAPON"} 时，
 * 其 {@code id} 必须命中此目录；ID 之外的武器卡会被 C 视为非法并在准备阶段拒绝。
 * 同一 ID 的卡在一次批次中出现多次时，按出现次数叠加（觉醒类重复应用幂等）。</p>
 */
public enum WeaponStrategyEffect {
    SWORD_ATTACK_UP("WEAPON_SWORD_ATTACK_UP", WeaponKind.SWORD,
            WeaponUpgradeOption.Stat.ATTACK, 2.0,
            "剑·攻击白值永久 +2"),
    SWORD_SPEED_UP("WEAPON_SWORD_SPEED_UP", WeaponKind.SWORD,
            WeaponUpgradeOption.Stat.ATTACK_SPEED, 0.05,
            "剑·攻击速度永久 +0.05"),
    SWORD_CRIT_UP("WEAPON_SWORD_CRIT_UP", WeaponKind.SWORD,
            WeaponUpgradeOption.Stat.CRITICAL_CHANCE, 0.02,
            "剑·暴击率永久 +2%"),
    SWORD_RANGE_UP("WEAPON_SWORD_RANGE_UP", WeaponKind.SWORD,
            WeaponUpgradeOption.Stat.RANGE, 0.10,
            "剑·攻击范围永久 +0.10"),
    SWORD_AWAKEN("WEAPON_SWORD_AWAKEN", WeaponKind.SWORD,
            WeaponUpgradeOption.Stat.AWAKEN, 0.0,
            "解锁拔刀剑·次元剑气"),

    BOW_ATTACK_UP("WEAPON_BOW_ATTACK_UP", WeaponKind.BOW,
            WeaponUpgradeOption.Stat.ATTACK, 2.0,
            "弓·攻击白值永久 +2"),
    BOW_SPEED_UP("WEAPON_BOW_SPEED_UP", WeaponKind.BOW,
            WeaponUpgradeOption.Stat.ATTACK_SPEED, 0.05,
            "弓·攻击速度永久 +0.05"),
    BOW_CRIT_UP("WEAPON_BOW_CRIT_UP", WeaponKind.BOW,
            WeaponUpgradeOption.Stat.CRITICAL_CHANCE, 0.02,
            "弓·暴击率永久 +2%"),
    BOW_RANGE_UP("WEAPON_BOW_RANGE_UP", WeaponKind.BOW,
            WeaponUpgradeOption.Stat.RANGE, 0.30,
            "弓·攻击范围永久 +0.30"),
    BOW_AWAKEN("WEAPON_BOW_AWAKEN", WeaponKind.BOW,
            WeaponUpgradeOption.Stat.AWAKEN, 0.0,
            "解锁魔导师·奥术法弓");

    private static final Map<String, WeaponStrategyEffect> BY_ID;

    static {
        Map<String, WeaponStrategyEffect> map = new LinkedHashMap<>();
        for (WeaponStrategyEffect effect : values()) {
            map.put(effect.id, effect);
        }
        BY_ID = Collections.unmodifiableMap(map);
    }

    private final String id;
    private final WeaponKind targetWeapon;
    private final WeaponUpgradeOption.Stat stat;
    private final double amount;
    private final String description;

    WeaponStrategyEffect(String id, WeaponKind targetWeapon,
                         WeaponUpgradeOption.Stat stat, double amount, String description) {
        this.id = id;
        this.targetWeapon = targetWeapon;
        this.stat = stat;
        this.amount = amount;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public WeaponKind targetWeapon() {
        return targetWeapon;
    }

    public WeaponUpgradeOption.Stat stat() {
        return stat;
    }

    public double amount() {
        return amount;
    }

    public String description() {
        return description;
    }

    public static Optional<WeaponStrategyEffect> find(String cardId) {
        if (cardId == null) {
            return Optional.empty();
        }
        String key = cardId.trim();
        WeaponStrategyEffect direct = BY_ID.get(key);
        if (direct != null) {
            return Optional.of(direct);
        }
        // 兼容成员 D 标准策略卡目录的 6 张武器卡（S01-S03 / B01-B03）
        return switch (key) {
            case "S01" -> Optional.of(SWORD_ATTACK_UP);
            case "S02" -> Optional.of(SWORD_RANGE_UP);
            case "S03" -> Optional.of(SWORD_SPEED_UP);
            case "B01" -> Optional.of(BOW_SPEED_UP);
            case "B02" -> Optional.of(BOW_CRIT_UP);
            case "B03" -> Optional.of(BOW_ATTACK_UP);
            default -> Optional.empty();
        };
    }

    public static Collection<WeaponStrategyEffect> all() {
        return BY_ID.values();
    }
}
