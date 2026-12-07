# 成员 D：地图运行状态与房间流转

## 范围与边界

沿用已审核的静态地图、外部布局加载、三小层六房结构和大层十八房配额。本阶段没有修改 `Room`、`RoomGraph`、`DungeonMap`、`DungeonGenerator`，没有新增正式布局或 JavaFX。

已确认的 `IDungeonService` 目前仍只有协议文本，仓库内没有接口源码。本阶段新增独立的 `DungeonRuntime` 状态层，使用已确认的清空、事件和传送门方法签名；没有修改或另写一份不完整的公共服务接口。完整服务门面、奖励内容和行商服务留待后续接入。

## 类关系

```text
DungeonGenerator -> DungeonMap + RoomGraph + Room       静态数据，不变
DungeonRuntime(DungeonMap)                             当前一局运行入口
  |- current: RoomRef                                 当前房间，只能内部修改
  |- states: Map<RoomRef, RoomState>                    十八房运行状态
  |- actCompleted                                     大层是否结束
  |- grantingReward                                   防止发奖回调重入
```

`RoomRef(stage, roomIndex)`、`ActionResult(success, reason)` 和 `RoomEventType` 的结构沿用协议。`RoomState` 是只读快照，包含 `visited`、`completed`、`rewardGranted`、`eventOpened`、`eventCompleted`、`eventType`。旧快照不会随真实状态变化，外部构造一个新快照也不能替换运行器内部状态。

每次创建新的 `DungeonRuntime` 表示开始一局新的地图运行，初始化十八份独立状态，并首次进入 1-1；未清空入口战斗立即封门，不等待 A 生成敌人后再封门。

## 对外方法

| 方法 | 行为 |
| --- | --- |
| `getCurrentRoom()` | 查询当前静态房间 |
| `getCurrentRoomRef()` | 查询当前房间标识 |
| `getState(RoomRef)` | 查询指定房间的不可变运行状态 |
| `isDoorsLocked()` | 当前普通/精英/Boss 战斗未完成时为 true |
| `enterRoom(RoomRef)` | 唯一的普通切换入口 |
| `onRoomCleared(RoomRef)` | 接收 A 的可信战斗清空通知 |
| `onRoomEventOpened(RoomRef, RoomEventType)` | 记录当前合法事件打开，不完成房间 |
| `onRoomEventCompleted(RoomRef, RoomEventType)` | 校验已打开及类型一致，再完成当前事件 |
| `isPortalOpen()` | 当前为已完成的最终房且大层未结束时可用 |
| `useFinalPortal(RoomRef)` | 当前最终房完成后进入下一层 1 号房 |
| `claimRoomReward(RoomRef, BooleanSupplier)` | 发奖回调成功后才标记当前房奖励已领取 |
| `isActCompleted()` | 第三层 6 号 Boss 房清空后为 true |

修改操作返回 `ActionResult`；参数越界由 `RoomRef` 拒绝，空必填参数视为调用错误。

## 普通切换流程

```text
调用 enterRoom(target)
-> 检查大层未结束、没有正在执行的发奖回调
-> 重复请求当前房间：无副作用地返回成功，不重新进房或重置状态
-> 检查目标仍在当前小层
-> 检查当前战斗未封门
-> 检查当前房间已经完成
-> 检查 RoomGraph 中存在真实邻接边
-> 更新当前房间，首次进入时标记 visited
-> A 根据成功结果加载相应场景；返回已完成房间不重新启动战斗
```

不要求走到竞技场边缘，也不要求探索完本层所有房间。只允许第 6 房满足完成条件后通过专用传送入口跨层；不能调用普通切换直接跳到其他小层。

## 完成与事件

普通、精英和 Boss 房只接受当前房间的清空通知。D 不自行检查或猜测怪物数量，A 必须在实际清空后发通知。重复完成返回失败且不修改状态。

事件房须先打开、再结束对应业务，两个回调都要携带同一房间和事件类型。SHOP/EMPTY_SHOP 对应 SHOP 房型，SMITH 和 REST 对应各自房型。已开始的未完成事件不能用另一类型的完成通知替代。已完成事件再次打开不重置历史。

本层只校验地图能确定的房型和通知顺序；SHOP 是否已经关闭由后续行商业务判断，事件服务也必须在交易/选择/恢复等业务真正结束后才发完成通知。地图层不实现这些业务。普通隐藏窗口不调用完成通知，也没有隐藏即完成的入口。

事件未完成时虽然不是战斗封门，`enterRoom` 仍会拒绝离开，避免绕过完成条件。

## 小层与大层

- 第 1、2 小层最终房完成后，在最终房调用 `useFinalPortal`，进入下一小层 1 号战斗房并封门。
- 非最终房、未完成最终房、过期房间通知都不能使用传送门。
- 之前房间的完成和领奖记录保留，跨层不重置十八房状态。
- 第 3 小层 Boss 房完成时立即结束大层，保留当前 Boss 房供查询；没有第 4 小层或继续切换入口。
- 结束后仍允许对当前已完成房间调用一次合法的发奖回调，便于后续接入最终结算；不自行定义 Boss 奖励内容。

## 奖励状态与调用责任

房间完成与奖励领取独立。清空不会直接操作金币或策略，也不会把奖励标为已领取。`claimRoomReward(room, grantAction)` 只接受当前已完成、未领奖的房间，先验证状态再执行一次回调：

- 返回 true：记录 `rewardGranted=true`。
- 返回 false：保持未领取，允许稍后重试。
- 抛出异常：向调用方传播，保持未领取并清理重入标记。
- 已领取、未完成、非当前房间或回调重入：拒绝且不执行回调。

发奖期间拒绝再次发奖、切房、完成通知及传送操作。回调必须是原子的：false/异常不能表示已经部分发奖；具体发奖服务仍应遵守此前协议的幂等约定。这里不宣称能回滚外部已发生的副作用。

具体哪些房型有奖励、金币金额、策略资格由既定奖励业务决定。通用防重入口不表示为所有事件房新增奖励，也不擅自定义 Boss 掉落。当前测试回调只是计数或模拟成功/失败，不发真实金币。

本阶段没有新增必须领奖才能离开的条件；是否完成房间与是否领奖分别查询。

## 验证

```powershell
.\scripts\test-dungeon.ps1
```

脚本编译共享基础类型与 D 地图源码，依次运行 `DungeonGeneratorTest`、`DungeonPreviewTest`、`DungeonRuntimeTest`，继续使用 `-Xlint:all -Werror`，不引入第三方依赖。

运行测试覆盖：初次/重复进房、返回已探索房间、封门及非相邻拒绝、未完成事件禁止离开、打开不完成、类型及房间校验、重复完成防重、成功/失败/异常发奖、回调重入、快照不变性、50 次不同种子的完整三层流转、过期回调拒绝及最终 Boss 结束。测试仍仅加载 `src/test/resources` 的测试布局。

## 后续接入

- A 使用既定的战斗清空、事件生命周期通知，并在流转成功后加载场景；状态数据没有公开 setter。
- 发奖业务提供成功/失败回调。B/C 不需要为本阶段增加接口或修改实现。
- 尚未实现完整 `IDungeonService` 门面、正式布局、奖励内容、策略候选、行商计数/Boss 临时战斗、玩家资源、JavaFX。
- 行商战期间暂停最终商店传送门仍遵守已定协议，但要在后续行商模块接入真实战斗状态；本阶段不假装实现该特殊战斗。
