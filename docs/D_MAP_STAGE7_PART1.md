# 第七阶段第一部分 · Route A

在项目根目录使用 JDK 21 执行 `.\scripts\preview-dungeon.ps1 -Preset route-a -Seed 42`。省略参数时使用 route-a 和种子 0。更换种子可查看其他随机房型。旧的三个文件路径加可选种子的调用仍可用。

将 `src/main/resources` 加入运行时类路径。`RoomGraph.loadPreset("route-a")` 按编号读取 `dungeon/layouts/route-a/stage-1.properties` 至 `stage-3.properties`，返回不可变列表。与 `load(Path)` 共用 UTF-8 解析及通用校验。只使用 edges 中的无向边。以后可按相同目录结构放入其他预设，名称使用小写字母、数字、短横线和下划线，以字母或数字开头。

```java
var layouts = RoomGraph.loadPreset("route-a");
var map = new DungeonGenerator().generate(layouts, new Random(42));
System.out.print(DungeonPreview.render(map));
var runtime = new DungeonRuntime(map);
```

| 小层 | 边数 | 快速路线 | 全探索路线 |
| --- | --- | --- | --- |
| 1 | 6 | 1→2→4→6 | 1→2→1→3→5→3→1→2→4→6 |
| 2 | 7 | 1→2→4→6 | 1→2→1→3→5→3→1→2→4→6 |
| 3 | 7 | 1→2→5→6 | 1→2→5→3→4→6 |

以上路线仅用于测试。执行 `.\scripts\test-dungeon.ps1`，RouteATest 用广度优先搜索验证最短距离，用 100 个种子分配房型并走完 200 次地图流程。测试模拟战斗结束与事件通知，不运行实际战斗。最少两个邻居及三步最短路只适用于本预设。控制台展示全部房型仅供开发检查，不定义游戏可见性。
