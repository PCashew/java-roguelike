# 02 铁匠铺强化商品表

## 已确定，留待后续开发

付费替换刻印每次 20 金币，仅可替换已经解锁的槽位，独立确认和付款，不加入强化购物车。不提供卸下或主副槽交换。开局和第一次跨层的初始刻印免费。以下常规强化商品的单价、数值和上限仍待确认。

每种商品一行。前三列对应 UpgradeCatalog.Option。D 维护目录，团队确认价格，C 按 optionId 确定合法性与属性计算。其余为策划备注，不向 Java 构造器传入。

| optionId String | unitPrice int | weaponRestriction WeaponKind? | 方向 String | 增量及单位 | 上限 int | 库存及限购 | 责任 |
|---|---|---|---|---|---|---|---|
| 待确认 | 待确认 | 待确认 | 普通强化项目待确认 | 待确认 | 待确认 | 待确认 | D/C |
| 待确认 | 待确认 | SWORD | 拔刀剑 · 次元剑气，挥砍同步穿透剑气 | 待确认 | 待确认 | 待确认 | D/C |
| 待确认 | 待确认 | BOW | 魔导师 · 奥术法弓，消耗法力发射属性箭 | 待确认 | 待确认 | 待确认 | D/C |

专精方向已定，是否作为可购买条目、前置与重复购买处理待确认。专精方向唯一不等于商品限购一次。商品编号唯一非空，单价非负，null 表示双武器通用。价格未知不可填 0。库存、限购和额外概率均待确认，现有 Option 无这些字段。

| 对照类型 | 当前字段 | 已定 | 待填写 | 责任 |
|---|---|---|---|---|
| UpgradeRequest | String optionId、int quantity | 正数量，价格不由界面传递 | 目录映射待确认 | D/C |
| WeaponPanel | int attack、double attackSpeed、double criticalChance、double range | 临时四维快照 | 单位、暴击显示尺度、每档变化待确认 | C |
| UpgradePreview | boolean valid、String reason、WeaponPanel before / after | 整单只读预览 | 正式运算及失败说明 | C |
| SmithPreview | WeaponKind targetWeapon、UpgradePreview weaponPreview、int totalCost、boolean canCommit、String reason | 绑定打开时目标 | 正式联调 | D |

v1.2 剑基础白值 19、倍率 1.0，弓 17、1.1。基础值不作为强化增量，倍率不能直接填攻速。
