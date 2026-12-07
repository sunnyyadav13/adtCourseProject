package pcp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * The four Path Cover heuristics. Every heuristic takes a {@link Graph} and
 * returns a list of paths (arrays of vertex labels).
 *
 * <p>Internally the graph is converted to a compact form: vertices 0..n-1 in
 * increasing label order and adjacency arrays sorted ascending, so every run
 * is deterministic. The optional {@code order} argument (a permutation of the
 * labels, or null for label order) changes the order in which start vertices
 * are tried; it is used by the sensitivity experiments.
 *
 * <pre>
 *  H1  dfsPathCover            DFS forest decomposed into tree branches
 *  H2  greedyExtensionCover    extend a path at both ends while possible
 *  H3  dijkstraMaxCover        corrected Dijkstra-MAX longest-path probe
 *  H4  customCover (DG-RX)     degree-greedy construction + rotation /
 *                              exchange local search that merges paths
 * </pre>
 */
public final class Heuristics {
    private Heuristics() {
    }

    public static final String[] NAMES = {
        "DFS heuristic", "Greedy Extension heuristic",
        "Modified Dijkstra heuristic", "Custom heuristic"};
    public static final String[] SHORT = {"H1_DFS", "H2_Greedy", "H3_Dijkstra", "H4_Custom"};

    /** Run heuristic number h (0..3) with default settings. */
    public static List<int[]> run(int h, Graph g, int[] order, long seed) {
        switch (h) {
            case 0: return dfsPathCover(g, order);
            case 1: return greedyExtensionCover(g, order);
            case 2: return dijkstraMaxCover(g, order, true);
            case 3: return customCover(g, seed);
            default: throw new IllegalArgumentException("heuristic " + h);
        }
    }

    // ================================================================ helpers
    /** Compact form of a graph: labels[i] and sorted adjacency arrays. */
    public static final class Compact {
        public final int[] labels;
        public final int[][] adj;

        public Compact(Graph g) {
            labels = g.vertices();
            Map<Integer, Integer> index = new HashMap<>();
            for (int i = 0; i < labels.length; i++) {
                index.put(labels[i], i);
            }
            adj = new int[labels.length][];
            for (int i = 0; i < labels.length; i++) {
                int[] nb = g.sortedNeighbours(labels[i]);
                adj[i] = new int[nb.length];
                for (int k = 0; k < nb.length; k++) {
                    adj[i][k] = index.get(nb[k]);
                }
            }
        }

        int[] startOrder(int[] order) {
            int n = labels.length;
            int[] out = new int[n];
            if (order == null) {
                for (int i = 0; i < n; i++) {
                    out[i] = i;
                }
                return out;
            }
            for (int i = 0; i < n; i++) {
                out[i] = Arrays.binarySearch(labels, order[i]);
            }
            return out;
        }

        List<int[]> relabel(List<? extends List<Integer>> paths) {
            List<int[]> out = new ArrayList<>(paths.size());
            for (List<Integer> p : paths) {
                int[] q = new int[p.size()];
                for (int k = 0; k < q.length; k++) {
                    q[k] = labels[p.get(k)];
                }
                out.add(q);
            }
            return out;
        }
    }

    // ================================================================ H1: DFS
    /**
     * Heuristic 1 - DFS-based path cover. Run DFS (CLRS 20.3) over the whole
     * graph and split every DFS tree into vertex-disjoint branches: when DFS
     * discovers v from u (tree edge (u, v)),
     * <ul>
     * <li>if u is still the tail of its path (v is u's first child), v is
     * appended to u's path: the traversal keeps going deeper;</li>
     * <li>otherwise DFS has backtracked to u, the path through u continues in
     * u's first subtree, and v starts a new path.</li>
     * </ul>
     * Each new DFS root also starts a new path. Every path is a chain of tree
     * edges (a simple path); every vertex is in exactly one path.
     * Iterative DFS with an explicit stack: O(|V| + |E|).
     */
    public static List<int[]> dfsPathCover(Graph g, int[] order) {
        Compact c = new Compact(g);
        int n = c.adj.length;
        boolean[] visited = new boolean[n];
        List<List<Integer>> tailOf = new ArrayList<>(Collections.nCopies(n, null));
        List<List<Integer>> paths = new ArrayList<>();
        int[] next = new int[n];
        int[] stack = new int[n];
        for (int s : c.startOrder(order)) {
            if (visited[s]) {
                continue;
            }
            visited[s] = true;
            List<Integer> p = new ArrayList<>();
            p.add(s);
            paths.add(p);
            tailOf.set(s, p);
            int top = 0;
            stack[top++] = s;
            while (top > 0) {
                int u = stack[top - 1];
                int[] nb = c.adj[u];
                while (next[u] < nb.length && visited[nb[next[u]]]) {
                    next[u]++;
                }
                if (next[u] == nb.length) {             // u finished
                    top--;
                    continue;
                }
                int v = nb[next[u]++];
                visited[v] = true;                      // tree edge (u, v)
                List<Integer> path;
                if (tailOf.get(u) != null) {            // first child: continue
                    path = tailOf.get(u);
                    tailOf.set(u, null);
                } else {                                // backtracked: new branch
                    path = new ArrayList<>();
                    paths.add(path);
                }
                path.add(v);
                tailOf.set(v, path);
                stack[top++] = v;
            }
        }
        return c.relabel(paths);
    }

    // ========================================================= H2: greedy ext.
    /**
     * Heuristic 2 - greedy extension. Repeatedly take the next uncovered vertex
     * and grow a path from it: while the tail has an uncovered neighbour,
     * append the first such neighbour; when the tail is stuck, extend the head
     * in the same way. Stop when neither end can be extended, add the path to
     * the cover and repeat. The scan pointer ptr[u] never moves backwards, so
     * each adjacency list is read at most once: O(|V| + |E|).
     */
    public static List<int[]> greedyExtensionCover(Graph g, int[] order) {
        Compact c = new Compact(g);
        int n = c.adj.length;
        boolean[] covered = new boolean[n];
        int[] ptr = new int[n];
        List<List<Integer>> paths = new ArrayList<>();
        for (int s : c.startOrder(order)) {
            if (covered[s]) {
                continue;
            }
            covered[s] = true;
            Deque<Integer> path = new ArrayDeque<>();
            path.add(s);
            int w;
            while ((w = nextUncovered(c.adj, ptr, covered, path.peekLast())) >= 0) {
                covered[w] = true;                      // extend the tail
                path.addLast(w);
            }
            while ((w = nextUncovered(c.adj, ptr, covered, path.peekFirst())) >= 0) {
                covered[w] = true;                      // extend the head
                path.addFirst(w);
            }
            paths.add(new ArrayList<>(path));
        }
        return c.relabel(paths);
    }

    private static int nextUncovered(int[][] adj, int[] ptr, boolean[] covered, int u) {
        int[] nb = adj[u];
        int i = ptr[u];
        while (i < nb.length && covered[nb[i]]) {
            i++;
        }
        ptr[u] = i;
        return i < nb.length ? nb[i] : -1;
    }

    // ===================================================== H3: Dijkstra-MAX
    static final int NEG_INF = Integer.MIN_VALUE;

    /**
     * Corrected Dijkstra-MAX from source s on the subgraph induced by the
     * active (uncovered) vertices. Reusable workspace: arrays are allocated
     * once and only the vertices reached are reset afterwards.
     *
     * <p>Corrections to the pseudocode of the specification:
     * <ol>
     * <li>A vertex already extracted (v in S) is never relaxed again. In the
     * original, after s and a neighbour a are extracted, Relax-MAX(a, s) sets
     * s.d = 2, s.pi = a while a.pi = s: the predecessor graph gets a cycle,
     * the "path" cannot be reconstructed and is not simple. The original also
     * calls Increase-Key on a vertex that is no longer in Q.</li>
     * <li>Covered (inactive) vertices are ignored, so successive paths are
     * vertex-disjoint.</li>
     * <li>Vertices are inserted into Q lazily, on their first relaxation. This
     * equals inserting every vertex with key -infinity and stopping at the
     * first -infinity extraction, but one call costs
     * O((n_c + m_c) log n_c) for the component it explores.</li>
     * </ol>
     * With fix 1, v.pi is always extracted before v and v.d = v.pi.d + 1, so
     * the pi-pointers form a tree rooted at s and the pi-chain from any vertex
     * back to s is a simple path with v.d edges. Ties: smaller index first.
     */
    public static final class DijkstraMax {
        final int[][] adj;
        public final int[] d;
        public final int[] pi;
        final boolean[] inS;
        final MaxHeap q;
        public final List<Integer> reached = new ArrayList<>();

        public DijkstraMax(int[][] adj) {
            this.adj = adj;
            int n = adj.length;
            d = new int[n];
            pi = new int[n];
            inS = new boolean[n];
            q = new MaxHeap(n);
            Arrays.fill(d, NEG_INF);
            Arrays.fill(pi, -1);
        }

        /** Run from s; afterwards d / pi / reached describe the search. */
        public void run(int s, boolean[] active) {
            for (int v : reached) {                         // reset last run
                d[v] = NEG_INF;
                pi[v] = -1;
                inS[v] = false;
            }
            reached.clear();
            d[s] = 0;
            reached.add(s);
            q.insert(s, 0);
            while (!q.isEmpty()) {
                int u = q.extractMax();
                inS[u] = true;
                for (int v : adj[u]) {
                    // Each predecessor was extracted earlier. Relaxing a settled vertex
                    // would allow its child to point the predecessor chain back at it.
                    if (!active[v] || inS[v]) {
                        continue;
                    }
                    if (d[v] == NEG_INF && pi[v] == -1 && v != s) {
                        reached.add(v);                     // first time seen
                    }
                    if (d[v] < d[u] + 1) {                  // Relax-MAX(u, v)
                        d[v] = d[u] + 1;
                        pi[v] = u;
                        if (q.contains(v)) {
                            q.increaseKey(v, d[v]);
                        } else {
                            q.insert(v, d[v]);              // fix 3 (lazy)
                        }
                    }
                }
            }
        }

        /** Reached vertex with the largest d (ties: smallest index). */
        public int farthest() {
            int best = -1;
            for (int v : reached) {
                if (best < 0 || d[v] > d[best] || (d[v] == d[best] && v < best)) {
                    best = v;
                }
            }
            return best;
        }

        /** pi-chain from s to t, in order s .. t. */
        public List<Integer> path(int t) {
            List<Integer> p = new ArrayList<>();
            for (int v = t; v != -1; v = pi[v]) {
                p.add(v);
            }
            Collections.reverse(p);
            return p;
        }
    }

    /**
     * Heuristic 3 - modified-Dijkstra path cover. While uncovered vertices
     * remain: take the next uncovered source s, run Dijkstra-MAX on the
     * uncovered subgraph, take the farthest vertex t and rebuild the path
     * s .. t from the pi-pointers. With doubleSweep (default) a second
     * Dijkstra-MAX is run from t (the end of a long path, a better source than
     * an arbitrary s) and the longer of the two paths is kept. The path's
     * vertices are marked covered. Since the second path need not contain s,
     * this repeats until s itself is covered.
     */
    public static List<int[]> dijkstraMaxCover(Graph g, int[] order, boolean doubleSweep) {
        Compact c = new Compact(g);
        int n = c.adj.length;
        boolean[] active = new boolean[n];
        Arrays.fill(active, true);
        DijkstraMax dm = new DijkstraMax(c.adj);
        List<List<Integer>> paths = new ArrayList<>();
        for (int s : c.startOrder(order)) {
            while (active[s]) {
                dm.run(s, active);
                int t = dm.farthest();
                int dt = dm.d[t];
                List<Integer> best = dm.path(t);
                if (doubleSweep && dm.reached.size() > 1) {
                    dm.run(t, active);
                    int u = dm.farthest();
                    if (dm.d[u] > dt) {
                        best = dm.path(u);
                    }
                }
                for (int v : best) {
                    active[v] = false;
                }
                paths.add(best);
            }
        }
        return c.relabel(paths);
    }

    // =================================================== H4: custom (DG-RX)
    /**
     * Construction phase of H4: minimum-residual-degree greedy. rdeg[v] is the
     * number of uncovered neighbours of v.
     * <ul>
     * <li>Each path starts at an uncovered vertex of minimum residual degree
     * (degree-1 vertices must be path ends anyway).</li>
     * <li>Extend the tail, then the head, by the uncovered neighbour of
     * minimum residual degree (Warnsdorff's rule): vertices with few remaining
     * options are used before they become stranded singletons. Ties: smallest
     * index.</li>
     * </ul>
     * A lazy min-heap of (rdeg, v) gives the start vertex. O((|V|+|E|) log |V|).
     */
    public static List<List<Integer>> degreeGreedyPaths(int[][] adj) {
        int n = adj.length;
        boolean[] covered = new boolean[n];
        int[] rdeg = new int[n];
        PriorityQueue<Long> heap = new PriorityQueue<>();
        for (int v = 0; v < n; v++) {
            rdeg[v] = adj[v].length;
            heap.add(((long) rdeg[v] << 32) | v);
        }
        List<List<Integer>> paths = new ArrayList<>();
        while (!heap.isEmpty()) {
            long e = heap.poll();
            int s = (int) (e & 0xffffffffL);
            int r = (int) (e >>> 32);
            if (covered[s] || r != rdeg[s]) {
                continue;                                   // stale entry
            }
            cover(adj, s, covered, rdeg, heap);
            Deque<Integer> path = new ArrayDeque<>();
            path.add(s);
            int w;
            while ((w = bestNext(adj, path.peekLast(), covered, rdeg)) >= 0) {
                cover(adj, w, covered, rdeg, heap);
                path.addLast(w);
            }
            while ((w = bestNext(adj, path.peekFirst(), covered, rdeg)) >= 0) {
                cover(adj, w, covered, rdeg, heap);
                path.addFirst(w);
            }
            paths.add(new ArrayList<>(path));
        }
        return paths;
    }

    private static void cover(int[][] adj, int v, boolean[] covered, int[] rdeg,
                              PriorityQueue<Long> heap) {
        covered[v] = true;
        for (int w : adj[v]) {
            if (!covered[w]) {
                rdeg[w]--;
                heap.add(((long) rdeg[w] << 32) | w);
            }
        }
    }

    private static int bestNext(int[][] adj, int u, boolean[] covered, int[] rdeg) {
        int best = -1;
        for (int w : adj[u]) {                  // adj sorted: ties -> smallest
            if (!covered[w] && (best < 0 || rdeg[w] < rdeg[best])) {
                best = w;
            }
        }
        return best;
    }

    /**
     * Mutable path cover with O(1) look-up of each vertex's path id and
     * position, supporting the three local-search moves of H4.
     */
    static final class PathSet {
        final Map<Integer, List<Integer>> paths = new HashMap<>();
        final int[] pid;
        final int[] pos;
        final List<Integer> ids = new ArrayList<>();       // alive path ids
        final Map<Integer, Integer> slot = new HashMap<>(); // id -> index in ids
        int nextId = 0;

        PathSet(int n, List<List<Integer>> init) {
            pid = new int[n];
            pos = new int[n];
            for (List<Integer> p : init) {
                newPath(new ArrayList<>(p));
            }
        }

        int newPath(List<Integer> p) {
            int i = nextId++;
            paths.put(i, p);
            slot.put(i, ids.size());
            ids.add(i);
            reindex(i, 0);
            return i;
        }

        void delete(int i) {
            paths.remove(i);
            int k = slot.remove(i);
            int last = ids.remove(ids.size() - 1);
            if (last != i) {
                ids.set(k, last);
                slot.put(last, k);
            }
        }

        void reindex(int i, int start) {
            List<Integer> p = paths.get(i);
            for (int k = start; k < p.size(); k++) {
                pid[p.get(k)] = i;
                pos[p.get(k)] = k;
            }
        }

        int count() {
            return paths.size();
        }

        boolean isEnd(int v) {
            return pos[v] == 0 || pos[v] == paths.get(pid[v]).size() - 1;
        }

        /** Reverse v's path if needed so that v is its last vertex. */
        List<Integer> orientLast(int v) {
            int i = pid[v];
            List<Integer> p = paths.get(i);
            if (pos[v] != p.size() - 1) {
                Collections.reverse(p);
                reindex(i, 0);
            }
            return p;
        }

        /** MERGE: e, f are adjacent ends of different paths; join them. */
        void merge(int e, int f) {
            List<Integer> p = orientLast(e);
            int i = pid[e];
            List<Integer> q = orientLast(f);
            int j = pid[f];
            Collections.reverse(q);                         // q starts with f
            int start = p.size();
            p.addAll(q);
            delete(j);
            reindex(i, start);
        }

        /**
         * ROTATE (Posa rotation). e is an end of P = (p0 .. w=p_i, p_{i+1} ..
         * p_k=e) and w ~ e. Result: (p0 .. p_i, p_k, p_{k-1} .. p_{i+1}).
         * Returns the new free end p_{i+1}.
         */
        int rotate(int e, int w) {
            List<Integer> p = orientLast(e);
            int i = pid[e];
            int a = pos[w] + 1;
            Collections.reverse(p.subList(a, p.size()));
            reindex(i, a);
            return p.get(p.size() - 1);
        }

        /**
         * EXCHANGE. e is an end of P, x an interior vertex of another path Q,
         * e ~ x. Attach P to x and cut Q at x: one side of Q goes with P, the
         * other side stays as a separate path whose cut end is returned as the
         * new free end. The number of paths is unchanged.
         */
        int exchange(int e, int x, boolean keepRight) {
            List<Integer> p = orientLast(e);
            int i = pid[e];
            int j = pid[x];
            List<Integer> q = paths.get(j);
            int k = pos[x];
            List<Integer> moved, rest;
            if (keepRight) {                    // P + (x .. q_last); left stays
                moved = new ArrayList<>(q.subList(k, q.size()));
                rest = new ArrayList<>(q.subList(0, k));
            } else {                            // P + (x .. q_0); right stays
                moved = new ArrayList<>(q.subList(0, k + 1));
                Collections.reverse(moved);
                rest = new ArrayList<>(q.subList(k + 1, q.size()));
            }
            int start = p.size();
            p.addAll(moved);
            reindex(i, start);
            paths.put(j, rest);
            reindex(j, 0);
            return keepRight ? rest.get(rest.size() - 1) : rest.get(0);
        }

        List<List<Integer>> result() {
            List<Integer> keys = new ArrayList<>(paths.keySet());
            Collections.sort(keys);
            List<List<Integer>> out = new ArrayList<>();
            for (int k : keys) {
                out.add(paths.get(k));
            }
            return out;
        }
    }

    /** Leaf lower bound on the compact graph (see {@link Verify}). */
    static int leafLowerBound(int[][] adj) {
        int n = adj.length;
        if (n == 0) {
            return 0;
        }
        int isolated = 0, leaves = 0;
        int[] cnt = new int[n];
        for (int v = 0; v < n; v++) {
            if (adj[v].length == 0) {
                isolated++;
            } else if (adj[v].length == 1) {
                leaves++;
                cnt[adj[v][0]]++;
            }
        }
        int forced = 0;
        for (int c : cnt) {
            forced += Math.max(0, c - 2);
        }
        return Math.max(1, isolated + (leaves + forced + 1) / 2);
    }

    /** Default local-search budget. */
    public static int defaultPatience(int n) {
        return Math.max(1000, 2 * n);
    }

    public static final int DEFAULT_WALK_LEN = 100;

    /**
     * Improvement phase of H4: randomised rotation / exchange walks.
     * One attempt picks a random path end e (the "free end") and walks:
     * <ol type="a">
     * <li>if e is adjacent to an end f of another path: MERGE (|P| - 1);</li>
     * <li>otherwise pick a random neighbour w of e that is not e's path
     * neighbour: w on e's own path gives a Posa ROTATION, w inside another
     * path gives an EXCHANGE; either way e moves to a new free end.</li>
     * </ol>
     * Rotations and exchanges keep |P| fixed and every path simple, so the
     * cover stays valid; merges only decrease |P|. Stop when |P| reaches the
     * leaf lower bound (certified optimal) or after {@code patience}
     * consecutive attempts without a merge.
     */
    public static List<List<Integer>> improvePaths(int[][] adj, List<List<Integer>> init,
                                                   Random rng, int patience, int walkLen) {
        int n = adj.length;
        PathSet ps = new PathSet(n, init);
        int lb = leafLowerBound(adj);
        int fails = 0;
        int[] cand = new int[0];
        while (ps.count() > lb && fails < patience) {
            int id = ps.ids.get(rng.nextInt(ps.ids.size()));
            List<Integer> p = ps.paths.get(id);
            int e = rng.nextDouble() < 0.5 ? p.get(0) : p.get(p.size() - 1);
            boolean merged = false;
            for (int step = 0; step < walkLen; step++) {
                int[] nb = adj[e];
                if (cand.length < nb.length) {
                    cand = new int[nb.length];
                }
                int ce = 0;
                for (int f : nb) {
                    if (ps.pid[f] != ps.pid[e] && ps.isEnd(f)) {
                        cand[ce++] = f;
                    }
                }
                if (ce > 0) {
                    ps.merge(e, cand[rng.nextInt(ce)]);
                    merged = true;
                    break;
                }
                int pe = ps.pos[e], ide = ps.pid[e];
                int co = 0;
                for (int w : nb) {
                    if (!(ps.pid[w] == ide && Math.abs(ps.pos[w] - pe) == 1)) {
                        cand[co++] = w;
                    }
                }
                if (co == 0) {
                    break;
                }
                int w = cand[rng.nextInt(co)];
                if (ps.pid[w] == ide) {
                    e = ps.rotate(e, w);
                } else {
                    e = ps.exchange(e, w, rng.nextDouble() < 0.5);
                }
            }
            // A merge removes a path and exposes new endpoints. Give the new cover a fresh budget.
            fails = merged ? 0 : fails + 1;
        }
        return ps.result();
    }

    /**
     * Heuristic 4 - DG-RX: Degree-Greedy construction followed by
     * Rotation/eXchange local search that merges paths. Uses only the graph
     * structure (never node positions). The seed fixes the random walk.
     */
    public static List<int[]> customCover(Graph g, long seed, int patience, int walkLen) {
        Compact c = new Compact(g);
        List<List<Integer>> paths = degreeGreedyPaths(c.adj);
        paths = improvePaths(c.adj, paths, new Random(seed), patience, walkLen);
        return c.relabel(paths);
    }

    public static List<int[]> customCover(Graph g, long seed) {
        return customCover(g, seed, defaultPatience(g.numVertices()), DEFAULT_WALK_LEN);
    }

    public static List<int[]> customCover(Graph g) {
        return customCover(g, 2026L);
    }

    /** H4 construction phase only (for the ablation study). */
    public static List<int[]> degreeGreedyCover(Graph g) {
        Compact c = new Compact(g);
        return c.relabel(degreeGreedyPaths(c.adj));
    }
}
