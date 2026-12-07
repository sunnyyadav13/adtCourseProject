package pcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Simple undirected, unweighted graph stored as an adjacency map
 * {@code vertex -> set of neighbours}.
 *
 * <p>{@link #addEdge(int, int)} stores both (u, v) and (v, u), ignores
 * self-loops (a simple path never uses them) and collapses duplicate edges
 * (adjacency is a set). Optional node positions and metadata (r, seed, ...)
 * are kept for the generated geometric graphs.
 */
public class Graph {
    public final String name;
    private final Map<Integer, Set<Integer>> adj = new HashMap<>();
    /** Optional coordinates (x, y) of each vertex. */
    public final Map<Integer, double[]> pos = new HashMap<>();
    /** Optional metadata read from / written to file headers. */
    public final Map<String, String> meta = new LinkedHashMap<>();

    public Graph(String name) {
        this.name = name;
    }

    // ------------------------------------------------------------------ build
    public void addVertex(int v) {
        adj.computeIfAbsent(v, k -> new HashSet<>());
    }

    /** Add the undirected edge {u, v}: stores (u, v) and (v, u). */
    public void addEdge(int u, int v) {
        addVertex(u);
        addVertex(v);
        if (u == v) {
            return;                                   // ignore self-loops
        }
        adj.get(u).add(v);
        adj.get(v).add(u);
    }

    // ---------------------------------------------------------------- queries
    public boolean hasVertex(int v) {
        return adj.containsKey(v);
    }

    public boolean hasEdge(int u, int v) {
        Set<Integer> s = adj.get(u);
        return s != null && s.contains(v);
    }

    public int degree(int v) {
        return adj.get(v).size();
    }

    public Set<Integer> neighbours(int v) {
        return Collections.unmodifiableSet(adj.get(v));
    }

    /** Neighbours of v in increasing label order. */
    public int[] sortedNeighbours(int v) {
        int[] a = adj.get(v).stream().mapToInt(Integer::intValue).toArray();
        Arrays.sort(a);
        return a;
    }

    /** All vertex labels in increasing order. */
    public int[] vertices() {
        int[] a = adj.keySet().stream().mapToInt(Integer::intValue).toArray();
        Arrays.sort(a);
        return a;
    }

    public int numVertices() {
        return adj.size();
    }

    /** Number of undirected edges (each counted once). */
    public long numEdges() {
        long s = 0;
        for (Set<Integer> nb : adj.values()) {
            s += nb.size();
        }
        return s / 2;
    }

    /** Every undirected edge once, as {u, v} with u < v, sorted. */
    public List<int[]> edges() {
        List<int[]> out = new ArrayList<>();
        for (int u : vertices()) {
            for (int v : sortedNeighbours(u)) {
                if (u < v) {
                    out.add(new int[] {u, v});
                }
            }
        }
        return out;
    }

    /** Induced subgraph on the given vertices (positions and metadata kept). */
    public Graph subgraph(Collection<Integer> nodes) {
        Set<Integer> keep = new HashSet<>(nodes);
        Graph h = new Graph(name);
        for (int v : keep) {
            h.addVertex(v);
            if (pos.containsKey(v)) {
                h.pos.put(v, pos.get(v));
            }
        }
        for (int v : keep) {
            for (int w : adj.get(v)) {
                if (keep.contains(w)) {
                    h.adj.get(v).add(w);
                }
            }
        }
        h.meta.putAll(meta);
        return h;
    }

    @Override
    public String toString() {
        return "Graph(" + name + ", n=" + numVertices() + ", m=" + numEdges() + ")";
    }
}
