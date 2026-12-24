# 8.8 四人联调对照表

## 当前证据

D 基线 ce46995，8.6 单独提交 68f21c9。远程 main 在 d251563，只有 README 和开发文档。远程「2号提交内容」4a13d81 的 2号.zip 含 B 的 31 个主源码和 4 个测试源码。当前可见仓库未发现 A 引擎、C 武器正式实现。下表的缺失指此范围，不推断其他成员本地进度。

临时目录合编使用 B 的 ElementType、SynergyType、WeaponKind 替代同名临时类型。保留 D 临时 UpgradeRequest、UpgradePreview、WeaponPanel。不要整目录删除 d-contracts 或用旧脚本覆盖当前测试。JDK 21.0.12.1 严格编译通过，D 240107 项、B 604 项检查通过。仅证明共存及各自回归，未完成真实业务互调。未将远程 ZIP 内容写入工作区。

## 每局装配顺序

1. A 创建本局玩家资源、武器和 B 的 DamagePipeline。装配端让金币读写与 addGold 指向同一余额，让 slots、upgrades、Host 的查询指向同一套武器。不能把 DemoRun 放入正式启动流程。
2. 创建一次 core.dungeon.RunServices，依次传 act、seed、gold、addGold、resources、world、currentWeapon、slots、upgrades、prepareB、prepareC、syncActive、rebuildBakedStats。使用 Route-A，四项结果 map、cards、shop、rest 共享一个运行器和正式策略目录。无需再次 initAct 或 bindRewards。重开局释放旧回调并新建全部实例。
3. C 接收 run.cards::onInscriptionsChanged，写入成功同步通知一次。刷新回调由 D 先对剑弓分别调用 syncActive，使用空集清掉旧激活，再调用一次 rebuildBakedStats。装配方须在这一次重算之前将 C 最新白值、动作、槽位及系数登记给 B。不要在通知里再重算。
4. A 创建 Expedition(run.map, run.cards, run.shop, run.rest, host, restart)。先完成主刻印和挑战，首次跨层完成副刻印。以 run.cards.inscriptions().readyForBattle() 判断是否可启动战斗，不能只看地图封门。
5. 由 A 推送进房、清场和资源变化事件。Expedition.refresh() 只在 JavaFX 线程按事件调用，按钮内部已刷新。禁止逐帧重建，实时 HUD 由 A 维护。现界面同步调用服务，若逻辑线程独立须先完成串行调度。演示使用同一入口和模拟外部模块，87 次操作通过。

## A · 引擎与资源

| 事项 | 状态 | 实际接入要求 |
|---|---|---|
| 地图、切房、传送 | D 可直接接入，A 缺失 | map.getSnapshot、enterRoom、useFinalPortal。界面成功后已调用 shop.onMerchantRoomLeft 和 Host.entered，不重复调用。首房由 A 初始化场景。 |
| 开战、清场 | D 可直接接入，A 缺失 | 就绪再开战，真实清场调用 map.onRoomCleared(currentRoom)，由 D 发 25/29/33 金并登记精英资格。不要直接清 runtime 或重复发钱。 |
| 金币 | 缺失 | GoldAccount.getGold、trySpendGold(int,BooleanSupplier)、IntConsumer addGold。同一余额，同步验资，最多回调一次，成功一次性扣费。 |
| 生命、法力 | 需适配，真实资源缺失 | A.getPlayerResources 可桥接 MerchantResources.getResourceSnapshot 和 Host.getResourceSnapshot。PlayerResourceSnapshot(hp,maxHp,mana,maxMana) 用 BigDecimal。A.restoreHp、C.restoreMana。B 的 CombatHealth 可读 DecimalHealthTarget，但未提供玩家恢复逻辑。 |
| 行商战 | D 可直接接入，A 缺失 | World.startMerchantBoss(room,id)，死亡后 shop.onMerchantBossDefeated(id,snapshot)，清场 shop.onMerchantBattleCleared(id)，失败 retryMerchantDrops(id)。 |
| 掉落实体 | 缺失 | World.spawnMerchantDrops 按 id 幂等。金币包、各五颗红蓝粒子、限定球。先取 shop.onMerchantStrategyOrbPickedUp(id) 非空再确认球消失，Host.orb 返回原候选。无需拾完才能离房。 |
| 药水及回蓝 | 缺失 | A 管理按键 1/2 边沿、暂停死亡及菜单限制，调用 usePotion(HP/MANA)。首次实际进入休息房按本局 RoomRef 去重调用 C.restoreFullMana，开界面不触发。商店回蓝同样由 A/C 协调。 |
| 宿主与停局 | 缺失 | Host.label、entered、orb、getResourceSnapshot 和 C 武器桥接。demoBattle 默认 false。异常、付款结果不明、runtime.rewardFailure() 或 inscriptions().failure() 非空时停止本局并核对，不自动重试。界面禁用无法替代引擎停局。 |

## B · 策略与属性

| 事项 | 状态 | 实际接入要求 |
|---|---|---|
| 公共枚举 | 可直接接入 | 已用 B 三个同名类型通过合编。避免同时把两份定义传入 javac。 |
| 激活联动、面板 | 签名可直接接入 | pipeline::syncActiveSynergies 与 pipeline::rebuildBakedStats。C 提供数据，装配方通过 DamagePipeline.registerWeaponStats 登记。BakedWeaponStats 与铁匠 WeaponPanel 含义不同。 |
| 准备 | 需适配 | CombatStrategyBatchService.prepareStrategyBatch 与 D 的 StrategyBatchPreparer 同名，但 application、preparation、batch 分属 core.combat 和 core.strategy。建议 B 接受 D 的公共类型，或在语义对齐后转换。 |
| 应用和回滚 | 已实现，需适配 | B 的 apply 返回同一 ActionResult，rollback 为 void。D 先准备双方，再 B→C 应用，失败逆序回滚含失败批次。B 需核实刷新失败后 mergedStats、已同步联动、烘焙缓存是否也恢复，当前批次只见元素强度和联动等级快照。 |
| 目标武器 | 契约冲突 | D 的 PLAYER 要求 targetWeapon=null，B 的构造及准备都拒绝 null，且先校验目标再过滤 owner。建议 B 对玩家级允许空，仅 WEAPON 要求固定目标。禁止用实时武器或固定剑凑值。 |
| 正式效果 | 部分缺失 | 见下方逐卡验证。由 B 对接真实效果及叠加，不让 D 模拟成功。 |

独立探针按 D 正式目录遍历 39 张。B 的 28 张均为玩家级，空目标在 B 构造时全部被拒。仅为隔离第二个问题，在临时探针中改传 SWORD，未用于装配代码。

- P01～02、F01～02、E01～02、H01～02、L01～06 共 14 张能准备、应用和回滚。B 当前按元素或联动统一加值，未验证逐卡描述的真实战斗机制。
- U04～08、C01、C03、C04、C06、M01～05 共 14 张返回 Unsupported B strategy payload。
- U01～03、C02、C05、S01～03、B01～03 共 11 张归 C，未使用 B 代为执行。

## C · 武器与法力

| 事项 | 状态 | 实际接入要求 |
|---|---|---|
| 武器切换 | 缺失 | Host.weapon、switchTo 与 Supplier<WeaponKind> 共用当前武器。切换不改变旧候选或购物车目标。 |
| 真实刻印 | 缺失 | Slots.getInscription(kind,0/1)、equipInscription(kind,slot,element)，允许合法覆盖，失败不写，成功回调一次。Host.getInscription 代理同一数据。 |
| 强化及预览 | 缺失 | WeaponUpgrades.getUpgradeCount、getWeaponPanel、previewUpgrades、applyUpgrades。按武器和商品计数，预览无副作用，提交复查整单，失败不部分生效。 |
| 专精 | 缺失 | SM05、SM06 次数即改装状态。保留刻印及普通强化，C 实现攻击行为。 |
| 策略 | 缺失 | StrategyBatchPreparer.prepareStrategyBatch、apply、rollback，覆盖上述 11 张，其他成员的卡返回可回滚空批次。 |
| 法力 | 缺失 | C 提供真实当前值、最大值、restoreMana(BigDecimal)、restoreFullMana()，与 A 快照保持同源。 |

## 需要全组确认和后置项

- 统一 PLAYER 空目标契约、共享类型归属及刷新异常时 B/C 缓存恢复边界。确认 A/C 小数资源与 B 整数伤害、DecimalHealthTarget 的适配方式，不能截断恢复值。
- 确认 B/C 各卡效果叠加顺序、尚无定值的机制参数、武器系数及面板单位。确定 A 线程模型及异常停局通知方式。
- 优先串通一局开局、普通房清场、精英选卡与铁匠付款，再联调行商掉落、药水和休息房。首轮可用跳过挑战验证入口，但不能将未实现策略报告为成功。
- 8.6 奖励执行期间的地图状态保护仍待最终联调核查。五张全失效的 JavaFX 走查、最终美术、地图迷雾与房型可见性后置。
