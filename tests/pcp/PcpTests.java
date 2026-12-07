package pcp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Correctness tests. No test framework is used (JUnit is an external
 * library), so this class contains a minimal test runner.
 *
 * <pre>
 *   javac -d out $(find src tests -name "*.java")
 *   java -cp out pcp.PcpTests
 * </pre>
 * Exit code 0 if every test passes, 1 otherwise.
 */
public final class PcpTests {

    // ================================================== tiny test framework
    interface Test {
        void run() throws Exception;
    }

    private static final Map<String, Test> TESTS = new LinkedHashMap<>();

    private static void test(String name, Test t) {
        TESTS.put(name, t);
    }

    static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    static void eq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    static void throwsEx(Class<? extends Throwable> type, Test t, String msg) {
        try {
            t.run();
        } catch (Throwable e) {
            if (type.isInstance(e)) {
                return;
            }
            throw new AssertionError(msg + ": wrong exception " + e);
        }
        throw new AssertionError(msg + ": no exception thrown");
    }

    // ================================================== graph builders
    static Graph make(int[][] edges, int... vertices) {
        Graph g = new Graph("t");
        for (int v : vertices) {
            g.addVertex(v);
        }
        for (int[] e : edges) {
            g.addEdge(e[0], e[1]);
        }
        return g;
    }

    static Graph pathGraph(int n) {
        int[][] e = new int[n - 1][];
        for (int i = 1; i < n; i++) {
            e[i - 1] = new int[] {i, i + 1};
        }
        return make(e);
    }

    static Graph cycleGraph(int n) {
        int[][] e = new int[n][];
        for (int i = 1; i <= n; i++) {
            e[i - 1] = new int[] {i, i % n + 1};
        }
        return make(e);
    }

    static Graph completeGraph(int n) {
        List<int[]> e = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            for (int j = i + 1; j <= n; j++) {
                e.add(new int[] {i, j});
            }
        }
        return make(e.toArray(new int[0][]));
    }

    static Graph starGraph(int k) {                       // centre 1, leaves 2..k+1
        int[][] e = new int[k][];
        for (int i = 2; i <= k + 1; i++) {
            e[i - 2] = new int[] {1, i};
        }
        return make(e);
    }

    static Graph petersen() {
        List<int[]> e = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            e.add(new int[] {i + 1, (i + 1) % 5 + 1});         // outer cycle
            e.add(new int[] {i + 1, i + 6});                   // spokes
            e.add(new int[] {i + 6, (i + 2) % 5 + 6});         // inner star
        }
        return make(e.toArray(new int[0][]));
    }

    static Graph randomGraph(int n, double p, Random rng) {
        Graph g = new Graph("gnp");
        for (int v = 1; v <= n; v++) {
            g.addVertex(v);
        }
        for (int i = 1; i <= n; i++) {
            for (int j = i + 1; j <= n; j++) {
                if (rng.nextDouble() < p) {
                    g.addEdge(i, j);
                }
            }
        }
        return g;
    }

    static final int[][] TREE = {{1, 2}, {1, 3}, {2, 4}, {2, 5}, {3, 6}};

    /** Fixture: name, graph and its hand-verified optimum |P|. */
    static final class Fixture {
        final String name;
        final Graph g;
        final int opt;

        Fixture(String name, Graph g, int opt) {
            this.name = name;
            this.g = g;
            this.opt = opt;
        }
    }

    static List<Fixture> fixtures() {
        List<Fixture> f = new ArrayList<>();
        f.add(new Fixture("single vertex", make(new int[0][], 7), 1));
        f.add(new Fixture("K2", make(new int[][] {{1, 2}}), 1));
        f.add(new Fixture("P6 (path)", pathGraph(6), 1));
        f.add(new Fixture("C7 (cycle)", cycleGraph(7), 1));
        f.add(new Fixture("K5 (complete)", completeGraph(5), 1));
        f.add(new Fixture("K1,5 (star)", starGraph(5), 4));        // centre takes 2 leaves
        f.add(new Fixture("Petersen", petersen(), 1));             // has a Hamilton path
        f.add(new Fixture("spider 3 legs",
                make(new int[][] {{1, 2}, {2, 3}, {1, 4}, {4, 5}, {1, 6}, {6, 7}}), 2));
        f.add(new Fixture("tree example", make(TREE), 2));
        List<int[]> k24 = new ArrayList<>();
        for (int a : new int[] {1, 2}) {
            for (int b : new int[] {3, 4, 5, 6}) {
                k24.add(new int[] {a, b});
            }
        }
        f.add(new Fixture("K2,4", make(k24.toArray(new int[0][])), 2));
        return f;
    }

    static String str(List<int[]> paths) {
        StringBuilder sb = new StringBuilder("[");
        for (int[] p : paths) {
            sb.append(Arrays.toString(p));
        }
        return sb.append(']').toString();
    }

    // ================================================== the tests
    static {
        // ---------------------------------------------------------- heap
        test("heap: extraction order equals sorting", () -> {
            Random rng = new Random(1);
            MaxHeap h = new MaxHeap(200);
            int[] keys = new int[200];
            for (int i = 0; i < 200; i++) {
                keys[i] = rng.nextInt(101) - 50;
                h.insert(i, keys[i]);
            }
            List<int[]> ref = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                ref.add(new int[] {keys[i], i});
            }
            ref.sort((a, b) -> a[0] != b[0] ? b[0] - a[0] : a[1] - b[1]);
            for (int[] r : ref) {
                eq(r[1], h.extractMax(), "extract order");
            }
            check(h.isEmpty(), "heap empty at the end");
        });
        test("heap: increase-key and membership", () -> {
            Random rng = new Random(2);
            MaxHeap h = new MaxHeap(100);
            int[] ref = new int[100];
            for (int i = 0; i < 100; i++) {
                ref[i] = rng.nextInt(1000);
                h.insert(i, ref[i]);
            }
            for (int t = 0; t < 300; t++) {
                int i = rng.nextInt(100);
                ref[i] += rng.nextInt(500);
                h.increaseKey(i, ref[i]);
            }
            boolean[] gone = new boolean[100];
            while (!h.isEmpty()) {
                int item = h.extractMax();
                int max = Integer.MIN_VALUE;
                for (int i = 0; i < 100; i++) {
                    if (!gone[i]) {
                        max = Math.max(max, ref[i]);
                    }
                }
                eq(max, ref[item], "extracted key is the maximum");
                check(!h.contains(item), "extracted item no longer contained");
                gone[item] = true;
            }
        });
        test("heap: boundary cases", () -> {
            MaxHeap h = new MaxHeap(3);
            throwsEx(IllegalStateException.class, h::extractMax, "underflow");
            h.insert(0, 1);
            throwsEx(IllegalArgumentException.class, () -> h.insert(0, 2), "duplicate insert");
            throwsEx(IllegalArgumentException.class, () -> h.increaseKey(0, 0), "smaller key");
            throwsEx(IllegalArgumentException.class, () -> h.increaseKey(1, 5), "not in heap");
            eq(0, h.extractMax(), "single item");
        });

        // ---------------------------------------------------------- graph / LCC
        test("graph: undirected, self-loops and duplicates", () -> {
            Graph g = make(new int[][] {{1, 2}, {2, 1}, {1, 2}, {3, 3}});
            check(g.hasEdge(1, 2) && g.hasEdge(2, 1), "both directions stored");
            eq(1L, g.numEdges(), "duplicates collapsed");
            eq(3, g.numVertices(), "self-loop vertex kept");
            eq(0, g.degree(3), "self-loop ignored");
        });
        test("LCC: components and metrics checked by hand", () -> {
            // components {1,2,3,4} (path + chord), {5,6,7} (triangle), {8}
            Graph g = make(new int[][] {{1, 2}, {2, 3}, {3, 4}, {1, 3}, {5, 6}, {6, 7}, {5, 7}}, 8);
            List<List<Integer>> comps = Components.connectedComponents(g);
            eq(3, comps.size(), "number of components");
            eq(Arrays.asList(1, 2, 3, 4), sorted(comps.get(0)), "first component");
            eq(Arrays.asList(5, 6, 7), sorted(comps.get(1)), "second component");
            eq(Arrays.asList(8), comps.get(2), "isolated vertex");
            Graph lcc = Components.largestConnectedComponent(g);
            Components.Metrics m = Components.lccMetrics(lcc);
            eq(4, m.vLcc, "|V_LCC|");
            eq(4L, m.eLcc, "|E_LCC|");
            eq(3, m.maxDegree, "Delta (vertex 3)");
            eq(2.0, m.avgDegree, "average degree 2*4/4");
        });
        test("LCC: ties keep the first component; empty graph", () -> {
            Graph g = make(new int[][] {{5, 6}, {1, 2}});
            eq("[1, 2]", Arrays.toString(Components.largestConnectedComponent(g).vertices()), "tie");
            eq(0, Components.largestConnectedComponent(new Graph("e")).numVertices(), "empty");
        });
        test("LCC: DFS is not recursive (100000-vertex path)", () -> {
            eq(100_000, Components.largestConnectedComponent(pathGraph(100_000)).numVertices(),
               "long path");
        });

        // ---------------------------------------------------------- I/O
        test("I/O: MTX symmetric with size line and isolated vertices", () -> {
            Path p = tmp("%%MatrixMarket matrix coordinate pattern symmetric\n"
                    + "% comment\n5 5 3\n2 1\n3 2\n3 1\n", ".mtx");
            GraphIO.Loaded l = GraphIO.read(p.toString());
            eq(5, l.n, "declared n");
            eq(5, l.graph.numVertices(), "vertices 4 and 5 isolated");
            eq(3L, l.graph.numEdges(), "edges");
            check(l.graph.hasEdge(1, 2) && l.graph.hasEdge(2, 1), "symmetric");
        });
        test("I/O: EDGES with comments and a weight column", () -> {
            Path p = tmp("% sym unweighted\n% 2 3 3\n1 2\n2 3 1.5\n\n", ".edges");
            GraphIO.Loaded l = GraphIO.read(p.toString());
            eq(3, l.n, "n");
            eq(2L, l.graph.numEdges(), "edges");
        });
        test("I/O: augmented EDGES round trip keeps isolated vertices", () -> {
            Graph g = GeometricGenerator.generateGeometricGraph(50, 0.2, new Random(3), "g");
            Path p = Files.createTempFile("pcp", ".edges");
            Map<String, String> head = new LinkedHashMap<>();
            head.put("n", "50");
            GraphIO.writeEdges(g, p.toString(), head, true);
            GraphIO.Loaded l = GraphIO.read(p.toString());
            Files.delete(p);
            eq(50, l.n, "n");
            eq(Arrays.toString(g.vertices()), Arrays.toString(l.graph.vertices()), "vertices");
            eq(g.numEdges(), l.graph.numEdges(), "edge count");
            for (int[] e : g.edges()) {
                check(l.graph.hasEdge(e[0], e[1]), "edge kept");
            }
            for (int v : g.vertices()) {
                check(Math.abs(g.pos.get(v)[0] - l.graph.pos.get(v)[0]) < 1e-5, "x kept");
                check(Math.abs(g.pos.get(v)[1] - l.graph.pos.get(v)[1]) < 1e-5, "y kept");
            }
        });

        // ---------------------------------------------------------- generator
        test("generator: r = 0 and r = sqrt(2)", () -> {
            double[][] pts = GeometricGenerator.randomPoints(30, new Random(5));
            eq(0L, GeometricGenerator.fromPoints(pts, 0.0, "g").numEdges(), "no edges");
            eq(435L, GeometricGenerator.fromPoints(pts, Math.sqrt(2), "g").numEdges(), "complete");
        });
        test("generator: edges are exactly the pairs within distance r", () -> {
            double[][] pts = GeometricGenerator.randomPoints(80, new Random(6));
            double r = 0.15;
            Graph g = GeometricGenerator.fromPoints(pts, r, "g");
            for (int i = 0; i < 80; i++) {
                for (int j = 0; j < 80; j++) {
                    if (i != j) {
                        boolean close = Math.hypot(pts[i][0] - pts[j][0], pts[i][1] - pts[j][1]) <= r;
                        eq(close, g.hasEdge(i + 1, j + 1), "edge " + i + "," + j);
                    }
                }
            }
        });
        test("generator: deterministic for a fixed seed", () -> {
            Graph a = GeometricGenerator.generateGeometricGraph(40, 0.2, new Random(9), "a");
            Graph b = GeometricGenerator.generateGeometricGraph(40, 0.2, new Random(9), "b");
            eq(str(a.edges()), str(b.edges()), "same edges");
        });
        test("generator: LCC monotone in r; search hits the windows", () -> {
            double[][] pts = GeometricGenerator.randomPoints(200, new Random(4));
            int prev = 0;
            for (int r = 0; r < 30; r++) {
                int s = Components.largestConnectedComponent(
                        GeometricGenerator.fromPoints(pts, r / 100.0, "g")).numVertices();
                check(s >= prev, "monotone at r=" + r);
                prev = s;
            }
            double[][] windows = {{0.5, 0.6}, {0.9, 0.95}, {0.7, 0.79}};
            for (double[] w : windows) {
                GeometricGenerator.SearchResult res =
                        GeometricGenerator.generateWithLccTarget(200, w[0], w[1], 4, null);
                check(Math.ceil(w[0] * 200 - 1e-9) <= res.lccSize
                      && res.lccSize <= Math.floor(w[1] * 200 + 1e-9), "inside window");
                eq(res.lccSize, Components.largestConnectedComponent(res.graph).numVertices(),
                   "reported LCC size");
            }
            // with a single seed, the binary search may step over a narrow window
            boolean stepped = false;
            for (long seed = 1; seed <= 50 && !stepped; seed++) {
                stepped = GeometricGenerator.findRadius(200, 0.5, 0.52, seed, 60, null) == null;
            }
            check(stepped, "some seed steps over the window (needs the seed retry)");
        });

        // ---------------------------------------------------------- heuristics
        test("exact solver and lower bounds on the fixtures", () -> {
            for (Fixture f : fixtures()) {
                eq(f.opt, Verify.exactMinPathCover(f.g), "exact optimum of " + f.name);
                check(Verify.lowerBound(f.g) <= f.opt, "LB <= opt on " + f.name);
            }
        });
        test("every heuristic is valid and not below the optimum on the fixtures", () -> {
            for (Fixture f : fixtures()) {
                for (int h = 0; h < 4; h++) {
                    List<int[]> paths = Heuristics.run(h, f.g, null, 2026);
                    Verify.verifyPathCover(f.g, paths);
                    check(paths.size() >= f.opt, Heuristics.NAMES[h] + " on " + f.name);
                }
            }
        });
        test("custom heuristic is optimal on the fixtures", () -> {
            for (Fixture f : fixtures()) {
                eq(f.opt, Heuristics.customCover(f.g).size(), f.name);
            }
        });
        test("random small graphs against the exact optimum", () -> {
            Random rng = new Random(11);
            int trials = 150, hits = 0;
            double[] ps = {0.15, 0.3, 0.5};
            for (int t = 0; t < trials; t++) {
                Graph g = Components.largestConnectedComponent(
                        randomGraph(1 + rng.nextInt(10), ps[rng.nextInt(3)], rng));
                int opt = Verify.exactMinPathCover(g);
                check(Verify.leafLowerBound(g) <= opt, "leaf bound");
                check(Verify.separatorLowerBound(g) <= opt, "separator bound " + str(g.edges()));
                for (int h = 0; h < 4; h++) {
                    List<int[]> paths = Heuristics.run(h, g, null, 2026);
                    Verify.verifyPathCover(g, paths);
                    check(paths.size() >= opt, Heuristics.NAMES[h]);
                }
                if (Heuristics.customCover(g).size() == opt) {
                    hits++;
                }
            }
            check(hits >= 0.95 * trials, "custom optimal on >= 95%, got " + hits);
        });
        test("random start orders keep every cover valid", () -> {
            Graph g = randomGraph(40, 0.08, new Random(3));
            for (int seed = 0; seed < 5; seed++) {
                List<Integer> order = new ArrayList<>();
                for (int v : g.vertices()) {
                    order.add(v);
                }
                Collections.shuffle(order, new Random(seed));
                int[] o = order.stream().mapToInt(Integer::intValue).toArray();
                for (int h = 0; h < 4; h++) {
                    Verify.verifyPathCover(g, Heuristics.run(h, g, o, seed));
                }
            }
        });
        //      1
        //     / \          DFS from 1 (neighbours in increasing order):
        //    2   3         1 -> 2 -> 4 (branch 1), back to 2 -> 5 (new branch),
        //   / \   \        back to 1 -> 3 -> 6 (new branch)
        //  4   5   6
        test("hand trace: DFS heuristic", () ->
            eq("[[1, 2, 4][5][3, 6]]", str(Heuristics.dfsPathCover(make(TREE), null)), "DFS"));
        test("hand trace: greedy extension", () ->
            // start 1: tail 1->2->4 (stuck), head 1->3->6: path 6-3-1-2-4; then [5]
            eq("[[6, 3, 1, 2, 4][5]]", str(Heuristics.greedyExtensionCover(make(TREE), null)),
               "greedy"));
        test("hand trace: modified Dijkstra", () ->
            // sweep 1 from 1 reaches 4 at d=2 (ties -> smaller label); sweep 2
            // from 4 reaches 6 at d=4: path 4-2-1-3-6; then [5]
            eq("[[4, 2, 1, 3, 6][5]]", str(Heuristics.dijkstraMaxCover(make(TREE), null, true)),
               "dijkstra"));
        test("Dijkstra-MAX distances on a path and on C5", () -> {
            Heuristics.Compact c = new Heuristics.Compact(pathGraph(6));
            boolean[] act = new boolean[6];
            Arrays.fill(act, true);
            Heuristics.DijkstraMax dm = new Heuristics.DijkstraMax(c.adj);
            dm.run(0, act);
            for (int v = 0; v < 6; v++) {
                eq(v, dm.d[v], "d on a path");
            }
            Heuristics.Compact c5 = new Heuristics.Compact(cycleGraph(5));
            Heuristics.DijkstraMax dm5 = new Heuristics.DijkstraMax(c5.adj);
            boolean[] act5 = new boolean[5];
            Arrays.fill(act5, true);
            dm5.run(0, act5);
            eq(4, dm5.d[dm5.farthest()], "4-edge path around C5, not the 2-edge shortest");
        });
        test("the literal Dijkstra-MAX pseudocode creates a pi-cycle", () -> {
            // path 0-1-2, relaxing *all* neighbours as in the specification
            int[][] adj = {{1}, {0, 2}, {1}};
            int[] d = {0, Integer.MIN_VALUE, Integer.MIN_VALUE};
            int[] pi = {-1, -1, -1};
            MaxHeap q = new MaxHeap(3);
            for (int v = 0; v < 3; v++) {
                q.insert(v, d[v]);
            }
            boolean increasedExtracted = false;
            while (!q.isEmpty()) {
                int u = q.extractMax();
                for (int v : adj[u]) {
                    if (d[v] < d[u] + 1) {
                        d[v] = d[u] + 1;
                        pi[v] = u;
                        if (q.contains(v)) {
                            q.increaseKey(v, d[v]);
                        } else {
                            increasedExtracted = true;      // Increase-Key on v not in Q
                        }
                    }
                }
            }
            // extract 0 -> d1=1; extract 1 -> relaxes the extracted source:
            // d0=2, pi0=1; d2=2; extract 2 -> d1=3, pi1=2: cycle 1 <-> 2
            check(increasedExtracted, "Increase-Key on an extracted vertex");
            eq(1, pi[0], "the source got a predecessor");
            eq(2, pi[1], "pi1");
            eq(1, pi[2], "pi2: cycle 1 <-> 2");
            int v = 2, steps = 0;
            while (v != -1 && steps < 10) {
                v = pi[v];
                steps++;
            }
            eq(10, steps, "following pi never terminates");
            // the corrected version keeps a tree
            Heuristics.DijkstraMax dm = new Heuristics.DijkstraMax(adj);
            dm.run(0, new boolean[] {true, true, true});
            eq(-1, dm.pi[0], "source has no predecessor");
            eq(2, dm.d[2], "d2");
        });
        test("custom heuristic is deterministic for a fixed seed", () -> {
            Graph g = randomGraph(60, 0.06, new Random(8));
            eq(str(Heuristics.customCover(g, 5)), str(Heuristics.customCover(g, 5)), "same seed");
        });
        test("lower bounds: star, tree, friendship graph", () -> {
            eq(4, Verify.leafLowerBound(starGraph(5)), "star K1,5");
            eq(2, Verify.leafLowerBound(make(TREE)), "tree");
            // friendship graph F4: 4 triangles sharing vertex 0. No leaves, so
            // the leaf bound is 1; deleting 0 leaves 4 edges: 4 - 1 = 3 = opt
            List<int[]> e = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                e.add(new int[] {0, 2 * i + 1});
                e.add(new int[] {0, 2 * i + 2});
                e.add(new int[] {2 * i + 1, 2 * i + 2});
            }
            Graph f4 = make(e.toArray(new int[0][]));
            eq(3, Verify.exactMinPathCover(f4), "F4 optimum");
            eq(1, Verify.leafLowerBound(f4), "F4 leaf bound");
            eq(3, Verify.separatorLowerBound(f4), "F4 separator bound");
            eq(3, Heuristics.customCover(f4).size(), "F4 custom");
        });
        test("verifier rejects invalid covers", () -> {
            Graph g = pathGraph(4);
            throwsEx(AssertionError.class, () -> Verify.verifyPathCover(g,
                    Arrays.asList(new int[] {1, 2}, new int[] {3})), "vertex 4 missing");
            throwsEx(AssertionError.class, () -> Verify.verifyPathCover(g,
                    Arrays.asList(new int[] {1, 3}, new int[] {2, 4})), "non-edge 1-3");
            throwsEx(AssertionError.class, () -> Verify.verifyPathCover(g,
                    Arrays.asList(new int[] {1, 2, 3, 4}, new int[] {4})), "repeated vertex");
            Verify.verifyPathCover(g, Arrays.asList(new int[] {4, 3, 2, 1}));
        });
    }

    static List<Integer> sorted(List<Integer> a) {
        List<Integer> b = new ArrayList<>(a);
        Collections.sort(b);
        return b;
    }

    static Path tmp(String text, String suffix) throws IOException {
        Path p = Files.createTempFile("pcp", suffix);
        Files.write(p, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        p.toFile().deleteOnExit();
        return p;
    }

    public static void main(String[] args) {
        int pass = 0, fail = 0;
        long t0 = System.nanoTime();
        for (Map.Entry<String, Test> e : TESTS.entrySet()) {
            try {
                e.getValue().run();
                pass++;
                System.out.println("PASS  " + e.getKey());
            } catch (Throwable ex) {
                fail++;
                System.out.println("FAIL  " + e.getKey() + "  ->  " + ex);
            }
        }
        System.out.printf("%nRan %d tests in %.2f s: %d passed, %d failed%n",
                pass + fail, (System.nanoTime() - t0) / 1e9, pass, fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
