# 成员 D 第四阶段第一部分 · 策略目录与候选

本文介绍候选生成。联动保底和单选复查见[第二部分](D_STRATEGY_STAGE4_PART2.md)。在项目根目录执行 `.\scripts\test-dungeon.ps1` 即可编译并运行前三阶段回归与本阶段测试。

## 目录和卡池

沿用成员 D 完整修订稿的 `core.dungeon.StrategyCard` 和 `StrategyCategory`，没有定义第二套 `StrategyType`。卡牌的 `effectOwner` 指定由 B 或 C 执行，`effectScope` 表示作用于玩家或武器，`weaponRestriction` 限制可用的武器种类。`StrategyOffer.targetWeapon` 在首次成功生成时固定，之后切武器不影响同一候选。

`StrategyCatalog(cards, normalIds, merchantIds)` 按唯一 ID 登记卡牌。通过 `getById`、`findByCategory`、`findSynergy` 和 `candidatesFor` 查询。目录拒绝重复 ID、同一联动的多个定义、未知或重复的池内 ID、商人限定卡混入普通池等错误。

- 普通池由内容数据指定 ID。只有被列入的挑战卡才可能混入普通池。联动卡由保底逻辑单独查询，不参与随机洗牌。商人限定卡不能携带联动。
- 开局池从挑战分类选取。普通池和开局池按目标武器过滤后洗牌取前五张。普通候选有保底时，一号位固定联动，其余四张来自普通池。当前只验证无放回抽取，未定义正式权重和挑战混入概率。
- 商人池由五个指定 ID 按给定顺序构成，未配置时可传空列表。不会随机替补或强制插入联动。
- 正式卡池尚未配置。测试类内的 18 条虚拟数据只用于验证结构和流程。

## 每局调用顺序

每局只创建一个 `StrategyOfferGenerator`，和本局 `DungeonRuntime` 一起使用。传入目录、地图运行器、当前武器读取方法、D 的行商奖励资格查询方法和随机数生成器。全部调用在同一游戏逻辑线程完成。

| 场景 | 调用方式 |
| --- | --- |
| 开局 | 开局流程调用 `openStartingChallengeOffer()`。调用 `selectStartingChallenges(offerId, cardIds)` 多选，空集合表示跳过 |
| 精英房 | D 在 `claimRoomReward` 成功返回后、离开房间前调用 `registerCurrentEliteReward()`，取得本局奖励编号。随后调用 `drawPentagramFive(rewardId)` |
| 行商策略球 | A 检查实体和拾取条件后调用 D 的 `onMerchantStrategyOrbPickedUp(encounterId)`。D 仅准备或复用候选。A 收到有效候选后才确认拾取并移除实体，返回 `null` 或抛出异常时保留实体 |

`rewardGranted` 表示房间奖励发放成功，和选卡完成相互独立。重复登记同一精英房返回原编号。编号无效、已完成、可用卡不足五张时返回 `null`。不足五张不会写入候选或消耗已有资格。关界面无需调用任何方法，重复打开复用同一只读候选。已准备的行商候选可在拾取后重新展示。

三种候选生成期间，同一 `rewardId` 的嵌套请求返回 `null`。不同奖励可以独立生成。生成失败或抛出异常时释放保护，允许重试。

普通五芒星和商人策略球通过 `selectStrategyCard(offerId, cardId)` 单选。开局多选和单选共用[第三部分的批次提交与回滚流程](D_STRATEGY_STAGE4_PART3.md)。非空选择必须接入 B/C 才能完成。

## 独立编译

仓库尚缺 `ElementType`、`SynergyType`、`WeaponKind`。D 脚本通过 `-sourcepath` 优先查找 `src/main/java`，缺失时再读 `src/d-contracts/java` 下的临时声明。临时 `SynergyType` 包含 v1.2 的刻印配对方法 `resolve`。只编译主源码目录时还需要提供这三个协议类型。团队补齐正式类型后应移除相应占位文件，避免 IDE 将同名类型重复加入编译。
