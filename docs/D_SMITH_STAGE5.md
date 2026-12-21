# 成员 D 第五阶段 · 铁匠购物车与整单强化

## 接入

沿用 v1.2 的剑弓与房间规则，铁匠方法的返回类型按最新补充协议使用 `ActionResult`。`IShopAndSmithService` 本阶段只声明铁匠业务。每局在同一个游戏逻辑线程使用一个 `ShopAndSmithService`，与地图共用同一个 `DungeonRuntime`。

- D 的 `UpgradeCatalog` 接收 `Option(optionId, unitPrice, weaponRestriction)` 列表。ID 唯一，单价为非负整数，武器限制为 `null` 时两种武器都可用。通过 `optionsFor(kind)` 查询只读列表。界面不能提供价格。
- A 通过 `ShopAndSmithService.GoldAccount` 提供 `int getGold()` 和 `boolean trySpendGold(int amount, BooleanSupplier commitAction)`。
- C 通过 `ShopAndSmithService.WeaponUpgrades` 提供 `WeaponPanel getWeaponPanel(WeaponKind kind)`、`UpgradePreview previewUpgrades(WeaponKind kind, List<UpgradeRequest> requests)` 和 `boolean applyUpgrades(WeaponKind kind, List<UpgradeRequest> requests)`。
- B 传入 `b::rebuildBakedStats`。没有在 D 内实现真实金币、武器或属性系统。两组嵌套接口仅为 D 的接入边界，可用适配对象转发。
- C 的 `UpgradeRequest`、`WeaponPanel`、`UpgradePreview` 暂放在 `src/d-contracts/java/com/roguelike/core/weapon`。脚本优先查找正式源码。C 提供同包同名正式定义后移除对应的临时声明，不要重复编译。

## 交互与预览

1. `openBlacksmith(kind)` 检查当前铁匠房和武器，调用 `onRoomEventOpened(room, SMITH)`。重复打开同一目标保留原单，切换手持武器不会改变订单目标。同一交互改选其他目标会被拒绝。
2. `previewAddUpgrade(id)`、`previewRemoveUpgrade(id)` 每次加减一件。实现类还提供带正整数数量的重载。先在副本上校验商品、适用武器、数量和总价，再由 C 只读校验非空候选订单。拒绝或溢出不会改变原单。余额不足仍可编辑。
3. `getCartItems()` 返回不可变的请求列表。`getCartTotalCost()` 重新按目录计算，`getGold()` 读取 A 的实际余额。`getBlacksmithPreview()` 按需获取最新四维、价格及是否可提交。空单展示当前面板，不可付款。交互无效、忙碌或结果不明时预览返回 `null`。
4. `cancelBlacksmithCart()` 只清空，忙碌时无操作。隐藏界面无需调用任何结束方法。`finishBlacksmith()` 放弃未付款项目并结束交互，允许零消费。首次有效结束调用 `onRoomEventCompleted(room, SMITH)`。已完成房间再次交互不重复结算。离开铁匠前应先结束交互，其他模块不应直接替铁匠调用地图完成通知。

## 付款与异常边界

`commitBlacksmithCart()` 仅接受当前交互中的非空单。锁定只读请求，复算总价，重新调用 C 预览。预览来自 C，不能代替付款时的实际余额检查或写入时的最终武器校验。

A 必须同步检查余额，足够才调用一次回调。D 在回调中复查房间和事件，转交 C 一次性应用完整列表。C 要先计算整单再写入，返回 `false` 时保证无部分变更。A 在回调成功后必须完成一次扣费并返回 `true`，中间不跨帧、不交错修改。重复、过期回调不会再次执行 C。提交期间不允许改购物车、嵌套确认或结束交互。

| 结果 | 处理 |
| --- | --- |
| 空单、非法订单、预览拒绝、余额不足或 C 返回失败 | 无扣费和强化。正常拒绝保留原单，可修改或重试 |
| 只读预览或 A 在调用 C 前抛异常 | 释放忙碌状态，异常向上传递，订单仍可用 |
| A、C 均成功 | 先清空已付款订单，再请求 B 刷新一次。下一次预览重新读取真实面板。必须重新添加商品才形成新订单 |
| B 刷新抛出运行时异常 | 抛出带原始原因的 `IllegalStateException`，说明付款已经成功。只应修复或重新刷新 B 的缓存，不能重新提交原单 |
| C 在写入阶段抛异常、C 成功后 A 抛异常，或双方结果不一致 | 结果不能可靠判定。保留异常并阻止本局铁匠继续交易，调用方应停止并核查真实状态。D 无退款或武器撤销接口，不能自动补偿 |

原子性依赖 A、C 遵守上述同步契约。若 C 部分修改后仍返回失败，或 A 在回调失败时扣款，D 无法从布尔返回值检测并恢复。B 的刷新在付款完成之后，不属于该原子操作。

## 游戏数据及验证

补充协议给出 `attack`、`attackSpeed`、`criticalChance`、`range`，分别表示攻击力、攻速、暴击率和攻击范围。第一项为 `int`，其余为 `double`，具体单位由 C 统一。v1.2 明确剑的唯一专精方向为拔刀剑·次元剑气，弓为魔导师·奥术法弓。具体属性计算、专精解锁和刻印修改由 C 负责，D 不绕过整单接口直接逐项改装。

正式商品 ID 和种类、定价、强化增量、次数上限、专精购买条件与费用仍缺正式配置。武器基础白值不作为强化增量。`BlacksmithTest` 中的选项、价格、数值、金币和模拟行为仅用于独立测试。

运行 `.\scripts\test-dungeon.ps1`，使用 JDK 21 和原有严格编译参数。覆盖前四阶段回归、购物车、双武器绑定、拒绝与重试、整数边界、重复及延迟回调、刷新异常、结果不一致和真实地图事件流转。真实 A/B/C 接入后仍需联合验证原子写入与面板刷新。
