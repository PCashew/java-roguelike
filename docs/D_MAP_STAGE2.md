# 成员 D：外部布局模板与控制台预览

## 本阶段的边界

复用第一阶段的 `RoomGraph.load(Path)`、`validateStage()` 和 `DungeonGenerator.generate(...)`，没有修改这些公开接口、拓扑校验或房型分配算法。

新增的是可填写的数据模板和独立预览工具。正式地图的坐标、连接表仍未确定；本仓库没有把测试布局作为正式关卡。

## 布局格式

每个小层使用一个 UTF-8 Java Properties 文件，只含 `rooms` 和 `edges` 两个属性：

```properties
# 空白模板：填写全部占位符后才可加载。
rooms=1:<x1>:<y1>;2:<x2>:<y2>;3:<x3>:<y3>;4:<x4>:<y4>;5:<x5>:<y5>;6:<x6>:<y6>
edges=<起点编号>:<终点编号>;...
```

- 每个房间写成 `编号:x:y`，用分号分隔。编号必须恰好为 1 至 6，坐标为整数，不能重叠。
- 每条边写成 `起点:终点`，同样用分号分隔。一条边自动表示双向连接。
- 坐标不会自动产生边；同一行或相邻坐标的房间也只有明确写入 `edges` 才相连。
- 边只引用当前文件的房号。`6:1` 表示本小层的 6 号房与 1 号房相连，不表示进入下一小层。
- 文件不写房型。三个入口固定 COMBAT、第三层 6 号房固定 BOSS，其余位置仍由第一阶段生成器统一洗牌。
- 未填写的模板故意不能通过加载，不使用默认坐标或默认连接补全。

三份空白文件位于：

- `src/main/resources/dungeon/layout-templates/stage-1.properties.template`
- `src/main/resources/dungeon/layout-templates/stage-2.properties.template`
- `src/main/resources/dungeon/layout-templates/stage-3.properties.template`

填写完成后去掉 `.template` 后缀，按预设分别存放，例如计划中的 `layouts/<预设名>/stage-1.properties` 至 `stage-3.properties`。这个路径示意不是已经创建的正式预设。新增预设不需要修改 Java 代码，预览时明确传入三份文件即可。

## 预览方式

从项目根目录运行：

```powershell
.\scripts\preview-dungeon.ps1 -Stage1 <第一层文件> -Stage2 <第二层文件> -Stage3 <第三层文件> -Seed 42
```

脚本仅编译地图模块并运行控制台工具，不启动游戏、JavaFX 或自动选择未批准的预设。`Seed` 默认是 0，仅用于复现本次房型分配结果。

可以立即运行的测试数据预览：

```powershell
.\scripts\preview-dungeon.ps1 -Stage1 src/test/resources/dungeon/preview/stage-1.properties -Stage2 src/test/resources/dungeon/preview/stage-2.properties -Stage3 src/test/resources/dungeon/preview/stage-3.properties -Seed 42
```

以上三个文件全部属于测试数据，不能据此认定正式地图已经确定。

## 实际输出示例

下列节选来自上述测试命令，房型由种子 42 分配：

```text
Stage 1 (entry=1, exit=6)
[1]---[2]---[3]
 |     |     |
[4]---[5]---[6]
Rooms:
  [1] (x=0, y=0) COMBAT
  [2] (x=1, y=0) SHOP
  [3] (x=2, y=0) SMITH
  [4] (x=0, y=1) REST
  [5] (x=1, y=1) COMBAT
  [6] (x=2, y=1) ELITE
Edges (undirected, this stage only): 1-2, 1-4, 2-3, 2-5, 3-6, 4-5, 5-6

Stage 3 (entry=1, exit=6)
[1]---[3]---[5]
 |     |     |
[2]---[4]---[6]
```

完整输出会分别列出三小层的编号网格、坐标房型表、去重边表，以及大层房型合计。

网格按 x 从小到大、y 从小到大显示，坐标间距被压缩，真实数值始终保留在表中。这只是预览约定，不新增游戏坐标限制。极大或负数坐标不会分配巨大的字符画布。

只有 `[编号]` 表示房间，线路交叉处的 `+` 不增加房间或邻接。斜向边、直线经过其他房间的边不擅自折线路由，改为显示 `Listed only` 提示，并完整保留在 `Edges` 边表。边表始终是精确连接说明；预览不会更改或补充拓扑。

## 校验与测试

```powershell
.\scripts\test-dungeon.ps1
```

脚本使用 JDK、`-Xlint:all -Werror`，无第三方依赖；同时运行第一阶段测试和新增的 `DungeonPreviewTest`。

新增测试覆盖三份外部文件、每层六房、重复加载、负坐标与大间距、文件输入顺序变化、100 组种子的房型配额、房型和坐标逐项显示、所有房间对的实际邻接与输出边表比较、ASCII 图期望值、特殊边的明确降级显示、非法及空白模板拒绝、真实命令行输出和错误退出码。

## 仍未完成

- 正式预设的具体坐标和边表，需要地图设计内容。
- 自动随机选取预设库尚未实现，当前由调用者指定三份布局。
- 四向/斜向限制、距离限制，以及“无死路”是否禁止度数为 1 的节点，原文没有精确定义，本阶段不擅自补充。现有连通、无孤立和入口到出口可达校验继续生效。
- 不包含房间切换、封门运行状态、传送门运行状态和 JavaFX 界面。
