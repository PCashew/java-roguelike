# 成员 D 第四阶段第三部分 · 策略选择和批次回滚

## 接入方式

每局在同一游戏逻辑线程使用一个 `StrategyOfferGenerator`。[第二部分](D_STRATEGY_STAGE4_PART2.md)列出了依赖顺序。原七参数构造方法只能返回提交是否成功，无法撤销部分效果。已将仓库内调用迁移到九参数构造方法。五参数预览入口仍可生成候选，无法提交非空选择。

```java
new StrategyOfferGenerator(catalog, dungeon, currentWeapon, merchantRewardAvailable, random,
    c::getInscription, b::prepareStrategyBatch, c::prepareStrategyBatch, b::rebuildBakedStats)
```

上述为装配示意。仓库尚无 B/C 的真实批次或面板实现。测试替身仅在 `src/test/java` 记录卡牌 ID，并用独立的模拟属性和面板缓存验证回滚，不提供正式数值或效果。

## 选择与完成

- 普通五芒星与行商策略球调用 `selectStrategyCard(String offerId, String cardId)`。
- 开局调用 `selectStartingChallenges(String offerId, Set<String> cardIds)`。从原五张中选 0～5 张。空集合完成跳过，不调用 B/C 或刷新面板。`null` 无效。
- 两个方法都返回 `ActionResult`。检查候选编号、来源、等待状态和卡牌归属，按原候选顺序组成只读列表。普通候选复查原武器的真实刻印。过期的联动卡被拒绝，其他合法选项仍可用。切换武器不改变目标，不重抽。
- 每个 `StrategyApplication` 保存原卡和本次效果目标。`PLAYER` 传 `null`，`WEAPON` 传原候选的目标武器。效果归属见 `card.effectOwner()`。
- 生成期间拒绝嵌套提交，提交和回滚期间拒绝所有嵌套提交及新候选生成。已完成的候选不能再次提交。
- `registerCurrentEliteReward()` 在提交期间（含准备、应用、刷新与回滚）返回 `null`，不读写奖励编号表。正常情况下同一合格精英房重复登记仍返回原编号。

## B/C 接口和失败处理

1. D 依次调用 B、C 的 `StrategyPreparation prepareStrategyBatch(List<StrategyApplication> selections)`。两方接收同一只读列表，只校验并保存本模块的原状态。准备期间不写入游戏状态。准备失败时返回原因且 `batch` 必须为 `null`。准备失败或抛异常前，各模块自行释放未交给 D 的临时数据。
2. 准备成功必须提供 `PreparedStrategyBatch`。没有负责的效果也提供可成功应用和回滚的空批次。双方准备成功后 D 依次调用 B、C 的 `ActionResult apply()`。批次不得提前刷新、广播通知或执行不可逆操作。重复应用不可叠加，回滚后不得重新应用。
3. 两方应用成功后，D 记录选择和完成状态，登记全局联动，按当前刻印同步剑弓待保底。激活状态由 `getActiveSynergy` 读取真实刻印判断。最后调用 B 的 `void rebuildBakedStats()` 一次。B 必须保证刷新失败不留下部分更新。若刷新可能先写后抛错，B 的批次快照和回滚必须同时覆盖真实属性与面板缓存。D 只调用批次和刷新方法。
4. 准备或应用返回失败时，D 恢复自身状态，逆序调用所有已成功准备的批次的 `void rollback()`。C 准备失败时只回滚 B。B 或 C 应用失败时依次回滚 C、B，包括报告失败、部分写入和尚未应用的批次。回滚必须恢复原值，重复回滚或未应用时无副作用。回滚成功后返回失败原因，原候选可重试。
5. 准备、应用、同步或刷新抛出异常时也要恢复原候选、联动和各批次，随后向调用方抛出原异常。回滚本身异常时继续尝试剩余批次，汇总为 `IllegalStateException`，保留原因为 `getCause()`，各回滚错误可由 `getSuppressed()` 查看。此时真实状态无法保证，D 停止该局精英奖励登记、候选打开和提交，A 应停止本局并报告错误。

## 验证

在项目根目录使用 JDK 21 运行 `.\scripts\test-dungeon.ps1`。`StrategyOfferGeneratorTest` 同时调用 `SynergyTest` 和 `StrategyBatchTest`。新测试覆盖混合归属、原武器绑定、跳过和多选、准备拒绝、部分写入、异常、逆序恢复、回调重入、重试、刷新以及回滚本身失败。

专项测试还覆盖精英房奖励登记重入、严重错误后的登记拦截、准备结果的双向约束和面板写入后抛错。模拟属性与缓存从 10 开始，应用后分别为 11、10，刷新写入后均为 11。异常回滚使两者均恢复到 10，重试成功后均为 11，重复提交不会叠加。
