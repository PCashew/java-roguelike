# 第七阶段第二部分 · 地图服务与快照

`IDungeonService` 的九个方法沿用补充协议，包括 `isPortalOpen()`。`DungeonService` 不另存房间状态，流转、事件、封门和传送均委托给本局 `DungeonRuntime`。默认构造加载 route-a，指定预设及种子可重现洗牌。`actNumber` 作为快照标识，不引入额外大层或难度规则。

## 每局装配示例

以下依赖由组装方提供，参见 [行商接入](D_MERCHANT_STAGE6.md)。

```java
DungeonService service = new DungeonService("route-a", 42L);
service.initAct(1);
DungeonRuntime run = service.runtime();
MerchantEncounter encounter = new MerchantEncounter(run, world, configuredDropGold);
StrategyOfferGenerator strategies = new StrategyOfferGenerator(
    cards, run, currentWeapon, encounter::canPickUpOrb, random, c::getInscription,
    b::prepareStrategyBatch, c::prepareStrategyBatch, b::rebuildBakedStats);
IShopAndSmithService shop = new ShopAndSmithService(
    run, upgrades, gold, weapons, b::rebuildBakedStats, items, resources, strategies, encounter);
service.bindRewards(player::addGold, strategies);
IDungeonService api = service;
DungeonSnapshot snapshot = api.getSnapshot();
```

同一实例只初始化一次。新局先断开上局实体和回调，再整体新建以上对象。重复初始化会抛出 IllegalStateException，不会替换旧运行器。绑定时拒绝另一局的策略生成器。不要向界面暴露可写的 runtime。A 用同一个逻辑线程调用服务，并负责丢弃旧局的异步通知，RoomRef 自身不含局编号。

## 读取与结算

快照共享不可变 DungeonMap，读取 `map().getRooms()` 及 `map().getGraph(stage).getNeighbors(id)`。状态映射、待选精英奖励映射按快照复制。门、传送门和结束标记取自同一时刻。快照不触发抽卡，不规定显示范围。

游戏启动前绑定 A 的加金币方法及 D 的策略服务。A 仅在实际清场时调用 `api.onRoomCleared(room)` 一次。普通与精英房按小层分别发 25、29、33 金币。运行器只在发放回调正常返回后标记已发放。精英房随后登记一次资格，使用 `snapshot.pendingEliteRewards()` 中的 ID 调用 `strategies.drawPentagramFive(id)`。选卡完成后新快照不再列出，离房不要求先选卡。Boss 和行商战不发此奖励。行商战仍走专用死亡和清场接口。

未绑定时可独立运行地图，清场不冒充领奖，绑定后不补发此前独立模式的奖励。A 必须保证同步加金币成功，不能重入选卡或另行重复领奖。若 A 写入后抛错，现有 void 契约无法确认到账或撤销，必须停止并核对，不能自动重试。精英登记若在发钱后被拒绝也会抛错。真实资源模块及异常对账仍需联调。

## FIX-13 至 FIX-15 接入约束

- 地图和行商装配先调用策略生成器的 `requireSameRun` 检查运行器实例。共享目录不等于共享本局。错误装配不会占用行商绑定。
- 策略提交和回滚期间，精英清场在更新房间前拒绝。调用方须等批次成功结束或安全回滚后重新通知。正常待选奖励允许跨层。
- 若加金币抛错或到账后登记失败，D 保留并重新抛出原异常。通过 `service.runtime().rewardFailure()` 核对原因，快照仍可读取。运行器封门、关闭传送门、拒绝清场、切房和再次领奖。此时 rewardGranted 为 false 也不能据此补发。
- A 收到严重异常后须停止本局所有输入、战斗、交易和异步回调，核对实际余额与策略资格。D 无法暂停外部引擎、确认丢失响应、退款或回滚其他模块。没有自动恢复入口，勿绕过服务直接驱动原始运行器进行结算。
- 整单强化从重新预览到刷新结束期间，运行器拒绝外部完成 SMITH，异常退出也释放保护。正常退出仍调用 finishBlacksmith。原 testStaleEvent 的提前完成预期违反该生命周期，现验证拒绝、失败保单和重试。交易外事件失效仍由 testExpiredOrderPreview 验证旧单不可付款及重新打开为空。

## 验证

根目录执行 `.\scripts\test-dungeon.ps1`。RouteATest 纳入外部审核补丁的 18 组坐标和邻居断言。DungeonServiceTest 验证只读快照、同种子新局、跨层、重复通知、奖励与临时封门。保留原策略、铁匠和行商全套回归。
