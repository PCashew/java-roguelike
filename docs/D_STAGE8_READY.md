# 成员 D · 第八阶段开发准备

依据 v1.2《Java大作业_精简改编总纲与四人接口协议》、本次会话已确认的补充修订、阶段一至七开发记录和提交 622e239。仓库没有单独的最新补充协议定稿文件。下表按已落实的调用签名整理；早期文档的“尚未实现”只代表当时进度。验收范围限本分支，其他成员未合入的代码不在检查范围。

8.2 更新见[精英分层与初始刻印](D_STAGE8_INSCRIPTIONS.md)。新局重新装配已确认。卡池规则与独立付费替换记录在表 01、02，正式 39 张卡数据尚未提供。

## 8.2 后续独立增量

[游戏规则与试玩数值](D_STAGE8_DESIGN.md)为后续补充依据。早期模板中“待提供”的卡表和商品数据已在该稿列出，模板保留供协作填写。

- 本轮确认并实现特殊房间分层。保留入口、Boss、总配额、自由探索与 Route-A 拓扑。
- 新增价格、倍率与上限仅为首轮试玩数值。本轮未接入 39 张卡、经济、强化、药水随身库存、休息房和行商商品调整。
- 待团队确认的内容包括药水背包归属、恢复失败语义、空店回蓝、挑战卡等级占位、候选不足处理和新增效果参数。文档中的执行方建议不代表其他成员已经提供实现。

## 交付入口

| 填写或使用对象 | 文件 |
|---|---|
| 全组先定内容 | [01 策略与卡池](D_STAGE8_CARDS.md) · [02 强化商品](D_STAGE8_SMITH.md) · [03 行商商品](D_STAGE8_MERCHANT.md) |
| 房间及协作 | [04 房间奖励和特殊事件](D_STAGE8_EVENTS.md) · [05 A/B/C 接口对照](D_STAGE8_PORTS.md) |
| 实现准备 | [九个界面调用清单](D_STAGE8_UI.md) · [逐文件规模与简化建议](D_STAGE8_SIZE.md) |

## 需求覆盖

状态按交付物拆分。① 已完整实现 D 的约定职责。② 核心可用，仅有测试数据。③ 已有调用契约，等其他成员。④ 尚未实现。⑤ 设计待团队确认。

| 状态 | 需求 | 当前证据与边界 | 下一步 |
|---|---|---|---|
| ① | 三小层、18 房、Route-A | RoomGraph、DungeonGenerator、DungeonMap、DungeonPreview；3×6、固定入口与最终 Boss、显式连接、统一配额，正式资源已接入 | 保留路线回归，不新增布局 |
| ① | 地图服务与只读状态 | IDungeonService、DungeonService、DungeonRuntime、DungeonSnapshot；相邻进退、战斗封门、访问序号、事件打开和完成、传送、结束、行商临时封门 | UI 读取快照，避免重复维护状态 |
| ① | 房间奖励协调 | onRoomCleared、claimRoomReward、registerCurrentEliteReward；重复防护、精英资格驻留、异常停转 | A 真实金币见③ |
| ① | 选卡与联动 | StrategyOfferGenerator、SynergyState；挑战 0～5、两类单选、全局获取、按武器激活、双待保底、刻印同步、单卡复查 | 沿用固定候选，勿让关闭触发重抽 |
| ① | 批次提交 | StrategyPreparation、PreparedStrategyBatch；双方准备，依次应用，失败逆序回滚与重试 | 真实效果见③ |
| ① | 铁匠交易 | ShopAndSmithService；锁定武器、购物车、预览、整单扣费、零消费结束、离房失效、交易中禁止提前结束 | 价格和属性见②③ |
| ① | 行商流程 | MerchantService、MerchantEncounter；请求去重、连续不足、挑衅、空店、死亡快照、生成重试、清场及策略球确认顺序 | 真实实体由 A 接入 |
| ② | 正式策略目录 | StrategyCatalog 可校验和查询；正式资源中只有地图，测试卡仅供测试 | 填 01，落实六组联动、普通池、挑战池、固定五项 |
| ② | 铁匠商品 | UpgradeCatalog.Option 只含 ID、单价、武器限制，现仅测试实例 | 填 02，C 按 ID 实现强化 |
| ② | 行商商品与金币包 | MerchantCatalog.Item 有药剂与策略校验，掉落金币由构造传入，无正式值 | 填 03、04 |
| ③ | A 引擎、资源、实体 | GoldAccount、MerchantEncounter.World、MerchantResources 和金币回调已就位 | 联调真实扣费、生命、Boss、拾取与清场 |
| ③ | B/C 效果和武器 | StrategyBatchPreparer、面板刷新回调、WeaponUpgrades、刻印查询与通知 | 填 05，验证四维、实际属性、回滚、精度 |
| ③ | 回满法力 | v1.2 规定进入商店和篝火调用 C.restoreFullMana()；本仓库尚无真实调用 | A/C 按真实进入接线，不按重开界面触发 |
| ① | IStrategyService 正式接口 | 已由 StrategyOfferGenerator 实现，批次准备仍由 StrategyBatchPreparer 负责 | 使用原有八个方法 |
| ① | 免费刻印流程 | 剑弓主槽、开局挑战、首传后剑弓副槽 | A/B/C 正式接入见 05 |
| ④ | 正式目录实例与装配 | 有三类目录构造器，无正式内容初始化入口。Markdown 不会被游戏自动读取 | 内容冻结后创建目录，逐武器验证候选数量和交叉引用 |
| ④ | REST 交互 | 地图只认 REST 打开、完成事件；无实际交互和结算 | 先定条件，再接已有事件 |
| ④ | 真实新局装配 | 已有每局装配示例与同局检查，未见正式游戏启动器 | A 接入[示例](D_MAP_STAGE7_PART2.md)，新局替换整套服务 |
| ④ | 临时协议替换 | 六个类型位于 src/d-contracts/java | 正式类型合入后移除对应临时来源，独立回归 |
| ④ | JavaFX | 当前仅控制台地图预览，没有九个游戏界面及 JavaFX 依赖 | 先按接入清单核对操作和返回，暂不加依赖 |
| ⑤ | 内容与表现 | 未定的逐卡数值、普通商品价格、强化增量及上限、库存、限购、休息交互、空店回蓝适用性、地图可见性等 | 各表逐项签认，美术和尺寸暂缓 |

## IStrategyService 整合边界

以下列出现有接口及相关商店入口。v1.2 早期无参抽卡和 selectPentagramCard 已由奖励编号及统一选卡替代。

| 使用者 | 现有方法 | 返回 |
|---|---|---|
| 挑战 | openStartingChallengeOffer() / selectStartingChallenges(String offerId, Set<String> cardIds) | StrategyOffer / ActionResult |
| 普通五芒星 | drawPentagramFive(String rewardId) | StrategyOffer |
| 两类单选 | selectStrategyCard(String offerId, String cardId) | ActionResult |
| 行商拾取 | onMerchantStrategyOrbPickedUp(String encounterId) | StrategyOffer，由商店入口核实战斗归属后转交 |
| B/C 与展示 | getOwnedSynergies() / getPendingSynergy(WeaponKind) / getActiveSynergy(WeaponKind) | Set<SynergyType> / SynergyType / SynergyType |
| C 通知 | onInscriptionsChanged(WeaponKind) | void |

地图登记、归属检查、商店内部付款提交保留在协调层，界面不直调。接口已经提取。无需新增管理器。

## 推荐顺序

1. 团队填写 01～05，优先确定卡牌 ID、池顺序、商品 ID 与责任人。未确认值不进入游戏。
2. D 通过现有正式接口装配批准的数据。按剑弓分别验证普通、挑战、限定候选，验证商品引用和成交价格。
3. A/B/C 接入同一局，实测一条普通房→精英选卡→铁匠或行商→传送路线，再验证失败重试与回蓝。休息房按确认的规则单独验收。
4. 界面实现获准后，先小地图和可复用候选面板，再两店、提示与休息交互。继续执行 scripts/test-dungeon.ps1。
