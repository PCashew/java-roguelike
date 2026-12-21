# 成员 D 第六阶段 · 星界行商

## 每局装配

仍在同一逻辑线程运行。旧五参数 `ShopAndSmithService` 构造方法保留给只启用铁匠的场景。完整接入时，行商和铁匠用同一份 `DungeonRuntime` 与 `GoldAccount`。一个大层的两间商店共享本局行商战，不能按房间重新创建服务。

```java
MerchantEncounter encounter = new MerchantEncounter(dungeon, world, configuredDropGold);
StrategyOfferGenerator strategies = new StrategyOfferGenerator(
    cards, dungeon, currentWeapon, encounter::canPickUpOrb, random, c::getInscription,
    b::prepareStrategyBatch, c::prepareStrategyBatch, b::rebuildBakedStats);
MerchantCatalog items = new MerchantCatalog(cards, configuredItems);
IShopAndSmithService shop = new ShopAndSmithService(
    dungeon, upgrades, gold, weapons, b::rebuildBakedStats, items, resources, strategies, encounter);
```

上面为装配示意。开新局时 A 解除旧回调和旧实体引用，整体更换地图、行商战、策略生成器和商店服务。没有静态跨局交易记录。禁止把上一局的对象接到新局，尤其不能把测试用的恒真谓词接到策略球资格入口。

## 商品与交易

`MerchantCatalog.Item` 包含商品编号、非负单价、类别、剂量及策略 ID。`HP` 和 `MANA` 只允许正数 `BigDecimal` 剂量，`STRATEGY` 只引用同一份策略目录中的通用或属性策略。排除联动、武器、挑战和限定策略。`items()` 返回只读列表，界面不参与定价。

1. 当前房间必须是 `SHOP`。调用 `openMerchant(room)` 后按访问序号绑定交互。`closeMerchant()` 只隐藏。`finishMerchant()` 主动结束并在需要时完成地图事件，允许零消费。切房成功后可通知 `onMerchantRoomLeft(previousRoom)`，即使漏掉通知，下一次打开、查询或付款仍会核对访问序号。
2. `tryBuyMerchantItem(itemId)` 每次调用表示一次玩家点击。需要重投的输入应使用 `tryBuyMerchantItem(itemId, requestId)`，同局每个新点击给一个新 ID，重投沿用原 ID。相同请求不会再次扣款、恢复、应用策略或累计计数。不同商品不得共用 ID。第五次弹框不重复推送。
3. D 检查房间、状态、商品、目标武器适用性及余额。A 通过 `trySpendGold(amount, action)` 再验余额，同步调用一次回调，只在回调成功后扣费一次。回调过期、已执行或原访问失效时拒绝执行。
4. 药水调用资源适配器的 `restoreHp` 或 `restoreMana`。资源维护者负责读取实际资源、执行恢复和限制上限。接口为 `void`，正常返回表示已接受恢复。若规则要求拒售满血或满蓝药水，需要团队明确并提供可区分拒绝的接口。
5. 策略先绑定原目录中的卡及本次武器。只有 D 的付款回调能创建单次使用的 `StrategySale`。`submitMerchantStrategy` 复用第四阶段 `submit`，B、C 准备后按顺序应用，同步刻印并刷新一次。此路径不创建或完成任何五芒星候选。准备、应用、刷新失败时沿用逆序恢复，回调失败不扣费。回滚自身异常必须上报 A 并终止本局。
6. A 必须保证回调成功后一定扣费。若恢复过程中抛错、效果成功后 A 抛错或双方结果冲突，D 阻止后续交易并上报异常。不能假设可撤销药水、事后撤销已成功的策略批次或退款。A/B/C 不得跨帧、交错修改状态或吞掉回调异常。

## 挑衅与地图

```text
正常商店打开 → TRADING
    有效商品余额不足 1～4 次 → TRADING
    第 5 次 → AWAITING_CONFIRMATION
        取消 → TRADING，计数清零
        启动失败 → AWAITING_CONFIRMATION，允许重试
        启动成功 → FIGHTING，本局后续商店关闭
            首次有效死亡 → DEFEATED，仍封门
                实际清场且掉落生成成功 → 恢复通行，未完成事件完成一次
后续商店打开 → CLOSED，按 EMPTY_SHOP 交互 → 结束后完成事件
```

成功购买、取消确认、实际离房将计数清零。无时间窗口。非法商品及效果拒绝不累计。隐藏界面保留计数与确认。等待时不能用结束交互绕过确认。`MerchantStatus` 的 `visible` 区分界面是否显示，`shopsClosed` 表示本局后续商店关闭。

确认时 D 请求 A 的 `startMerchantBoss(room, encounterId)`。启动回调执行期间临时封门。只有返回成功才提交战斗状态，失败须保证没有残留 Boss。A 负责实体、AI、清场判定。战斗不改变 `SHOP` 房型，不覆盖旧完成记录，不发普通房间奖励，不调用普通战斗清房入口。最后一房传送门在封门期间暂停。

## 死亡、掉落、清场与拾取

1. A 在死亡瞬间采集 `PlayerResourceSnapshot`，调用 `onMerchantBossDefeated(encounterId, snapshot)`。首次有效通知冻结快照和 `MerchantDropBundle`。同一编号后续通知返回原缓存，无效编号返回 `null`。
2. A 的 `spawnMerchantDrops(room, encounterId, bundle)` 负责一包配置金币、一颗固定策略球、五红五蓝。每颗携带量为对应死亡损失量除以十，使用 `BigDecimal` 精确计算。A 负责实体首次拾取及实际金币发放，资源维护者在拾取时按携带量恢复，不能重新取损失值。
3. 返回掉落包仅表示死亡已结算。生成失败或响应丢失时调用 `retryMerchantDrops(encounterId)`，沿用原房间、编号、掉落包。成功后再重试只返回成功。A 必须按编号幂等处理，尤其是实体已创建但响应丢失的情况，不能重新生成已拾取的实体。D 没有实体账本。
4. A 实际清场后调用 `onMerchantBattleCleared(encounterId)`，此前不解封。死亡已结算但生成失败时，清场通知会被记录，本次返回失败表示暂未解封。A 在同步生成调用退出后，用原编号调用 `retryMerchantDrops`，若仍失败则保留重试任务。成功后 D 自动处理已记录的清场，不需要再次通知。若先生成成功，则继续等待清场。无需拾取完毕即可通行。不要在生成回调内部嵌套清场。
5. A 检查球的实体、距离和未拾取状态，再调用 `shop.onMerchantStrategyOrbPickedUp(encounterId)`。D 验证该局掉落已生成并转给原策略生成器。返回 `null` 或抛异常时 A 保留实体。成功后 A 确认拾取并移除球，再展示同一份固定五项，最后调用 `strategies.selectStrategyCard(offerId, cardId)`。已完成候选不能再领。

## 地图与资源接入补充

装配行商后，商店类型由本局营业状态决定。正常结束走 `finishMerchant()`，战斗结束走行商清场入口，不能由 A 直接调用地图完成或解封方法。隐藏、确认等待、重入等状态下被拒绝的带编号请求也会占用原编号。玩家主动重试须分配新编号。

v1.2 规定商店及篝火回满法力。后续由 A 在对应进入流程中协调 C 的 `restoreFullMana()`，由 C 处理武器适用条件及真实法力上限。D 本轮未实现武器逻辑，也不把重复打开界面或重试交易作为回蓝触发点。

## 验收与内容缺口

JDK 21 执行 `.\scripts\test-dungeon.ps1`。`MerchantTest` 使用项目已有测试布局、真实 D 服务及测试专用 A/B/C 替身。尚无正式价格、药水剂量、在售数量、策略配置、重复购买或库存规则、死亡金币数。当前可售清单由外部提供，不额外设定限购、刷新或策略叠加规则。真实资源精度、实体幂等及批次原子性仍需 A/B/C 联调。
