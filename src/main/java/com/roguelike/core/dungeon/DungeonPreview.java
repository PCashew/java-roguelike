package com.roguelike.core.dungeon;

import com.roguelike.core.common.RoomType;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 只读取地图的控制台工具；不驱动游戏或修改拓扑。 */
public final class DungeonPreview {
    public static void main(String[] args) {
        if (args.length == 0 || args.length > 4) {
            System.err.println("Usage: DungeonPreview <preset> [seed]");
            System.err.println("Usage: DungeonPreview <stage1.properties> <stage2.properties> <stage3.properties> [seed]");
            System.exit(2);
            return;
        }
        try {
            boolean preset = args.length <= 2;
            List<RoomGraph> layouts = preset ? RoomGraph.loadPreset(args[0])
                : List.of(RoomGraph.load(Path.of(args[0])), RoomGraph.load(Path.of(args[1])),
                    RoomGraph.load(Path.of(args[2])));
            int seedIndex = preset ? 1 : 3;
            long seed = args.length > seedIndex ? Long.parseLong(args[seedIndex]) : 0;
            DungeonMap map = new DungeonGenerator().generate(layouts, new Random(seed));
            System.out.println("Seed: " + seed);
            System.out.print(render(map));
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Layout preview failed: " + e.getMessage());
            System.exit(2);
        }
    }

    public static String render(DungeonMap map) {
        StringBuilder output = new StringBuilder();
        output.append("Act: ").append(map.getRooms().size()).append(" rooms\n");
        output.append("Grid: x increases right, y increases down; coordinate gaps compressed.\n");
        output.append("Only [number] denotes a room; '+' is a line crossing, not an extra room.\n");
        for (int stage = 1; stage <= 3; stage++) {
            RoomGraph graph = map.getGraph(stage);
            List<RoomGraph.Edge> edges = edgesOf(graph);
            output.append("\nStage ").append(stage).append(" (entry=1, exit=6)\n");
            output.append(grid(graph, edges));
            output.append("Rooms:\n");
            for (Room room : map.getRooms(stage)) {
                output.append("  [").append(room.roomIndex()).append("] (x=")
                    .append(room.x()).append(", y=").append(room.y()).append(") ")
                    .append(room.type()).append('\n');
            }
            output.append("Edges (undirected, this stage only): ")
                .append(edgeNames(edges)).append('\n');
        }
        Map<RoomType, Integer> counts = new EnumMap<>(RoomType.class);
        for (Room room : map.getRooms()) {
            counts.merge(room.type(), 1, Integer::sum);
        }
        output.append("\nTotal:");
        for (RoomType type : RoomType.values()) {
            output.append(' ').append(type).append('=').append(counts.getOrDefault(type, 0));
        }
        return output.append('\n').toString();
    }

    private static List<RoomGraph.Edge> edgesOf(RoomGraph graph) {
        List<RoomGraph.Edge> edges = new ArrayList<>();
        for (int id = 1; id <= 6; id++) {
            for (int next : graph.getNeighbors(id).stream().sorted().toList()) {
                if (id < next) {
                    edges.add(new RoomGraph.Edge(id, next));
                }
            }
        }
        return edges;
    }

    private static String edgeNames(List<RoomGraph.Edge> edges) {
        List<String> names = new ArrayList<>();
        for (RoomGraph.Edge edge : edges) {
            names.add(edge.from() + "-" + edge.to());
        }
        return String.join(", ", names);
    }

    private static String grid(RoomGraph graph, List<RoomGraph.Edge> edges) {
        List<Integer> xs = graph.getPositions().stream().map(RoomGraph.Position::x).distinct().sorted().toList();
        List<Integer> ys = graph.getPositions().stream().map(RoomGraph.Position::y).distinct().sorted().toList();
        char[][] canvas = new char[ys.size() * 2 - 1][(xs.size() - 1) * 6 + 3];
        for (char[] row : canvas) {
            Arrays.fill(row, ' ');
        }
        List<RoomGraph.Edge> listedOnly = new ArrayList<>();
        for (RoomGraph.Edge edge : edges) {
            RoomGraph.Position a = graph.getPosition(edge.from());
            RoomGraph.Position b = graph.getPosition(edge.to());
            if (!canDrawStraight(graph, a, b)) {
                listedOnly.add(edge);
                continue;
            }
            int ax = xs.indexOf(a.x()) * 6 + 1;
            int bx = xs.indexOf(b.x()) * 6 + 1;
            int ay = ys.indexOf(a.y()) * 2;
            int by = ys.indexOf(b.y()) * 2;
            if (ay == by) {
                for (int x = Math.min(ax, bx) + 2; x <= Math.max(ax, bx) - 2; x++) {
                    draw(canvas, ay, x, '-');
                }
            } else {
                for (int y = Math.min(ay, by) + 1; y < Math.max(ay, by); y++) {
                    draw(canvas, y, ax, '|');
                }
            }
        }
        for (RoomGraph.Position position : graph.getPositions()) {
            int x = xs.indexOf(position.x()) * 6;
            int y = ys.indexOf(position.y()) * 2;
            canvas[y][x] = '[';
            canvas[y][x + 1] = (char) ('0' + position.id());
            canvas[y][x + 2] = ']';
        }
        StringBuilder result = new StringBuilder();
        for (char[] row : canvas) {
            result.append(new String(row).stripTrailing()).append('\n');
        }
        if (!listedOnly.isEmpty()) {
            result.append("Listed only (diagonal or passes another room): ")
                .append(edgeNames(listedOnly)).append('\n');
        }
        return result.toString();
    }

    private static boolean canDrawStraight(RoomGraph graph, RoomGraph.Position a, RoomGraph.Position b) {
        if (a.x() != b.x() && a.y() != b.y()) {
            return false;
        }
        for (RoomGraph.Position other : graph.getPositions()) {
            if (a.y() == b.y() && other.y() == a.y()
                    && other.x() > Math.min(a.x(), b.x()) && other.x() < Math.max(a.x(), b.x())) {
                return false;
            }
            if (a.x() == b.x() && other.x() == a.x()
                    && other.y() > Math.min(a.y(), b.y()) && other.y() < Math.max(a.y(), b.y())) {
                return false;
            }
        }
        return true;
    }

    private static void draw(char[][] canvas, int y, int x, char symbol) {
        char previous = canvas[y][x];
        canvas[y][x] = previous == ' ' || previous == symbol ? symbol : '+';
    }
}
