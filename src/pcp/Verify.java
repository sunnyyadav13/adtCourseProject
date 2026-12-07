package pcp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Independent checks: path-cover validity, lower bounds on the optimum and an
 * exact (exponential) solver used to test the heuristics on small graphs.
 */
public final class Verify {
    private Verify() {
    }

    /**
     * Throws AssertionError unless {@code paths} is a valid path cover of g:
     * every path is non-empty, consecutive vertices are adjacent in g, no
     * vertex repeats (paths are simple and vertex-disjoint) and every vertex
     * of g is covered.
     */
    public static void verifyPathCover(Graph g, List<int[]> paths) {
        Set<Integer> seen = new HashSet<>();
        for (int[] p : paths) {
            if (p.length == 0) {
                throw new AssertionError("empty path");
            }
            for (int k = 0; k < p.length; k++) {
                int v = p[k];
                if (!g.hasVertex(v)) {
                    throw new AssertionError("vertex " + v + " not in graph");
                }
                if (!seen.add(v)) {
                    throw new AssertionError("vertex " + v + " appears twice");
                }
                if (k > 0 && !g.hasEdge(p[k - 1], v)) {
                    throw new AssertionError("(" + p[k - 1] + "," + v + ") is not an edge");
                }
            }
        }
        if (seen.size() != g.numVertices()) {
            throw new AssertionError((g.numVertices() - seen.size()) + " vertices not covered");
        }
    }

    /**
     * Leaf lower bound. A degree-1 vertex (leaf) is always an end of its path
     * or a singleton path. If a vertex u has c(u) &gt; 2 leaf neighbours, at
     * most two can be joined to u, so c(u) - 2 of them are singleton paths.
     * With L leaves and F = sum max(0, c(u) - 2): taking s &gt;= F singleton
     * leaves, the other L - s leaves occupy distinct end slots of non-trivial
     * paths (2 per path), so |P| &gt;= s + (L - s)/2 = (L + s)/2 &gt;= (L + F)/2.
     * Isolated vertices add one path each; a non-empty graph needs &gt;= 1.
     */
    public static int leafLowerBound(Graph g) {
        return Heuristics.leafLowerBound(new Heuristics.Compact(g).adj);
    }

    // ------------------------------------------------------ separator bound
    private static List<Integer> component(int[][] adj, boolean[] alive, int s, int banned,
                                           boolean[] mark) {
        List<Integer> comp = new ArrayList<>();
        comp.add(s);
        mark[s] = true;
        for (int i = 0; i < comp.size(); i++) {
            int u = comp.get(i);
            for (int w : adj[u]) {
                if (alive[w] && w != banned && !mark[w]) {
                    mark[w] = true;
                    comp.add(w);
                }
            }
        }
        return comp;
    }

    /** Leaf bound of one component; degrees counted inside it. */
    private static int leafLbOf(int[][] adj, boolean[] alive, List<Integer> comp, int banned) {
        if (comp.size() == 1) {
            return 1;
        }
        int leaves = 0;
        Map<Integer, Integer> cnt = new HashMap<>();
        for (int v : comp) {
            int deg = 0, last = -1;
            for (int w : adj[v]) {
                if (alive[w] && w != banned) {
                    deg++;
                    last = w;
                }
            }
            if (deg == 1) {
                leaves++;
                cnt.merge(last, 1, Integer::sum);
            }
        }
        int forced = 0;
        for (int c : cnt.values()) {
            forced += Math.max(0, c - 2);
        }
        return Math.max(1, (leaves + forced + 1) / 2);
    }

    /** Change of  sum_C LB_leaf(C) - |S|  when v is added to S. */
    private static int gain(int[][] adj, boolean[] alive, int v) {
        int n = adj.length;
        boolean[] mark = new boolean[n];
        List<Integer> comp = component(adj, alive, v, -1, mark);
        int before = leafLbOf(adj, alive, comp, -1);
        boolean[] mark2 = new boolean[n];
        mark2[v] = true;
        int after = 0;
        for (int s : comp) {
            if (!mark2[s]) {
                List<Integer> piece = component(adj, alive, s, v, mark2);
                after += leafLbOf(adj, alive, piece, v);
            }
        }
        return after - before - 1;
    }

    /**
     * Separator lower bound: |P| &gt;= sum over components C of G - S of
     * LB_leaf(C) - |S|, valid for every vertex set S.
     *
     * <p>Proof: deleting the |S| vertices of S from the k paths of an optimal
     * cover leaves at most k + |S| sub-paths (each deletion splits one path
     * into at most two). The sub-paths inside a component C of G - S form a
     * path cover of C, so there are at least LB_leaf(C) of them (a vertex of
     * degree 1 in C must end its sub-path). Hence k + |S| &gt;= sum LB_leaf(C).
     * With S empty this is the leaf bound.
     *
     * <p>S is grown greedily (lazy greedy: a priority queue of possibly stale
     * gains, re-evaluated before use) among vertices of degree &gt;= 3, while
     * the gain is positive. Any S gives a valid bound; the greedy only affects
     * how strong it is.
     */
    public static int separatorLowerBound(Graph g) {
        int[][] adj = new Heuristics.Compact(g).adj;
        int n = adj.length;
        if (n == 0) {
            return 0;
        }
        boolean[] alive = new boolean[n];
        java.util.Arrays.fill(alive, true);
        int total = 0;
        boolean[] seen = new boolean[n];
        for (int v = 0; v < n; v++) {
            if (!seen[v]) {
                total += leafLbOf(adj, alive, component(adj, alive, v, -1, seen), -1);
            }
        }
        // entries {gain, v}: largest gain first, ties smallest v
        PriorityQueue<int[]> heap = new PriorityQueue<>((a, b) ->
                a[0] != b[0] ? Integer.compare(b[0], a[0]) : Integer.compare(a[1], b[1]));
        for (int v = 0; v < n; v++) {
            if (adj[v].length >= 3) {
                heap.add(new int[] {gain(adj, alive, v), v});
            }
        }
        while (!heap.isEmpty()) {
            int v = heap.poll()[1];
            if (!alive[v]) {
                continue;
            }
            int now = gain(adj, alive, v);                  // refresh stale gain
            if (!heap.isEmpty() && now < heap.peek()[0]) {
                heap.add(new int[] {now, v});
                continue;
            }
            if (now <= 0) {
                break;
            }
            alive[v] = false;
            total += now;
        }
        return Math.max(1, total);
    }

    /** Best lower bound we compute (&gt;= the leaf bound). */
    public static int lowerBound(Graph g) {
        return Math.max(leafLowerBound(g), separatorLowerBound(g));
    }

    /**
     * Exact minimum path cover by dynamic programming (small graphs only).
     * ends[mask] = set of vertices v such that some simple path visits exactly
     * the vertices of mask and ends at v (Held-Karp style). Then
     * best[mask] = min over sub-masks S containing mask's lowest vertex with
     * ends[S] != 0 of 1 + best[mask \ S]. O(2^n n^2 + 3^n).
     */
    public static int exactMinPathCover(Graph g) {
        int[] verts = g.vertices();
        int n = verts.length;
        if (n == 0) {
            return 0;
        }
        if (n > 16) {
            throw new IllegalArgumentException("exact solver is exponential (n <= 16)");
        }
        Map<Integer, Integer> idx = new HashMap<>();
        for (int i = 0; i < n; i++) {
            idx.put(verts[i], i);
        }
        int[] nbr = new int[n];
        for (int v : verts) {
            for (int w : g.neighbours(v)) {
                nbr[idx.get(v)] |= 1 << idx.get(w);
            }
        }
        int full = 1 << n;
        int[] ends = new int[full];
        for (int i = 0; i < n; i++) {
            ends[1 << i] = 1 << i;
        }
        for (int mask = 1; mask < full; mask++) {
            int e = ends[mask];
            if (e == 0) {
                continue;
            }
            for (int v = 0; v < n; v++) {
                if ((e >> v & 1) != 0) {
                    int ext = nbr[v] & ~mask;
                    while (ext != 0) {
                        int b = ext & -ext;
                        ext ^= b;
                        ends[mask | b] |= b;
                    }
                }
            }
        }
        int[] best = new int[full];
        java.util.Arrays.fill(best, n + 1);
        best[0] = 0;
        for (int mask = 1; mask < full; mask++) {
            int low = mask & -mask;
            int rest = mask ^ low;
            int sub = rest;
            while (true) {
                int s = sub | low;
                if (ends[s] != 0 && best[mask ^ s] + 1 < best[mask]) {
                    best[mask] = best[mask ^ s] + 1;
                }
                if (sub == 0) {
                    break;
                }
                sub = (sub - 1) & rest;
            }
        }
        return best[full - 1];
    }
}
