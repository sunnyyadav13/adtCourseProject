package pcp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Connected components by depth-first search (CLRS 20.3, modified) and the
 * metrics of the largest connected component (LCC).
 */
public final class Components {
    private Components() {
    }

    private static final int WHITE = 0, GRAY = 1, BLACK = 2;

    /**
     * Connected components by DFS. Modifications to the textbook DFS:
     * <ul>
     * <li>each call of DFS-VISIT from the outer loop discovers exactly one
     * component, so the vertices it discovers are collected as one list;</li>
     * <li>the recursion of DFS-VISIT is replaced by an explicit stack of
     * (vertex, next-neighbour index) pairs. This visits vertices in exactly
     * the same order as the recursive version but cannot overflow the call
     * stack on long, path-like graphs (e.g. inf-power).</li>
     * </ul>
     * Vertices and neighbours are scanned in increasing label order, so the
     * result is deterministic. O(|V| + |E| log Delta) (sorting adjacency).
     */
    public static List<List<Integer>> connectedComponents(Graph g) {
        int[] labels = g.vertices();
        int n = labels.length;
        Map<Integer, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) {
            index.put(labels[i], i);
        }
        int[][] adj = new int[n][];
        for (int i = 0; i < n; i++) {
            int[] nb = g.sortedNeighbours(labels[i]);
            adj[i] = new int[nb.length];
            for (int k = 0; k < nb.length; k++) {
                adj[i][k] = index.get(nb[k]);
            }
        }
        int[] color = new int[n];
        int[] next = new int[n];                  // next neighbour to scan
        int[] stack = new int[n];
        List<List<Integer>> comps = new ArrayList<>();
        for (int s = 0; s < n; s++) {
            if (color[s] != WHITE) {
                continue;
            }
            List<Integer> comp = new ArrayList<>();
            int top = 0;
            stack[top++] = s;
            color[s] = GRAY;
            comp.add(labels[s]);
            while (top > 0) {
                int u = stack[top - 1];
                if (next[u] < adj[u].length) {
                    int v = adj[u][next[u]++];
                    if (color[v] == WHITE) {           // tree edge (u, v)
                        color[v] = GRAY;
                        comp.add(labels[v]);
                        stack[top++] = v;
                    }
                } else {                               // u finished
                    color[u] = BLACK;
                    top--;
                }
            }
            comps.add(comp);
        }
        return comps;
    }

    /**
     * Induced subgraph on the largest connected component. Ties: the component
     * found first by DFS (the one containing the smallest label).
     */
    public static Graph largestConnectedComponent(Graph g) {
        List<List<Integer>> comps = connectedComponents(g);
        List<Integer> best = new ArrayList<>();
        for (List<Integer> c : comps) {
            if (c.size() > best.size()) {              // strict: keeps the first
                best = c;
            }
        }
        return g.subgraph(best);
    }

    /** |V_LCC|, |E_LCC|, Delta(LCC), min degree and 2|E_LCC|/|V_LCC|. */
    public static final class Metrics {
        public final int vLcc;
        public final long eLcc;
        public final int maxDegree;
        public final int minDegree;
        public final double avgDegree;
        public final int leaves;

        Metrics(int vLcc, long eLcc, int maxDegree, int minDegree, int leaves) {
            this.vLcc = vLcc;
            this.eLcc = eLcc;
            this.maxDegree = maxDegree;
            this.minDegree = minDegree;
            this.leaves = leaves;
            this.avgDegree = vLcc == 0 ? 0.0 : 2.0 * eLcc / vLcc;
        }
    }

    public static Metrics lccMetrics(Graph lcc) {
        int max = 0;
        int min = lcc.numVertices() == 0 ? 0 : Integer.MAX_VALUE;
        int leaves = 0;
        for (int v : lcc.vertices()) {
            int d = lcc.degree(v);
            max = Math.max(max, d);
            min = Math.min(min, d);
            if (d == 1) {
                leaves++;
            }
        }
        return new Metrics(lcc.numVertices(), lcc.numEdges(), max, min, leaves);
    }
}
