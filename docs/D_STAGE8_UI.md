# 第八阶段 · JavaFX 界面接入清单

本页描述后续调用关系，不引入依赖。地图入口使用 IDungeonService，两店使用 IShopAndSmithService。策略方法现位于 StrategyOfferGenerator。界面向 A 的逻辑线程提交操作，结果返回后用只读快照更新界面。线程转交方式由 A 对接。美术、窗口尺寸、迷雾与房型可见性均未确定。

| 界面 | 读取数据 | 用户操作与调用 | 返回与验收 |
|---|---|---|---|
| 右上角小地图 | getSnapshot() 的 currentStage()、currentRoom、map、states、doorsLocked、portalOpen、actCompleted | 按 getRooms() 的 x/y 排列，按 getGraph(stage).getNeighbors(id) 连线。点击相邻房 enterRoom(target)，传送用 useFinalPortal(currentRoom) | 仅成功更新位置，失败显示 reason；返回也校验相邻。不按坐标补边，不要求全探索。跨层重取快照，Boss 完成后交给 A |
| 开局挑战多选 | 剑弓主槽完成后 openStartingChallengeOffer() 的 offerId、cards、targetWeapon | 勾选 0～5 张，selectStartingChallenges(offerId, Set<String>)，跳过传空集合 | 成功关闭，失败保留同批候选。关闭面板不自动提交空集合 |
| 五芒星 | 快照 pendingEliteRewards 的 RoomRef → rewardId，drawPentagramFive(rewardId) | 按 cards 原顺序展示，guaranteedSynergy 对应首项；selectStrategyCard(offerId, cardId) | 成功刷新待选列表。刻印变化仅影响相关选择合法性，失败不重抽。允许离房后从列表继续 |
| 铁匠购物车 | 选定 WeaponKind，目录 optionsFor(kind)，getCartItems()、getGold()、getBlacksmithPreview() | openBlacksmith(kind)，previewAddUpgrade / previewRemoveUpgrade(optionId)，commitBlacksmithCart()，清空 cancelBlacksmithCart()，退出 finishBlacksmith() | 预览为空禁付，非空显示 weaponPreview.before/after、totalCost、reason，按 canCommit 启用。失败保单，成功重读。已扣费后刷新异常禁止重付；零消费可结束 |
| 行商购买 | openMerchant(room) 后读 getMerchantStatus()、getGold()、MerchantCatalog.items() | 每个新点击 tryBuyMerchantItem(itemId, requestId)，重投复用同一 ID；closeMerchant() 隐藏，finishMerchant() 正常结束 | 按下表处理 PurchaseState。重新打开从状态恢复。实际离房成功后由 A 通知 onMerchantRoomLeft(previous) |
| 挑衅确认框 | MerchantStatus.state、visible、insufficientGoldCount | 确认 triggerMerchantBossFight()，取消 cancelMerchantBossPrompt() | 等待时不继续累计或结束交互。取消清零；开战成功切战斗，失败重读状态。死亡、掉落及清场由 A 通知 |
| 休息房 | RoomRef、RoomType.REST、currentState() | onRoomEventOpened(room, REST)；仅在已确认的交互条件满足后 onRoomEventCompleted(room, REST) | 打开及隐藏都不完成。具体按钮与结算条件待确认，暂不接成功回调。进入回满法力由 A/C 联调 |
| 空商店提示 | openMerchant(room) 成功，确认当前 room、visible、shopsClosed 和 CLOSED，不能只看 CLOSED | 提示后 finishMerchant() | 由服务完成 EMPTY_SHOP，不直接伪造地图事件。成功刷新传送状态，最终商店可正常结算 |
| 商人限定候选 | A 先核实拾取，调用 shop.onMerchantStrategyOrbPickedUp(encounterId) 获取 StrategyOffer | A 取得非空结果后才确认拾取。按固定顺序展示，调用策略 selectStrategyCard(offerId, cardId) | 空结果保留球。按编号复用候选，关闭保留原 offer，不套普通保底。选择成功一次后关闭 |

## 8.2 免费刻印选择
主副槽共用一份选择面板，根据 [InscriptionSelection 阶段表](D_STAGE8_INSCRIPTIONS.md)读取目标武器、槽位、选项和成功数。隐藏不提交。第二层入口先选副刻印再开战。真实进入与战斗启动由 A 区分。

## 返回处理与复用

| 返回 | 界面动作 |
|---|---|
| ActionResult | 查 success()，失败展示 reason()，按服务状态恢复控件。严重结算、回滚失败或付款结果不明交给 A 停止相应流程，禁止自动重试 |
| StrategyOffer 为 null | 不展示假卡。核对资格、完成状态或卡池配置，不擅自标记已领取。旧 offer 是值快照，提交后以服务结果为准 |
| SUCCESS | 刷新余额和实际资源，界面不再发放商品 |
| INSUFFICIENT_GOLD | 显示不足并读取服务计数；只有有效商品余额不足累计。成功、取消挑衅及离房清零，单纯隐藏保留 |
| PROMPT_PROVOKE_BOSS / AWAITING_CONFIRMATION | 按当前状态打开或恢复同一确认框，禁止重复弹出 |
| SHOP_CLOSED / INVALID_ITEM / UNAVAILABLE | 分别检查营业状态、商品目录、交互可用性；不能把历史请求自动当成新点击 |

- 共用卡片列表、目标武器提示和选择结果显示。挑战仅在本地保存勾选 ID，两个五选一共用单选提交。卡牌文案来自 StrategyCard，不在界面计算效果。
- 两店共用商品行、金币栏、错误提示和提交中禁用状态。行商点击直接购买，铁匠加减仅预览，不能共用付款按钮逻辑。
- 共用提示框和关闭操作外观，分别绑定隐藏、取消、确认、结束。小地图及事件面板共用同一份最新地图快照。可读到房型不代表已决定向玩家显示。
- 商品目录由装配方提供只读查询，商店接口本身未提供完整商品列表。商人球候选在拾取后由本局界面保留引用，当前地图快照只列精英资格，未定义跨存档恢复。
