# 第八阶段 · 代码规模基线

统计提交 622e239。每个 Java 文件按同名顶层类型计，含接口、枚举和 record。内部类计入所属文件。物理行含空行和注释。有效行剔除空行、行注释和块注释，保留字符串、带尾注释的代码、导入和独立括号。PowerShell 去空行与整行注释，Markdown 去空行及 HTML 注释，有效行表示内容行。文档含根 README，不含本轮未提交文件。资源不计代码。

| 包或分类 | 文件数 | 物理行 | 有效行 |
|---|---:|---:|---:|
| common | 2 | 10 | 6 |
| dungeon | 13 | 974 | 846 |
| strategy | 13 | 648 | 551 |
| shop | 12 | 1009 | 854 |
| 正式源码含公共类型 | 40 | 2641 | 2257 |
| 其中 D 三个业务包 | 38 | 2631 | 2251 |
| test | 11 | 3196 | 2947 |
| d-contracts | 6 | 53 | 39 |
| scripts | 2 | 69 | 69 |
| 文档 | 13 | 732 | 504 |

## common

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| ActionResult.java | 4 | 2 |
| RoomType.java | 6 | 4 |

## dungeon

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| DungeonGenerator.java | 56 | 49 |
| DungeonMap.java | 54 | 42 |
| DungeonPreview.java | 156 | 147 |
| DungeonRuntime.java | 287 | 245 |
| DungeonService.java | 104 | 88 |
| DungeonSnapshot.java | 21 | 16 |
| IDungeonService.java | 15 | 13 |
| Room.java | 22 | 17 |
| RoomEventType.java | 6 | 4 |
| RoomGraph.java | 190 | 170 |
| RoomRef.java | 10 | 8 |
| RoomState.java | 11 | 9 |
| StrategyCard.java | 42 | 38 |

## strategy

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| EffectOwner.java | 5 | 4 |
| EffectScope.java | 5 | 4 |
| OfferStatus.java | 5 | 4 |
| PreparedStrategyBatch.java | 15 | 6 |
| StrategyApplication.java | 19 | 16 |
| StrategyBatchPreparer.java | 10 | 6 |
| StrategyCatalog.java | 81 | 71 |
| StrategyCategory.java | 5 | 4 |
| StrategyOffer.java | 40 | 36 |
| StrategyOfferGenerator.java | 381 | 333 |
| StrategyPreparation.java | 13 | 11 |
| StrategySource.java | 5 | 4 |
| SynergyState.java | 64 | 52 |

## shop

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| IShopAndSmithService.java | 37 | 32 |
| MerchantCatalog.java | 77 | 64 |
| MerchantDropBundle.java | 9 | 6 |
| MerchantEncounter.java | 91 | 73 |
| MerchantService.java | 306 | 272 |
| MerchantState.java | 5 | 4 |
| MerchantStatus.java | 7 | 4 |
| PlayerResourceSnapshot.java | 20 | 16 |
| PurchaseState.java | 6 | 5 |
| ShopAndSmithService.java | 390 | 329 |
| SmithPreview.java | 8 | 5 |
| UpgradeCatalog.java | 53 | 44 |

## test

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| DungeonGeneratorTest.java | 191 | 179 |
| DungeonPreviewTest.java | 186 | 171 |
| DungeonRuntimeTest.java | 251 | 236 |
| DungeonServiceTest.java | 209 | 196 |
| RouteATest.java | 137 | 125 |
| BlacksmithTest.java | 475 | 431 |
| MerchantTest.java | 682 | 627 |
| StrategyBatchTest.java | 324 | 301 |
| StrategyOfferGeneratorTest.java | 393 | 364 |
| SynergyTest.java | 261 | 240 |
| TestStrategyModule.java | 87 | 77 |

## d-contracts

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| ElementType.java | 6 | 4 |
| SynergyType.java | 23 | 19 |
| UpgradePreview.java | 4 | 2 |
| UpgradeRequest.java | 10 | 8 |
| WeaponKind.java | 6 | 4 |
| WeaponPanel.java | 4 | 2 |

## scripts

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| preview-dungeon.ps1 | 38 | 38 |
| test-dungeon.ps1 | 31 | 31 |

## 文档

| 文件 | 物理行 | 有效行 |
|---|---:|---:|
| D_MAP_STAGE1.md | 74 | 48 |
| D_MAP_STAGE2.md | 97 | 67 |
| D_MAP_STAGE3.md | 107 | 75 |
| D_MAP_STAGE7_PART1.md | 20 | 15 |
| D_MAP_STAGE7_PART2.md | 44 | 31 |
| D_MERCHANT_STAGE6.md | 64 | 46 |
| D_SMITH_STAGE5.md | 42 | 28 |
| D_STRATEGY_STAGE4_PART1.md | 34 | 21 |
| D_STRATEGY_STAGE4_PART2.md | 36 | 23 |
| D_STRATEGY_STAGE4_PART3.md | 35 | 24 |
| DEVELOPMENT.md | 107 | 78 |
| WORKLOG_2026-12-07.md | 59 | 40 |
| README.md | 13 | 8 |

## 可简化处

1. StrategyOfferGenerator 的单卡与挑战选择已共享批次提交。三个卡面可共用候选渲染和结果提示，保留不同的提交参数。不要再实现洗牌和资格判断。
2. ShopAndSmithService 与 MerchantService 都处理付款回调关闭、结果不明和防重复提交。强化、药剂和策略的失败语义不同，保留提交代码，优先在测试中共用余额不足、重复回调和响应丢失场景。
3. 预览和回归脚本都有临时目录、编译路径与清理步骤。以后若编译参数再次同步调整，可提取共用脚本段，保留不同的源码集合。
4. 地图界面只保留当前快照及临时选中项，避免额外维护 visited、portalOpen 等副本。
