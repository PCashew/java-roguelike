package com.roguelike.core.strategy;

import com.roguelike.core.common.ElementType;
import com.roguelike.core.common.SynergyType;
import com.roguelike.core.dungeon.StrategyCard;
import com.roguelike.core.weapon.WeaponKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 卡牌定义只登记一次。普通池及商人固定顺序由内容数据指定，不在代码里猜测。 */
public final class StrategyCatalog {
    private final Map<String, StrategyCard> byId = new LinkedHashMap<>();
    private final List<StrategyCard> normal;
    private final List<StrategyCard> merchant;

    /** 第八阶段正式卡表，顺序与 D_STAGE8_DESIGN.md 一致。 */
    public static StrategyCatalog standard() {
        List<StrategyCard> cards = List.of(
            new StrategyCard("U01", "锋芒", StrategyCategory.UNIVERSAL, 1, "双武器攻击白值 +2",
                null, null, null, EffectOwner.C, EffectScope.PLAYER),
            new StrategyCard("U02", "疾风", StrategyCategory.UNIVERSAL, 1, "双武器攻击速度 +10%",
                null, null, null, EffectOwner.C, EffectScope.PLAYER),
            new StrategyCard("U03", "洞察", StrategyCategory.UNIVERSAL, 1, "暴击率 +5 个百分点",
                null, null, null, EffectOwner.C, EffectScope.PLAYER),
            new StrategyCard("U04", "猛攻", StrategyCategory.UNIVERSAL, 1, "直接伤害 +8%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("U05", "致命一击", StrategyCategory.UNIVERSAL, 2, "暴击伤害倍率 +0.3",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("U06", "破甲", StrategyCategory.UNIVERSAL, 2, "物理计算忽略 3 点物防，物防最低 0",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("U07", "魔力共鸣", StrategyCategory.UNIVERSAL, 2, "魔法刻印直接伤害 +20%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("U08", "背水一战", StrategyCategory.UNIVERSAL, 3, "生命低于 30% 时直接伤害 +40%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("P01", "剧毒侵蚀", StrategyCategory.ATTRIBUTE, 2, "毒 · 剧毒持续伤害 +30%",
                ElementType.POISON, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("P02", "瘟疫使者", StrategyCategory.ATTRIBUTE, 3, "毒 · 带毒敌人死亡时产生范围毒爆",
                ElementType.POISON, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("F01", "红莲盛放", StrategyCategory.ATTRIBUTE, 2, "火 · 红莲爆破伤害 +40%",
                ElementType.FIRE, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("F02", "余烬复燃", StrategyCategory.ATTRIBUTE, 3, "火 · 红莲爆破后保留 30 层火种",
                ElementType.FIRE, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("E01", "神经震荡", StrategyCategory.ATTRIBUTE, 2, "电 · 震颤积累速度 +40%",
                ElementType.ELECTRIC, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("E02", "雷霆回响", StrategyCategory.ATTRIBUTE, 3, "电 · 闪电链结束时追加一次末目标雷击",
                ElementType.ELECTRIC, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("H01", "血刃", StrategyCategory.ATTRIBUTE, 2, "物理 · 物理刻印附加白值 +25%",
                ElementType.PHYSICAL, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("H02", "连环处决", StrategyCategory.ATTRIBUTE, 3, "物理 · 处决后给附近敌人增加处决刻度",
                ElementType.PHYSICAL, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("S01", "长锋", StrategyCategory.WEAPON, 1, "普通挥砍范围 +15%",
                null, null, WeaponKind.SWORD, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("S02", "剑影", StrategyCategory.WEAPON, 2, "普通挥砍攻击速度 +20%",
                null, null, WeaponKind.SWORD, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("S03", "残影斩", StrategyCategory.WEAPON, 3, "每第三次普通挥砍追加一次 50% 倍率挥砍",
                null, null, WeaponKind.SWORD, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("B01", "迅弦", StrategyCategory.WEAPON, 1, "射击速度 +10%",
                null, null, WeaponKind.BOW, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("B02", "精准射击", StrategyCategory.WEAPON, 2, "箭矢暴击率 +10 个百分点",
                null, null, WeaponKind.BOW, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("B03", "分裂箭", StrategyCategory.WEAPON, 3, "每第三次射击向两侧各发一支 40% 倍率箭矢",
                null, null, WeaponKind.BOW, EffectOwner.C, EffectScope.WEAPON),
            new StrategyCard("L01", "腐败爆燃", StrategyCategory.ATTRIBUTE, 4, "红莲爆破引爆剩余毒伤，触发无视防御与负抗性的全屏毒火连环炸。",
                null, SynergyType.POISON_FIRE, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("L02", "神经电解", StrategyCategory.ATTRIBUTE, 4, "闪电链为受击目标传播同层剧毒和强酸融甲。",
                null, SynergyType.POISON_ELECTRIC, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("L03", "泣血兵刃", StrategyCategory.ATTRIBUTE, 4, "每削减 1 点物防，拓宽物理处决触发阈值。",
                null, SynergyType.POISON_PHYSICAL, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("L04", "等离子超载", StrategyCategory.ATTRIBUTE, 4, "麻痹或震颤瘫痪目标受到红莲爆破时必暴击，并触发二次电磁脉冲。",
                null, SynergyType.FIRE_ELECTRIC, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("L05", "熔火重击", StrategyCategory.ATTRIBUTE, 4, "拔刀次元斩或处决命中时灌注 50 层火种。",
                null, SynergyType.FIRE_PHYSICAL, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("L06", "雷霆断头台", StrategyCategory.ATTRIBUTE, 4, "震颤打断 2/3 类蓄力瞬间，补充 50% 处决刻度。",
                null, SynergyType.ELECTRIC_PHYSICAL, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("C01", "玻璃大炮", StrategyCategory.CHALLENGE, 3, "直接伤害 +40%；受到伤害 +30%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("C02", "狂战士", StrategyCategory.CHALLENGE, 3, "攻速 +35%；攻击白值 −15%",
                null, null, null, EffectOwner.C, EffectScope.PLAYER),
            new StrategyCard("C03", "赌徒", StrategyCategory.CHALLENGE, 3, "暴击率 +25 个百分点；非暴击直接伤害 −30%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("C04", "孤注一掷", StrategyCategory.CHALLENGE, 3, "暴击伤害倍率 +1.0；暴击率 −10 个百分点",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("C05", "重器", StrategyCategory.CHALLENGE, 3, "攻击白值 +40%；攻击速度 −25%",
                null, null, null, EffectOwner.C, EffectScope.PLAYER),
            new StrategyCard("C06", "元素契约", StrategyCategory.CHALLENGE, 3, "魔法刻印直接伤害 +50%；物理伤害 −35%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("M01", "星界之力", StrategyCategory.MERCHANT_ONLY, 4, "直接伤害 +35%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("M02", "万象崩灭", StrategyCategory.MERCHANT_ONLY, 4, "魔法刻印直接伤害 +65%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("M03", "神罚", StrategyCategory.MERCHANT_ONLY, 4, "暴击伤害倍率 +1.2",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("M04", "破军", StrategyCategory.MERCHANT_ONLY, 4, "物理伤害 +60%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER),
            new StrategyCard("M05", "猎王", StrategyCategory.MERCHANT_ONLY, 4, "对精英怪和 Boss 的直接伤害 +70%",
                null, null, null, EffectOwner.B, EffectScope.PLAYER)
        );
        List<String> ordinary = new ArrayList<>();
        List<String> limited = new ArrayList<>();
        for (StrategyCard card : cards) {
            switch (card.category()) {
                case MERCHANT_ONLY -> limited.add(card.id());
                case UNIVERSAL, WEAPON, ATTRIBUTE -> {
                    if (card.synergyType() == null) ordinary.add(card.id());
                }
                case CHALLENGE -> { /* 按分类独立抽取 */ }
            }
        }
        return new StrategyCatalog(cards, ordinary, limited);
    }

    public StrategyCatalog(List<StrategyCard> cards, List<String> normalIds, List<String> merchantIds) {
        Set<SynergyType> synergies = new HashSet<>();
        for (StrategyCard card : cards) {
            if (byId.putIfAbsent(card.id(), card) != null) {
                throw new IllegalArgumentException("Duplicate card ID: " + card.id());
            }
            if (card.synergyType() != null && !synergies.add(card.synergyType())) {
                throw new IllegalArgumentException("Duplicate synergy: " + card.synergyType());
            }
        }
        normal = resolvePool(normalIds, false);
        merchant = resolvePool(merchantIds, true);
        if (!merchant.isEmpty() && merchant.size() != StrategyOffer.SIZE) {
            throw new IllegalArgumentException("Configure exactly five merchant cards or leave the pool empty");
        }
    }

    private List<StrategyCard> resolvePool(List<String> ids, boolean merchantOnly) {
        List<StrategyCard> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : ids) {
            StrategyCard card = byId.get(id);
            if (card == null || !seen.add(id)) {
                throw new IllegalArgumentException("Unknown or duplicate pool entry: " + id);
            }
            // 联动只走保底，挑战独立抽取，传说不参与普通权重。
            if (card.category() == StrategyCategory.CHALLENGE || (!merchantOnly && card.rarity() == 4)
                || card.synergyType() != null || (card.category() == StrategyCategory.MERCHANT_ONLY) != merchantOnly) {
                throw new IllegalArgumentException("Card in wrong pool: " + id);
            }
            result.add(card);
        }
        return List.copyOf(result);
    }

    public StrategyCard getById(String id) {
        return byId.get(id);
    }

    public List<StrategyCard> findByCategory(StrategyCategory category) {
        return byId.values().stream().filter(card -> card.category() == category).toList();
    }

    public StrategyCard findSynergy(SynergyType synergy) {
        Objects.requireNonNull(synergy, "synergy");
        for (StrategyCard card : byId.values()) {
            if (card.category() != StrategyCategory.MERCHANT_ONLY && card.synergyType() == synergy) {
                return card;
            }
        }
        return null;
    }

    public List<StrategyCard> candidatesFor(StrategySource source, WeaponKind weapon) {
        Objects.requireNonNull(weapon, "weapon");
        List<StrategyCard> pool = switch (source) {
            case NORMAL -> normal;
            case STARTING_CHALLENGE -> findByCategory(StrategyCategory.CHALLENGE);
            case MERCHANT_ONLY -> merchant;
        };
        return pool.stream().filter(card -> card.synergyType() == null && card.supports(weapon)).toList();
    }
}
