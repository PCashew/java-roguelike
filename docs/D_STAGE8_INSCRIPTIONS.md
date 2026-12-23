# 8.2 精英分层与双武器初始刻印

## 地图

DungeonGenerator 依次从 2～6、2～6、2～5 随机抽取三个精英房号。三个入口为 COMBAT，第三层 6 号为 BOSS。8.2 后续独立增量按[补充策划](D_STAGE8_DESIGN.md)分配特殊房。第三层各放一间铁匠铺与行商，另各一间独立选择第一或第二层。休息房随机分布在两个不同小层。其余位置补普通战斗房，各层内洗牌。Route-A 坐标和边保持不变，仍可绕过精英房。同一新种子可重现，新旧算法的同一整数种子可能对应不同房型。

## 给 A 的装配与调用顺序

每局新建地图、真实武器、行商战、策略和商店。按[已有装配示例](D_MAP_STAGE7_PART2.md)将策略构造处的只读 c::getInscription 换成实现 InscriptionSelection.Slots 的本局对象 slots。使用同一局的 B/C 批次和 A 金币接口。旧的只读构造保留给独立策略模块，不会提供免费刻印选择，调用 inscriptions() 会明确报错。不要同时创建两份生成器。

```java
StrategyOfferGenerator strategies = new StrategyOfferGenerator(
    cards, run, currentWeapon, encounter::canPickUpOrb, random, slots,
    b::prepareStrategyBatch, c::prepareStrategyBatch, b::rebuildBakedStats);
IStrategyService api = strategies;
InscriptionSelection flow = strategies.inscriptions();
Consumer<WeaponKind> changed = api::onInscriptionsChanged;
```

将 changed 交给 C 的成功通知入口，真实绑定方式由 C 接入。仍需 service.bindRewards(player::addGold, strategies)。每局开始时四个初始槽为空，旧回调先解绑，不使用 resetForNewRun()。

| 实际阶段 | A 和界面操作 | 继续条件 |
|---|---|---|
| SWORD_PRIMARY → BOW_PRIMARY | 入口战斗暂缓。flow.choices() 免费四选一。用 flow.select(step.weapon, step.slot, element) 提交，step 来自 flow.phase() | success 后重读阶段，主槽 0；弓失败只重试弓 |
| CHALLENGE | api.openStartingChallengeOffer()，通过 api.selectStartingChallenges(offerId, cardIds) 提交。Set.of() 表示跳过 | 取得有效候选并提交成功后检查 flow.readyForBattle()。空候选不等于跳过 |
| READY（第一层） | 允许启动战斗。第一层 6 号完成后可继续探索 | useFinalPortal(room) 失败不触发选择。成功后先重读 flow.phase()，再考虑下一场战斗 |
| SWORD_SECONDARY → BOW_SECONDARY | 第二层入口暂缓开战。副槽 1 过滤各自真实主刻印，免费三选一 | 两把武器完成才返回 READY |
| READY（第二、三层） | 第二次传送后照常查询就绪状态 | 无再次发放，完成数保持 4 |

flow.completedSlots() 返回成功写入数 0～4。READY 和 CHALLENGE 不对应可写槽位，choices() 为空。选择时提交界面原先显示的武器和槽号，拒绝过期请求。副槽资格来自真实地图位置，不需要补发传送通知。A 必须在同一逻辑线程等操作返回后判断 readyForBattle()，不得提前生成敌人或发送清场。该查询只代表阶段选择就绪，地图封门、关卡结束、异常停局仍按各自规则处理。

## FIX-16 至 FIX-18 · 入口与异常

- 正式可写槽位构造时自动绑定 DungeonRuntime.bindEntranceReady，A 不要再次绑定。第一、二层入口由运行器在清场前检查就绪状态，包括直接调用运行器的情况。独立地图和只读策略预览保持原有行为。A 仍须暂停开战，收到拒绝时不能当成已结算。
- 第二层副刻印尚未完成时，新普通候选返回 null，奖励仍在 pendingEliteRewards 中。已打开的候选可按原编号取回，保留目标武器。完成选择后首次打开按当前武器计算保底。商人限定和挑战不受此抽卡限制。
- C 返回 false 时原步可重试。槽位查询、写入或成功后的 B 刷新抛异常时，原异常向上传播并保存在 flow.failure()。阶段进入 FAILED，readyForBattle() 为 false，不再提供刻印选项或允许提交。A 须停止当前局的输入和战斗，核对 C 的真实槽位与 B 的缓存，不能自动重试或按 completedSlots() 补发。
- C 明确成功后才增加完成数。B 刷新异常不撤销此步。C 抛错时实际写入情况未知，完成数仅统计已确认步骤。严重异常后普通及限定候选操作可能抛出以原错误为 cause 的异常。地图快照仍可查询，不提供本局自动恢复。

## B、C 与 D 的边界

- C 保存唯一真实槽位，提供 getInscription(kind, slotIndex) 与 equipInscription(kind, slotIndex, element)。槽 0 为主，1 为副。C 再次检查同武器不同属性，失败返回 false，不写入、不通知；成功同步通知 changed.accept(kind) 一次。剑弓允许同属性或同一组合。主副槽相同属性强度一致，具体计算由 B、C 负责。
- D 按顺序校验、调用 C 并记录成功步数。通知只同步对应武器联动。C 返回成功后 D 调一次 B.rebuildBakedStats()，A 和 C 不重复刷新。挑战效果仍走既有批次刷新。若写入后刷新抛错，停止本局核对，不能重复发放；若 C 未明确返回是否已写入，同样应先核实真实槽位。
- UI 遍历 service.getSnapshot().pendingEliteRewards() 的 RoomRef → rewardId。离房或跨层后继续用 api.drawPentagramFive(rewardId)。首次打开按当时武器与刻印判定保底，已打开复用原五张卡、原目标及原编号。选择成功后刷新快照。正常待选奖励不阻止传送。

## 回归与范围

执行 scripts/test-dungeon.ps1。DungeonGeneratorTest 覆盖 1000 个种子及全部 14 个可选位置。RouteATest 保留精确坐标、邻接、快速与完整路线。分布增量后，种子 750 用于首层 2 商店、3 铁匠、4 休息、6 精英，种子 37 用于第二层 6 商店。两种商店位置不能在正式地图中同时出现。MerchantTestMap 只供旧同层双店回归。RouteATest 用正式生成器验证 1000 个种子，每个种子分别快速通关和完整探索。外部 Audit72 若依赖旧 42 的这些位置，应在测试副本更新种子或按房型选路。

StrategyTestMap 只在测试目录复刻旧种子 1 的双精英场景，保留多奖励、回滚、保底驻留和重复领取验证。InscriptionSelectionTest 独立使用正式 Route-A 生成器，验证旧奖励首次打开或重开、跨层、同组合及不同主属性、新局隔离。测试替身不提供正式武器效果。

本轮不实现付费替换、权重、叠加、正式策略数据或 UI。后续规则见[卡表](D_STAGE8_CARDS.md)和[强化表](D_STAGE8_SMITH.md)。
