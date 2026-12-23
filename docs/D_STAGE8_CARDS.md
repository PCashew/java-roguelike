# 01 正式策略卡表

对应 core.dungeon.StrategyCard。每张卡一行，可复制占位行。“待确认”不能作为配置值，null 表示明确无此限制。D 维护 ID、分类、卡池、文案，团队填写各卡稀有度，B/C 核对效果与范围。责任列仅用于协作。

| id String | name String | category StrategyCategory | rarity int 1–4 | description String | elementType ElementType? | synergyType SynergyType? | weaponRestriction WeaponKind? | effectOwner EffectOwner | effectScope EffectScope | 责任 |
|---|---|---|---|---|---|---|---|---|---|---|
| 待确认 | 腐败爆燃 | 待确认 | 待确认 | 红莲爆破引爆剩余毒伤，触发无视防御与负抗性的全屏毒火连爆 | null | POISON_FIRE | null | B | 待确认 | D/B |
| 待确认 | 神经电解 | 待确认 | 待确认 | 闪电链传染同层数剧毒与强酸融甲 | null | POISON_ELECTRIC | null | B | 待确认 | D/B |
| 待确认 | 泣血兵刃 | 待确认 | 待确认 | 每削减 1 点物防拓宽物理处决阈值，增量待确认 | null | POISON_PHYSICAL | null | B | 待确认 | D/B |
| 待确认 | 等离子超载 | 待确认 | 待确认 | 麻痹或震颤瘫痪目标受到红莲爆破必暴击并触发二次电磁脉冲 | null | FIRE_ELECTRIC | null | B | 待确认 | D/B |
| 待确认 | 熔火重击 | 待确认 | 待确认 | 拔刀次元斩或处决斩杀命中灌注 50 层火种 | null | FIRE_PHYSICAL | null | B | 待确认 | D/B |
| 待确认 | 雷霆断头台 | 待确认 | 待确认 | 震颤打断 2/3 类蓄力时补满 50% 物理处决刻度 | null | ELECTRIC_PHYSICAL | null | B | 待确认 | D/B |
| 待确认 | 待确认 | ATTRIBUTE | 待确认 | 待确认 | 待确认 | null | 待确认 | B | 待确认 | D/B |
| 待确认 | 待确认 | UNIVERSAL | 待确认 | 待确认 | 待确认 | null | 待确认 | 待确认 | 待确认 | D/B/C |
| 待确认 | 待确认 | WEAPON | 待确认 | 待确认 | 待确认 | null | 待确认 | C | 待确认 | D/C |
| 待确认 | 待确认 | CHALLENGE | 待确认 | 待确认 | 待确认 | null | 待确认 | 待确认 | 待确认 | D/B/C |
| 待确认 | 待确认 | MERCHANT_ONLY | 待确认 | 待确认 | 待确认 | null | 待确认 | 待确认 | 待确认 | D/B/C |

六组联动描述为 v1.2 摘要，未列倍率、持续时间和叠加细节待确认。单属性用 POISON、FIRE、ELECTRIC、PHYSICAL。联动用唯一 synergyType 标识，按武器双槽激活，全局获取一次。范围 PLAYER / WEAPON 与本次 StrategyOffer.targetWeapon 分开。武器限制 SWORD / BOW 或 null。MERCHANT_ONLY 禁止联动。不要把来源或保底状态写入卡牌。

## 8.2 已确认的后续规则

正式 39 张卡的 ID、分级、具体数值及效果表待提供。现有 rarity 允许 1～4，三个等级与整数的对应待确认。以下权重为单卡相对权重，不能直接当成每档的固定概率。

| 等级 | 设计方向 | 单卡相对权重 | 单卡获取上限 |
|---|---|---:|---:|
| 普通 | 主要强化数值 | 5 | 3 |
| 稀有 | 主要强化数值 | 3 | 2 |
| 史诗 | 主要改变战斗机制 | 2 | 史诗机制卡 1 |

属性策略匹配剑或弓任一现有刻印，武器策略匹配候选固定目标。挑战第一版只在开局出现，商人限定保持固定五选一，双属性联动本局全局唯一。已有武器限制、联动和限定候选机制继续生效。权重、叠加、属性匹配过滤和正式卡表本轮未开发，仍按既有目录洗牌。设计卡池时须考虑过滤及达到上限后候选数量。

## 目录顺序与验收

| StrategyCatalog 输入 | Java 类型 | 已确认 | 待填写 | 责任 |
|---|---|---|---|---|
| cards | List<StrategyCard> | ID 唯一，挑战按 CHALLENGE 检索 | 完整定义待确认 | D、B、C |
| normalIds | List<String> | 显式引用，排除联动和商人限定，当前洗牌取样 | ID 清单待提供，第一版挑战仅开局出现 | D、团队 |
| merchantIds | List<String> | 固定五项增伤，限定类，顺序不洗牌 | ①待确认 ②待确认 ③待确认 ④待确认 ⑤待确认 | D、B/C |

分别对剑和弓检查过滤后普通池无保底时至少五张，保底时至少四张加对应联动，挑战至少五张，商人限定恰好五张。所有池内 ID 不重复。普通保底仅当前武器符合条件时占第一位，概率 100%。
