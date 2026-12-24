# 8.6 休息房三选一

每局在第一间房间前完成装配，全部业务回调在同一逻辑线程同步执行。每个新局重新构造服务。D 不保存生命、金币、法力或刻印副本。

```java
var rest = new RestRoomService(runtime, resources, a::addGold, slots, strategies, b::rebuildBakedStats);
```

- resources 使用 8.4 MerchantResources。getResourceSnapshot() 可转发给 A.getPlayerResources()，restoreHp(BigDecimal) 正常返回表示写入成功。C 的 slots 必须与本局策略生成器使用同一对象。重复绑定或跨局装配拒绝。
- A 仅在实际进入成功后按本局 RoomRef 判断是否首次进入该 REST。首次调用 C.restoreFullMana()，再次进房、重复请求当前房间、重开界面和取消冥想均不回蓝。由 A 独占此记录，D 不调用 restoreMana。若回蓝写入结果不明，A 停局核对，不自动重试。
- 进入后用 open(room) 打开事件，用 canChoose() 判断能否选择。完成的房间重新打开不再发奖。任何直接 REST 完成通知在装配后都被拦截。独立地图未装配时保留原流程。
- rest() 读取实时快照，满血拒绝，否则恢复最大生命的 40%，以缺口封顶。searchSupplies() 发放 30 金币。执行失败查看 ActionResult.reason()。
- previewMeditation(kind, slot, null) 查询主槽 0 或副槽 1 的 choices，非法槽位或无交互返回 null。传属性再次预览，展示 before/after 的 active 与 pending，不调用会同步状态的查询。confirmMeditation(preview) 仅接受最新原对象并复查真实槽位和配对。cancelMeditation() 清除凭证，关闭选择界面时也应调用。重新打开、提交和重新预览均使原凭证失效。
- C.equipInscription() 返回 false 时保持原槽不变且不通知。成功后 C 同步通知 strategies.onInscriptionsChanged 一次，D 记录结算再调用 B 刷新一次。选择剑弓自由，槽须非空且已解锁，不得原样或同武器重复属性。冥想与铁匠共用 Pair 纯计算，凭证类型与提交入口分开，不接受外部价格或免费参数。

## 奖励与事件

RoomState.rewardGranted 表示已确认奖励生效，eventCompleted 表示地图已完成收尾。若前者为真而后者为假，禁止再次领奖。无严重异常时重新 open 只重试事件完成。奖励写入抛出异常时结果未知，不能将 rewardGranted 为假当作允许重试。刷新异常时刻印已生效，保留 rewardGranted。两类异常都通过 DungeonRuntime.rewardFailure() 保留原因并向上抛出，锁住地图流转与休息房业务，A 应停止本局并核对真实状态。读取快照失败尚未发奖。

测试使用 Route-A 和模拟 A/B/C，覆盖两房独立结算、首次进入协调、重入、凭证和事件异常。真实引擎回蓝、资源写入和武器通知仍需联调。

## 验收状态
功能完成，最终独立审核待补充。最终联调时核查奖励执行期间的地图状态保护，包括回调中切房、完成事件与异常后的状态一致性。原始 8.6 审核包保持不变。
