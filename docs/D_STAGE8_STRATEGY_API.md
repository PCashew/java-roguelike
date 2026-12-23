# 第八阶段 · 公共策略接口接入

本页更新 [准备清单](D_STAGE8_READY.md) 中 IStrategyService 的进度。8.2 的正式装配和战斗启动顺序见[刻印接入](D_STAGE8_INSCRIPTIONS.md)。

## 使用边界

[IStrategyService](../src/main/java/com/roguelike/core/strategy/IStrategyService.java) 由已有 StrategyOfferGenerator 实现。按[每局装配示例](D_MAP_STAGE7_PART2.md)创建一次生成器。保留该实例给地图和商店装配，向展示层及刻印通知方传接口引用。

```java
IStrategyService api = strategies;
Consumer<WeaponKind> changed = api::onInscriptionsChanged;
```

- 开局使用 openStartingChallengeOffer 和 selectStartingChallenges，空集合跳过。普通奖励使用地图快照中的 rewardId 调 drawPentagramFive。候选为空时不消费资格；严重异常仍按原协议处理。
- A 核验实体后调用 IShopAndSmithService.onMerchantStrategyOrbPickedUp。ShopAndSmithService 转给 MerchantService.orb，验证战斗资格后调用生成器原有同名方法。非空才确认拾取。保留生成器方法兼容已有调用，未把拾取放入新接口，避免让展示层跳过商店检查。普通与限定候选共用 selectStrategyCard。
- C 成功写入刻印后调用 changed.accept(kind)。getOwnedSynergies 表示全局已获取，getPendingSynergy 和 getActiveSynergy 分别查询指定武器的待保底与实际激活状态。
- 批次提交、精英奖励登记与商人付费辅助仍由现有 D 内部模块协调，不进入接口。没有第二份候选缓存。

## 已确认 · 每局重新装配（交接给 A）

原协议所提的原地重置与当前每局新建实例的生命周期不一致。生成器持有本局 DungeonRuntime 和行商资格回调，清空候选与联动不能替换这些绑定。DungeonService.initAct 也拒绝在同一对象上再次初始化。此次不声明或模拟 resetForNewRun()。

已确认重新装配，不需要 resetForNewRun()。当前由 A 停止旧局回调，新建地图、行商战、策略与商店，重新绑定奖励，更新接口引用及 C 的通知回调。仅静态目录可共享。旧对象不会自动切换到新局。

## 验证

运行 scripts/test-dungeon.ps1。SynergyTest.testServiceInterface 通过接口调用八个方法，检查通知先于查询生效、剑弓隔离、候选缓存共享、挑战多选及普通和行商单选。拾取资格与跨局绑定继续由既有行商和地图测试覆盖。
