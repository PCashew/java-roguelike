# 05 成员接口交接表

以 622e239 调用方为准。正式提供方在最后一列填实现类、方法、负责人和联调结果。函数形参描述已有依赖，未指定 Java 方法名之处不强制改名。

| 责任 | 调用点与输入类型 | 返回类型 | 时机与已定行为 | 正式实现 / 验收 |
|---|---|---|---|---|
| A | player.addGold(int)，D 接 IntConsumer | void | 清场一次；异常后停局核账 | 待填写 |
| A | GoldAccount.getGold() | int | 两店查询同一余额 | 待填写 |
| A | trySpendGold(int, BooleanSupplier) | boolean | 余额足才同步调用一次，成功才整单扣费 | 待填写 |
| A | MerchantResources.restoreHp(BigDecimal) | void | 购买红药；粒子由 A 管理拾取 | 实际精度待确认 |
| A | World.startMerchantBoss(RoomRef, String) | boolean | 挑衅确认后按编号开战 | 待填写 |
| A | World.spawnMerchantDrops(RoomRef, String, MerchantDropBundle) | boolean | 原房同编号幂等生成，响应丢失后可重试 | 待填写 |
| A/C | 死亡时采集 hp、maxHp、mana、maxMana | PlayerResourceSnapshot | A 调 D.onMerchantBossDefeated，外部清场另通知 | 精度和实际采集方法待确认 |
| A | 调 D.onMerchantBattleCleared(String) / retryMerchantDrops(String) | ActionResult / boolean | 掉落生成和清场都成功才解封，早到的清场已缓存 | 待填写 |
| A | 调 D.onMerchantStrategyOrbPickedUp(String) | StrategyOffer 或 null | 拾取条件通过后先取候选，非空才确认拾取 | 待填写 |
| B、C 各一份 | prepareStrategyBatch(List<StrategyApplication>) | StrategyPreparation | 同一只读选择，先校验留快照，成功须有批次，失败批次为空 | 待填写 |
| B、C | PreparedStrategyBatch.apply() / rollback() | ActionResult / void | 按 B、C 应用，失败逆序回滚含失败批次。无负责效果返回可用空批次 | 待填写 |
| B | rebuildBakedStats() | void | 策略提交与强化成功刷新。策略回滚覆盖面板；强化已扣费后刷新失败不可重付 | 待填写 |
| C，A 协调切换 | getCurrentWeapon()，D 接 Supplier<WeaponKind> | WeaponKind | 候选生成时固定目标 | 待填写 |
| C | getInscription(WeaponKind, int)，D 接 BiFunction<WeaponKind,Integer,ElementType> | ElementType 或 null | 槽位 0、1。修改成功调用 Consumer<WeaponKind> 对接 D.onInscriptionsChanged | 待填写 |
| C | WeaponUpgrades.getUpgradeCount(WeaponKind, String) | int | 按武器、商品查询真实次数，含专精 | 待真实联调 |
| C | WeaponUpgrades.getWeaponPanel(WeaponKind) | WeaponPanel | 只读真实面板 | 单位待确认 |
| C | previewUpgrades(WeaponKind,List<UpgradeRequest>) | UpgradePreview | 只读整单校验，给出前后四维 | 待填写 |
| C | applyUpgrades(WeaponKind,List<UpgradeRequest>) | boolean | 扣费回调中整单成功或完全不变 | 待填写 |
| C | MerchantResources.restoreMana(BigDecimal) | void | 蓝药和法力恢复，实际资源归 C | 精度待确认 |
| A 调 C | restoreFullMana() | void | 实际进入商店或篝火，由 C 判断武器适用性 | 尚未接线 |

## 8.2 交接（覆盖早期只读装配示例）

A 每局重建所有本局实例和回调，不调用 resetForNewRun()。开战前查询 readyForBattle()，详见[阶段顺序](D_STAGE8_INSCRIPTIONS.md)。C 对接 InscriptionSelection.Slots 的 getInscription 和 boolean equipInscription(WeaponKind, int, ElementType)，成功同步通知 D，失败不改槽。D 每次成功后调用 B 的 rebuildBakedStats 一次，C 不重复触发刷新。B/C 保证同属性在主副槽强度一致。

## 装配检查

1. A 按[地图服务装配示例](D_MAP_STAGE7_PART2.md)每局创建新服务。先 initAct，再共享唯一 runtime，创建 encounter、策略、商店，最后 bindRewards。只共享静态目录。切局解绑旧回调，RoomRef 无局编号。
2. A 的地图通知走 IDungeonService，商店事件走 IShopAndSmithService。严重结算异常停本局，保留 runtime.rewardFailure()，不自动补发。D 不负责退款、真实金币或停止外部引擎。
3. B 与团队核对 common.ElementType、common.SynergyType 及 resolve；C 核对 weapon.WeaponKind、WeaponPanel、UpgradeRequest、UpgradePreview。当前六项均在 src/d-contracts/java。正式同名类型到位后单一来源编译，逐项核对包名、枚举、签名和空槽语义，避免重复定义。common.ActionResult 和 RoomType 已在正式目录。
4. 联调分别验证同局归属、策略失败回滚、扣费失败、掉落重试和商店/篝火回蓝。测试替身通过不能替代真实模块验收。

## 8.6 休息房

每局同一 DungeonRuntime 只绑定一个 RestRoomService。详见 [休息房调用与异常边界](D_STAGE8_REST_86.md)。
A 在首次实际进入每个 REST 时协调 C.restoreFullMana()，以本局 RoomRef 去重。A 提供 addGold(int) 和真实资源适配器，C 复用同一 Slots，B 提供 rebuildBakedStats()。D 无新增回蓝调用。
