# 8.7 · 远征交互演示

基线为 68f21c9。8.6 功能完成，最终审核待补充，奖励执行期间的地图状态保护列入最终联调。本文按实际接入更新早期 D_STAGE8_UI.md 的计划，特别是休息房、行商货架和重抽。

## 运行

Windows x64、JDK 21，在项目根目录用 PowerShell 执行以下命令。

```powershell
.\scripts\play-d.ps1
.\scripts\play-d.ps1 -Seed 87 -Screens "$env:TEMP\expedition-shots"
.\scripts\test-dungeon.ps1
```

第一条启动交互版。第二条仅供固定种子 87 走查，实际触发控件、导出 15 张场景 PNG 后退出。最后一条只跑无界面业务回归。
脚本首次运行从 Maven Central 获取 OpenJFX 21.0.6 的 Windows base、graphics、controls 三个模块，按脚本内 SHA-256 校验，缓存在 %LOCALAPPDATA%\roguelike-fx21。审核包不含依赖。编译使用 UTF-8、-Xlint:all、-Werror。初始画布 1200×800，小屏可滚动。界面显示全部房型供联调，未引入迷雾规则。

## 快速体验

- 点继续准备。剑选毒，弓选火，挑战任选或跳过。战斗用模拟清场代替。右侧只沿连线点击，点当前房间或关闭返回概览。
- 种子 87 第一层走 1 → 2 → 4 → 6。篝火可试冥想再取消，或选择回血、搜寻。继续 6 → 5 → 3，暂留五芒星。铁匠加减仅预览，专精与普通强化可合购。清空或结算后才能重铸。切换改装目标会结束空车的本次交互再打开另一把武器，顶部切换武器不会改写订单。
- 原路回 6 传送。两把武器选完副槽后打开旧奖励，查看一号位保底。候选通过 canChooseCard 读取当前有效性。仅普通五张全失效时可手动重抽，提交和重抽由策略服务复核。
- 第二层走 1 → 2 → 4 → 6。行商点击立即购买，按钮使用 canAttemptPurchase，余额不足仍可点击。连续五次有效不足可取消或开战。击败演示行商自动收取掉落，右栏可重新打开限定球。数字 1、2 或顶部按钮用药。
- 第三层走 1 → 2 → 5 → 6，若先挑衅则空店也要结束交互。清场后可再开新局。独立演示首局默认 87，之后每局种子递增。

## 刷新与取消

Expedition.refresh() 仅在进房、清场、资源或交互状态变化等事件后由 JavaFX 线程调用。按钮处理已自动刷新。A 不得在游戏主循环逐帧调用，实时战斗 HUD 由 A 单独维护。取消或关闭付费重铸调用 cancelReforge() 作废凭证，保留购物车和交互。挑战成功或跳过后清空勾选，失败保留。

## 联调分界

正式视图 com.roguelike.ui.Expedition 是可嵌入的 BorderPane。每局创建一次，传入同一运行器的 IDungeonService、StrategyOfferGenerator、IShopAndSmithService、RestRoomService、Host 及新局回调。页面仅保留交互选择和预览凭证。未装配真实引擎前用 src/demo 下的 Play、DemoRun、Tour，正式游戏不引用此目录。

| 成员 | 需要提供或协调的接口 |
|---|---|
| A | 通过 Host.label、weapon、switchTo、entered、getResourceSnapshot、orb 提供宿主状态、进房协调和已拾取候选。正式宿主保持 demoBattle=false，按 inscriptions().readyForBattle() 决定开战，清场用 onRoomCleared，结束后调 refresh。协调按键边沿、死亡和暂停，调用 usePotion。提供 addGold、getGold、trySpendGold、restoreHp，首次进入篝火由 A 记录并调用 C 回蓝。 |
| A 行商战 | startMerchantBoss、spawnMerchantDrops 按编号幂等，onMerchantBossDefeated、必要时 retryMerchantDrops、onMerchantBattleCleared。拾取时先取得 onMerchantStrategyOrbPickedUp 的非空结果，再确认拾取并交给 Host.orb。 |
| B | prepareStrategyBatch、apply、rollback、rebuildBakedStats 及面板缓存恢复。使用原服务的刷新时机，界面不额外刷新属性。 |
| C | weapon、switchTo、getInscription、equipInscription 并通知 onInscriptionsChanged。getWeaponPanel、getUpgradeCount、previewUpgrades、applyUpgrades，专精行为、策略批次及 restoreMana、restoreFullMana。 |

界面同步调用服务，演示在 JavaFX 应用线程串行执行。真实引擎如使用独立逻辑线程，需要 A 统一调度，不能同时从两个线程操作本局。正式接入需把交互嵌入主场景并按战斗状态协调地图、菜单及输入。会改变局内状态的严重异常须停局核对，不能自动重试。

演示里的生命、法力、清场损耗、武器四维及策略空批次只用来走查 UI。没有怪物、真实战斗、专精攻击或策略伤害，演示掉落自动拾取。不能据此判断数值平衡。固定路线未在 UI 中制造五张同时失效，重抽规则另由原有核心测试覆盖。
