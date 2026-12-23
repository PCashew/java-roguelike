# 8.4 星界行商接入

本说明更新第六阶段的购买即恢复规则及早期商品模板。正式交易使用同一套 MerchantService。

## 每局装配

- cards = StrategyCatalog.standard()。策略生成器与 MerchantCatalog.standard(cards, new Random(seed)) 必须共享 cards。货架使用独立随机源，避免改变抽卡随机序列。每局重新创建运行器、服务和随机源。
- 使用 new MerchantEncounter(dungeon, world) 启用 100 金币掉落。带金额的构造器仍供测试。粒子仍由 A 在拾取时恢复，不走背包。商店、篝火实际进入时由 A 协调 C 的 restoreFullMana()，本阶段没有接入引擎，不在打开或购买时触发。
- 传入 ShopAndSmithService 原行商构造器。固定商品列表构造器用于测试，购买及使用规则与正式货架一致。MerchantCatalog.items() 只读固定配置，界面应查服务快照。

## 货架与交易

openMerchant(room) 成功后调用 getMerchantShelf()。列表及元素不可修改，关闭界面或空店返回空列表。正常店六个位置，空位 item 和 card 均为 null。item 提供 ID、类型、单价，策略以卡 ID 为商品 ID。card 提供品质。JavaFX 按钮使用 setDisable(!slot.canAttemptPurchase())。canBuy() 仅用于展示当前是否能成交。仅缺金币时仍可点击，每次新点击传入新的 requestId，连续五次有效缺钱触发挑衅。余额、库存、刻印或交易状态变化后重新查询快照。禁止按中文提示判断资格，服务端始终校验真实状态。快照展示后仍须按交易结果更新。

1. 位置 1、2 为 HP01 和 MP01，20、15 金币，各限两瓶。位置 3、4 抽通用，5、6 抽属性，属性不足从剩余通用补位。普通、稀有、史诗按 5、3、2 无放回抽取，分别售 25、40、60。每张策略每店限一次，跨店与精英奖励共享本局上限。
2. 首次打开时先在局部数组完成生成，复查房间、访问序号和营业资格，地图事件打开成功后才按 RoomRef 发布货架并初始化出售记录。售罄不补，失去资格不换。新 UI 使用 buyMerchantSlot(slot, requestId)，每次新点击使用本局唯一编号，重投沿用编号。旧字符串接口只能表示当前交互，不能识别从未送达过的旧页面点击。跨帧必须使用带访问序号的快照入口。
3. A 的 trySpendGold 必须在同一逻辑线程先验资、同步回调一次、成功才扣款。回调中 getGold() 应可读且尚未扣款。策略走原 B/C 批次，药水在扣费成功返回后入包。A 不得吞掉异常。若回调成功后扣款结果不明，禁止重试，A 停局核对。只对仍合法的余额不足计数。
4. 已成功使用的药水不改变单店出售次数。每种最多携带两瓶。使用后重新查询背包及当前货架。

## 按键与恢复

A 在允许输入的按下边沿调用 usePotion(MerchantCatalog.Kind.HP) 或 usePotion(MerchantCatalog.Kind.MANA)，对应数字 1、2。getPotionCount(kind) 查询数量。长按、菜单、暂停、死亡限制由 A 处理。每次独立调用表示一次新使用，重入被拒绝。

装配时让 MerchantResources.getResourceSnapshot() 直接委托给既有的 A.getPlayerResources()，返回 PlayerResourceSnapshot。A 只维护原接口及唯一真实资源。A/C 在调用时同步返回真实当前值和最大值。D 使用 BigDecimal 计算最大生命的 30% 或最大法力的 50%，取与缺口的较小值。满值、无库存直接拒绝，快照查询异常时未开始恢复。restoreHp(amount) 和 restoreMana(amount) 正常返回表示成功，随后减一瓶。禁止静默拒绝。恢复抛错时无法判断写入结果，保留数量并锁定交易与使用，A 必须停局核对。D 不重复恢复、不自动补偿。B 沿用策略批次与面板刷新。
