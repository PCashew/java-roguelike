# 03 星界行商商品表

前五列对应 MerchantCatalog.Item。D 维护目录和价格，团队确认剂量、在售内容、概率、库存与限购。后四列仅供讨论。每个实际商品复制一行。

| itemId String | price int | kind Kind | amount BigDecimal? | cardId String? | 用途 String | 出售概率 | 库存/限购 | 责任 |
|---|---|---|---|---|---|---|---|---|
| 待确认 | 待确认 | HP | 待确认 | null | 恢复生命 | 待确认 | 待确认 | D/A |
| 待确认 | 待确认 | MANA | 待确认 | null | 恢复法力 | 待确认 | 待确认 | D/C |
| 待确认 | 待确认 | STRATEGY | null | 待确认 | UNIVERSAL | 待确认 | 待确认 | D/B/C |
| 待确认 | 待确认 | STRATEGY | null | 待确认 | ATTRIBUTE | 待确认 | 待确认 | D/B |

商品 ID 非空唯一，单价非负。药水剂量必须为正，使用十进制精度。策略引用[正式策略卡表](D_STAGE8_CARDS.md)的唯一 ID，只接受非联动通用或属性策略。商人限定五项属于战后策略球，不能作为付费商品。商品展示名目前没有独立 Item 字段，药水文案与 ID 对照待填写，策略名称从卡表读取。

当前 items() 返回目录顺序，未实现概率刷新、库存或限购。测试价格、药量和测试 ID 均不得导入正式目录。
