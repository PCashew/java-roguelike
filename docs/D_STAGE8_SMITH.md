# 8.5 铁匠铺强化、专精与刻印重铸

通过 UpgradeCatalog.standard() 加载正式试玩目录。第五阶段交易保护继续适用。

| 编号 | 项目 | 每次提升或效果 | 单价 | 每把武器上限 |
|---|---|---|---:|---:|
| SM01 | 武器锻造 | 攻击白值 +3 | 25 | 5 次 |
| SM02 | 轻量改造 | 攻击速度 +10% | 25 | 4 次 |
| SM03 | 精密打磨 | 暴击率 +5 个百分点 | 30 | 4 次 |
| SM04 | 延伸改造 | 攻击范围 +10% | 20 | 3 次 |
| SM05 | 剑专精 | 拔刀剑·次元剑气 | 80 | 1 次 |
| SM06 | 弓专精 | 魔导师·奥术法弓 | 80 | 1 次 |

## 强化与专精

openBlacksmith(kind) 固定目标。getUpgradeOptions() 返回五个只读 Entry。option 包含商品资料，purchased 读自 C，inCart 来自购物车，remaining 为上限减去两者。canAdd 和 reason 表示数量资格，不因余额不足禁用。实际加购还须通过 C 的整单预览。旧三参数 Option 供无显式上限的测试目录使用。

previewAddUpgrade 和 previewRemoveUpgrade 编辑，getBlacksmithPreview 返回四维，commitBlacksmithCart 整单提交。在加购、确认及付款回调均检查次数。SM01～04 通用，SM05 仅剑，SM06 仅弓。专精无前置，可混单，改装不可撤销，次数表示专精状态。保留强化、刻印和联动。

## 刻印重铸

正式装配使用 ShopAndSmithService 原九参数后追加第十个参数 InscriptionSelection.Slots，与本局策略生成器传入同一槽位适配实例。旧构造器仍可强化，未接线时不能重铸。

- 购物车非空请先结算或清空。previewReforge(slot, null) 查询 choices，再指定属性重新预览。无交互返回 null。非法方案不可确认。第一层只能覆盖已领取主槽，第二层完成副槽选择后允许覆盖两个已占用槽。禁止原样、同武器重复、卸下和交换。
- before 和 after 展示主副槽、active 及 pending。Pair.of 和 alternatives 为可复用的纯计算，不开放免费写入。初始选择仍免费。
- confirmReforge 接收最新预览原对象。重新预览、编辑购物车、离房或提交后旧凭证失效。重试先重新预览。确认和付款回调均复查目标、刻印、槽位资格、余额及交互。独立扣费 20 金币。保留原候选和全局获取记录，全部失效时沿用原主动重抽流程。

## 联调边界

- A 提供 getGold 和 trySpendGold。同步回调期间可读扣款前余额，成功才扣一次。不得吞掉异常或交错写入。
- C 提供 getUpgradeCount(kind, optionId)、getWeaponPanel、previewUpgrades 及 applyUpgrades。真实次数只由 C 保存，整单复核上限并一次提交，false 时完全不变。C 执行剑气和属性箭等真实专精行为。
- C 通过 Slots.getInscription 读取实际刻印。equipInscription 支持覆盖，失败不得写入或通知。成功同步通知 strategies::onInscriptionsChanged 一次，不扣费、不刷新。D 沿用该通知同步保底及实际激活。
- B 提供 rebuildBakedStats，D 在扣费成功后调用一次。刷新失败交易已提交，不可重付。写入异常或付款结果不明时锁定交易，由 A 停局核对。

测试模拟采用剑弓白值 19、17。倍率 1.0、1.1 不是攻速。攻速、范围各按基础值乘 (1 + 0.10 × 对应次数)。暴击率用 0～1，每次加 0.05，建议封顶 1.0。实际单位、策略叠加与最终上限由 B/C 联调。
