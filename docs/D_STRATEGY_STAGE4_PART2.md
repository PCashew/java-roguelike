# 成员 D 第四阶段第二部分 · 双武器保底与选卡复查

[第一部分的目录与候选](D_STRATEGY_STAGE4_PART1.md)继续使用。本阶段以单张卡为单位复查合法性，原先“保底失效就重抽整组”的方案不再适用。

## 依赖接入

每局仍只创建一个 `StrategyOfferGenerator`。原五参数构造方法保留给第一部分的候选预览，按空槽处理，未接入提交方时只允许跳过开局挑战。正式选卡改用[第三部分](D_STRATEGY_STAGE4_PART3.md)的九参数构造方法，在原五个参数之后依次传入以下方法引用。

| 新参数 | 作用 |
| --- | --- |
| `BiFunction<WeaponKind, Integer, ElementType> inscription` | 对接 C 的 `getInscription(kind, slot)`，读取 0、1 两个槽，空槽返回 null |
| `StrategyBatchPreparer prepareB` | B 准备属性及联动相关效果 |
| `StrategyBatchPreparer prepareC` | C 准备武器相关效果 |
| `Runnable rebuildBakedStats` | 非空选择成功后由 B 统一刷新面板 |

C 的槽位应在构造前可读。装配时将 `generator::onInscriptionsChanged` 作为 `Consumer<WeaponKind>` 交给 C，刻印修改成功后只通知对应武器。C 不需要引用 D 的具体类。所有调用在同一个游戏逻辑线程完成。

原七参数构造方法中的布尔回调已移除。单选入口签名保持不变。玩家级效果的 `StrategyApplication.targetWeapon` 为 `null`，武器级效果使用原候选固定的武器。

## 状态与抽取

- `SynergyState` 保存每局全局已获取集合与按武器分开的待保底记录。构造时同步两把武器，后续通知只刷新指定武器。
- `getOwnedSynergies()` 返回只读快照。`getPendingSynergy(kind)` 先读取指定武器的两个刻印槽，再返回同步后的待保底记录，即使漏掉通知也能获取最新结果。`getActiveSynergy(kind)` 读取当前两槽，只返回已经获取且与该武器配对相符的联动。
- `SynergyType.resolve` 使用 v1.2 的六组无序配对。D 的临时协议声明已补齐该方法。正式枚举接入时须提供相同签名。
- 新普通候选先复查当前武器。存在保底时从目录查找唯一联动，放在第 1 位，再从原普通池洗牌取 4 张。无保底时仍取 5 张。联动数据缺失、武器不兼容或普通卡不足时返回 null，保留奖励资格。开局与行商候选不加入保底。
- 选择其他卡不会清除仍有效的待保底。获取联动时清除剑和弓中指向同一联动的待保底，保留其他配对。卸下刻印只影响当前激活状态与待保底。

## 已打开候选

`selectStrategyCard(offerId, cardId)` 返回 `ActionResult`。校验候选仍在等待单选、卡牌属于原列表，再按原目标武器复查。只有仍符合配对且未全局获取的联动卡可以提交。开局挑战不能通过单选入口提交。

例如剑的毒火候选打开后改为毒电，即使切到一把毒火弓，旧候选仍绑定剑。选择旧毒火卡会失败，不调用提交方。原奖励编号、候选编号、五张卡和 OFFERED 状态全部保留。其他合法卡仍可选，恢复毒火后也可再次复查旧卡。不会因单卡失效设置 INVALIDATED，也不会替换一号位。新的待保底只用于下一份新普通候选。

## 验证

运行 `.\scripts\test-dungeon.ps1`。第一部分测试入口调用 `SynergyTest`，使用原有地图样例和测试卡牌，不引入正式策略数值或真实效果。
