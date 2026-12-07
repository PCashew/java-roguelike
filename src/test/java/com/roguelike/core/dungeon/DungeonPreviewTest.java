package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 外部文件与预览集成测试；所有预设都位于 test/resources。 */
public final class DungeonPreviewTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args.length == 0 ? "." : args[0]).toAbsolutePath();
        Path fixtures = root.resolve("src/test/resources/dungeon/preview");
        List<Path> paths = List.of(fixtures.resolve("stage-1.properties"),
            fixtures.resolve("stage-2.properties"), fixtures.resolve("stage-3.properties"));
        List<RoomGraph> layouts = new ArrayList<>();
        for (Path path : paths) {
            RoomGraph first = RoomGraph.load(path);
            RoomGraph second = RoomGraph.load(path);
            first.validateStage();
            second.validateStage();
            check(first.getPositions().size() == 6, "File must contain six rooms");
            check(new ArrayList<>(first.getPositions()).equals(new ArrayList<>(second.getPositions())),
                "Repeated loading changed coordinates");
            for (int id = 1; id <= 6; id++) {
                check(first.getNeighbors(id).equals(second.getNeighbors(id)), "Repeated loading changed edges");
            }
            layouts.add(first);
        }

        List<Set<String>> expectedEdges = List.of(
            Set.of("1-2", "1-4", "2-3", "2-5", "3-6", "4-5", "5-6"),
            Set.of("1-2", "1-4", "2-3", "2-5", "3-6", "4-5", "5-6"),
            Set.of("1-2", "1-3", "2-4", "3-4", "3-5", "4-6", "5-6")
        );
        DungeonGenerator generator = new DungeonGenerator();
        for (int seed = 0; seed < 100; seed++) {
            DungeonMap map = generator.generate(layouts, new Random(seed));
            List<Room> before = List.copyOf(map.getRooms());
            String preview = DungeonPreview.render(map);
            check(preview.equals(DungeonPreview.render(map)), "Preview must be deterministic");
            check(map.getRooms().equals(before), "Preview modified rooms");
            Map<RoomType, Integer> counts = new EnumMap<>(RoomType.class);
            for (Room room : map.getRooms()) {
                counts.merge(room.type(), 1, Integer::sum);
            }
            check(counts.equals(Map.of(RoomType.COMBAT, 8, RoomType.ELITE, 3,
                RoomType.SMITH, 2, RoomType.SHOP, 2, RoomType.REST, 2, RoomType.BOSS, 1)), "Quotas changed");
            for (int stage = 1; stage <= 3; stage++) {
                String section = stageSection(preview, stage);
                check(previewEdges(section).equals(expectedEdges.get(stage - 1)), "Preview edge list differs from fixture");
                for (Room room : map.getRooms(stage)) {
                    String row = "  [" + room.roomIndex() + "] (x=" + room.x() + ", y=" + room.y() + ") " + room.type();
                    check(section.lines().anyMatch(row::equals), "Wrong room coordinate/type in preview");
                    check(layouts.get(stage - 1).getPosition(room.roomIndex()).x() == room.x(), "X changed during generation");
                    check(layouts.get(stage - 1).getPosition(room.roomIndex()).y() == room.y(), "Y changed during generation");
                }
                for (int from = 1; from <= 6; from++) {
                    for (int to = from + 1; to <= 6; to++) {
                        check(map.getGraph(stage).areAdjacent(from, to) == previewEdges(section).contains(from + "-" + to),
                            "Preview invented or omitted an edge");
                    }
                }
                String expectedGrid = stage == 3
                    ? "[1]---[3]---[5]\n |     |     |\n[2]---[4]---[6]\n"
                    : "[1]---[2]---[3]\n |     |     |\n[4]---[5]---[6]\n";
                check(section.contains(expectedGrid), "ASCII grid does not match explicit layout");
            }
            check(preview.contains("Total: COMBAT=8 ELITE=3 SMITH=2 SHOP=2 REST=2 BOSS=1"), "Wrong total display");
        }

        testListedEdges(layouts);
        testInvalidFiles(root, layouts);
        testCommandLine(paths, layouts);
        System.out.println("PASS: layout loading and ASCII preview, " + checks + " checks.");
    }

    private static String stageSection(String preview, int stage) {
        int begin = preview.indexOf("Stage " + stage + " (");
        int end = preview.indexOf(stage < 3 ? "\nStage " + (stage + 1) + " (" : "\nTotal:", begin);
        check(begin >= 0 && end > begin, "Missing stage section");
        return preview.substring(begin, end);
    }

    private static Set<String> previewEdges(String section) {
        String line = section.lines().filter(s -> s.startsWith("Edges (")).findFirst().orElseThrow();
        return Set.of(line.substring(line.indexOf(": ") + 2).split(", "));
    }

    private static void testListedEdges(List<RoomGraph> layouts) {
        RoomGraph original = layouts.get(0);
        List<RoomGraph.Edge> edges = new ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            for (int next : original.getNeighbors(id)) {
                if (id < next) {
                    edges.add(new RoomGraph.Edge(id, next));
                }
            }
        }
        edges.add(new RoomGraph.Edge(1, 3)); // 直线经过另一个房间。
        edges.add(new RoomGraph.Edge(1, 5)); // 斜线；不猜测应如何折线路由。
        RoomGraph unusual = new RoomGraph(original.getPositions(), edges);
        DungeonMap map = new DungeonGenerator().generate(List.of(unusual, layouts.get(1), layouts.get(2)), new Random(0));
        String section = stageSection(DungeonPreview.render(map), 1);
        check(section.contains("Listed only (diagonal or passes another room): 1-3, 1-5"), "Missing fallback explanation");
        check(previewEdges(section).size() == 9 && previewEdges(section).containsAll(Set.of("1-3", "1-5")),
            "Fallback must preserve every edge");

        List<RoomGraph.Position> largeCoordinates = new ArrayList<>();
        int[] xs = {Integer.MIN_VALUE, 0, Integer.MAX_VALUE};
        for (int id = 1; id <= 6; id++) {
            largeCoordinates.add(new RoomGraph.Position(id, xs[(id - 1) % 3], id <= 3 ? -1000000 : 1000000));
        }
        RoomGraph large = new RoomGraph(largeCoordinates, edges);
        String preview = DungeonPreview.render(new DungeonGenerator().generate(List.of(large, large, large), new Random(0)));
        check(preview.length() < 10000 && preview.contains("x=-2147483648"), "Coordinates must not cause a huge canvas or overflow");
    }

    private static void testInvalidFiles(Path root, List<RoomGraph> layouts) throws Exception {
        for (int stage = 1; stage <= 3; stage++) {
            Path template = root.resolve("src/main/resources/dungeon/layout-templates/stage-" + stage + ".properties.template");
            reject(() -> RoomGraph.load(template));
        }
        Path file = Files.createTempFile("invalid-preview-layout-", ".properties");
        String rooms = "rooms=1:0:0;2:1:0;3:2:0;4:0:1;5:1:1;6:2:1\n";
        try {
            for (String contents : List.of(rooms + "edges=1:7\n", rooms + "edges=1:1\n",
                    rooms + "edges=\n", rooms + "edges=1:2;2:3;3:1;4:5;5:6;6:4\n",
                    "rooms=1:0:0;2:0:0;3:2:0;4:0:1;5:1:1;6:2:1\nedges=1:2\n")) {
                Files.writeString(file, contents, StandardCharsets.UTF_8);
                reject(() -> new DungeonGenerator().generate(List.of(RoomGraph.load(file), layouts.get(1), layouts.get(2)), new Random(0)));
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void testCommandLine(List<Path> paths, List<RoomGraph> layouts) throws Exception {
        List<String> command = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow(),
            "-cp", System.getProperty("java.class.path"), DungeonPreview.class.getName()));
        for (Path path : paths) {
            command.add(path.toString());
        }
        command.add("42");
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        check(process.waitFor(20, TimeUnit.SECONDS), "CLI timed out");
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        check(process.exitValue() == 0, "CLI failed");
        String expected = "Seed: 42\n" + DungeonPreview.render(new DungeonGenerator().generate(layouts, new Random(42)));
        check(output.equals(expected), "CLI differs from in-memory preview");
        command.set(command.size() - 1, "invalid-seed");
        Process invalid = new ProcessBuilder(command).redirectErrorStream(true).start();
        check(invalid.waitFor(20, TimeUnit.SECONDS), "Invalid CLI timed out");
        String error = new String(invalid.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        check(invalid.exitValue() == 2 && error.contains("Layout preview failed:"), "CLI must reject invalid input");
    }

    private interface CheckedAction {
        void run() throws Exception;
    }

    private static void reject(CheckedAction action) throws Exception {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("Invalid layout was accepted");
    }

    private static void check(boolean passed, String message) {
        checks++;
        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
