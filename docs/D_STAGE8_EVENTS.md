# 04 房间奖励与特殊事件配置表

这是审核用规则表。现有 Room(stage, roomIndex, x, y, type) 前四项为 int，type 为 RoomType。用 RoomRef(int stage, int roomIndex) 定位，状态由 RoomState 维护。没有通用事件配置加载器。下表的说明和责任不应变成新的状态字段。

| RoomType / 场景 | 事件 RoomEventType 或触发 | 现有字段、参数类型 | 已定内容 | 待填写 | 责任 |
|---|---|---|---|---|---|
| COMBAT ×8 | onRoomCleared | int 金币 | 含三入口，按小层 25、29、33 | 正式到账联调 | D/A |
| ELITE ×3（每小层随机 1 间） | onRoomCleared | int 金币、String rewardId | 同额金币和一次五选一，待选可离房 | 正式卡池 | D/A/B/C |
| SMITH ×2 | SMITH | WeaponKind、List<UpgradeRequest> | 允许零消费结束 | 见强化表 | D/C |
| SHOP ×2 | SHOP | MerchantStatus、int insufficientGoldCount | 有效金币不足连续 5 次触发确认 | 见行商表 | D/A |
| 商店已关闭 | EMPTY_SHOP | boolean shopsClosed | 成功挑衅后本局后续商店关闭，空店交互可完成第六房 | 提示文案待确认；空店回蓝适用性待确认 | D/A/C |
| REST ×2 | REST | RoomRef、RoomEventType | A 按房间首次进入调用 C 回满法力，独立于奖励 | 休整 40% 最大生命、搜寻 30 金币、冥想免费重铸三选一 | A/C/D |
| BOSS ×1 | onRoomCleared | boolean actCompleted | 第三小层第六房清场结束本大层 | 额外奖励及数值待确认 | A/D |
| 前两层第六房 | useFinalPortal | boolean portalOpen | 房间完成允许传送，行商战暂停，实际清场且掉落生成后恢复 | 无额外探索要求 | D/A |
| 行商战 | onMerchantBossDefeated | String encounterId、PlayerResourceSnapshot | 以死亡瞬间 hp、maxHp、mana、maxMana 四个 BigDecimal 计算一次 | 实际资源精度及拾取溢出处理待确认 | A/C/D |
| 金币包 | MerchantDropBundle | int goldAmount | 环状高额金币包，构造 MerchantEncounter 时传入 | 金额待确认 | 团队/A/D |
| 红蓝粒子 | MerchantDropBundle | BigDecimal healPerRedOrb、manaPerBlueOrb | 各 5 颗，单颗为对应缺失量除以 10，总计各半 | 真实资源精度联调 | A/C |
| 策略球 | onMerchantStrategyOrbPickedUp | String encounterId → StrategyOffer | 一颗，五张固定限定候选，单选 | 五个 ID 与顺序待确认 | D/B/C/A |

第一、二小层精英位于 2～6，第三小层位于 2～5。铁匠铺和行商房分别在第三层固定一间，另各一间随机分配至前两层之一。两间休息房位于不同小层。余位补普通战斗房。仍允许绕过精英。未打开的奖励按首次开卡时的实际刻印判定保底，已打开的奖励保持候选和目标武器。

一大层共 18 房。商店营业与空店是同一房型的不同事件，不增加房间配额。未另定的概率、额外奖励、数量和限领规则均待确认。房间真实进入与界面重开需区分，后者不重复触发回蓝。
