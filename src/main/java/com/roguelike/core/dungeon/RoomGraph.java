package com.roguelike.core.dungeon;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import java.util.Properties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** 显式提供坐标和无向连接；本类不会自动补边或猜测正式布局。 */
public final class RoomGraph {
    public record Position(int id, int x, int y) {
        public Position {
            if (id <= 0) {
                throw new IllegalArgumentException("Room id must be positive");
            }
        }
    }

    public record Edge(int from, int to) {}

    private final Map<Integer, Position> positions;
    private final Map<Integer, Set<Integer>> neighbors;

    /** 加载 UTF-8 Properties：rooms=id:x:y;...，edges=from:to;...。 */
    public static RoomGraph load(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path)) {
            return parse(reader);
        }
    }

    /** 从类路径加载同一预设的三个小层，兼容资源目录和 JAR。 */
    public static List<RoomGraph> loadPreset(String name) throws IOException {
        if (name == null || !name.matches("[a-z0-9][a-z0-9_-]*")) {
            throw new IllegalArgumentException("Invalid preset name");
        }
        List<RoomGraph> stages = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            String path = "/dungeon/layouts/" + name + "/stage-" + i + ".properties";
            InputStream input = RoomGraph.class.getResourceAsStream(path);
            if (input == null) throw new IOException("Missing layout: " + path);
            try (Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                RoomGraph graph = parse(reader);
                graph.validateStage();
                stages.add(graph);
            }
        }
        return List.copyOf(stages);
    }

    private static RoomGraph parse(Reader reader) throws IOException {
        Properties data = new Properties();
        data.load(reader);
        if (!data.stringPropertyNames().equals(Set.of("rooms", "edges"))) {
            throw new IllegalArgumentException("Layout requires exactly rooms and edges properties");
        }
        List<Position> positions = new ArrayList<>();
        for (String entry : data.getProperty("rooms").split(";", -1)) {
            int[] values = parseEntry(entry, 3);
            positions.add(new Position(values[0], values[1], values[2]));
        }
        List<Edge> edges = new ArrayList<>();
        String connections = data.getProperty("edges").trim();
        if (!connections.isEmpty()) {
            for (String entry : connections.split(";", -1)) {
                int[] values = parseEntry(entry, 2);
                edges.add(new Edge(values[0], values[1]));
            }
        }
        return new RoomGraph(positions, edges);
    }

    private static int[] parseEntry(String entry, int fieldCount) {
        String[] fields = entry.trim().split(":", -1);
        if (fields.length != fieldCount) {
            throw new IllegalArgumentException("Invalid layout entry: " + entry);
        }
        int[] values = new int[fieldCount];
        for (int i = 0; i < fields.length; i++) {
            values[i] = Integer.parseInt(fields[i].trim());
        }
        return values;
    }

    public RoomGraph(Collection<Position> positions, Collection<Edge> edges) {
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(edges, "edges");
        if (positions.isEmpty()) {
            throw new IllegalArgumentException("Layout must contain rooms");
        }
        Map<Integer, Position> byId = new LinkedHashMap<>();
        Set<String> coordinates = new HashSet<>();
        Map<Integer, Set<Integer>> links = new LinkedHashMap<>();
        for (Position position : positions) {
            Objects.requireNonNull(position, "position");
            if (byId.putIfAbsent(position.id(), position) != null) {
                throw new IllegalArgumentException("Duplicate room id: " + position.id());
            }
            if (!coordinates.add(position.x() + "," + position.y())) {
                throw new IllegalArgumentException("Duplicate grid position");
            }
            links.put(position.id(), new LinkedHashSet<>());
        }
        for (Edge edge : edges) {
            Objects.requireNonNull(edge, "edge");
            if (!links.containsKey(edge.from()) || !links.containsKey(edge.to())) {
                throw new IllegalArgumentException("Edge refers to an unknown room");
            }
            if (edge.from() == edge.to()) {
                throw new IllegalArgumentException("Self connections are not allowed");
            }
            links.get(edge.from()).add(edge.to());
            links.get(edge.to()).add(edge.from());
        }
        this.positions = java.util.Collections.unmodifiableMap(byId);
        Map<Integer, Set<Integer>> readOnlyLinks = new LinkedHashMap<>();
        links.forEach((id, adjacent) -> readOnlyLinks.put(id, Set.copyOf(adjacent)));
        this.neighbors = Map.copyOf(readOnlyLinks);
    }

    public Collection<Position> getPositions() {
        return positions.values();
    }

    public Position getPosition(int roomId) {
        Position position = positions.get(roomId);
        if (position == null) {
            throw new IllegalArgumentException("Unknown room: " + roomId);
        }
        return position;
    }

    public Set<Integer> getNeighbors(int roomId) {
        getPosition(roomId);
        return neighbors.get(roomId);
    }

    public boolean areAdjacent(int from, int to) {
        getPosition(to);
        return getNeighbors(from).contains(to);
    }

    public Set<Integer> getReachableRooms(int start) {
        getPosition(start);
        Set<Integer> visited = new LinkedHashSet<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            for (int next : neighbors.get(queue.remove())) {
                if (visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return Set.copyOf(visited);
    }

    public boolean isConnected() {
        return getReachableRooms(positions.keySet().iterator().next()).size() == positions.size();
    }

    /** v1.2 每小层六房，入口 #1、出口 #6；不添加未知的坐标布局限制。 */
    public void validateStage() {
        if (positions.size() != 6) {
            throw new IllegalArgumentException("Each stage must contain exactly 6 rooms");
        }
        for (int id = 1; id <= 6; id++) {
            getPosition(id);
            if (getNeighbors(id).isEmpty()) {
                throw new IllegalArgumentException("Isolated room: " + id);
            }
        }
        if (!isConnected() || !getReachableRooms(1).contains(6)) {
            throw new IllegalArgumentException("Stage must be connected with exit reachable from entry");
        }
    }
}
