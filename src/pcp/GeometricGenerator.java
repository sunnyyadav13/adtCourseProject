package pcp;

import java.util.Random;
import java.util.function.Consumer;

/**
 * Random Euclidean (geometric) neighbour graphs, and the binary search on the
 * radius r used to obtain a prescribed LCC size.
 */
public final class GeometricGenerator {
    private GeometricGenerator() {
    }

    /** n points with coordinates uniform in [0, 1]. */
    public static double[][] randomPoints(int n, Random rng) {
        double[][] pts = new double[n][2];
        for (int i = 0; i < n; i++) {
            pts[i][0] = rng.nextDouble();
            pts[i][1] = rng.nextDouble();
        }
        return pts;
    }

    /**
     * Body of GENERATE_GEOMETRIC_GRAPH once the coordinates are fixed.
     * Vertices are labelled 1..n. For every pair u != v at squared distance
     * &lt;= r^2 the undirected edge {u, v} (i.e. (u, v) and (v, u)) is added.
     * Looping over u &lt; v examines every unordered pair once: the same edge
     * set as the specified loop over ordered pairs, at half the cost. O(n^2).
     */
    public static Graph fromPoints(double[][] pts, double r, String name) {
        Graph g = new Graph(name);
        int n = pts.length;
        double r2 = r * r;
        for (int i = 0; i < n; i++) {
            g.addVertex(i + 1);
            g.pos.put(i + 1, pts[i]);
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                double dx = pts[i][0] - pts[j][0];
                double dy = pts[i][1] - pts[j][1];
                if (dx * dx + dy * dy <= r2) {
                    g.addEdge(i + 1, j + 1);
                }
            }
        }
        return g;
    }

    /** GENERATE_GEOMETRIC_GRAPH(n, r) from the project specification. */
    public static Graph generateGeometricGraph(int n, double r, Random rng, String name) {
        return fromPoints(randomPoints(n, rng), r, name);
    }

    /** Result of the search for r. */
    public static final class SearchResult {
        public final Graph graph;
        public final double r;
        public final int lccSize;
        public final int iterations;
        public final long seed;

        SearchResult(Graph graph, double r, int lccSize, int iterations, long seed) {
            this.graph = graph;
            this.r = r;
            this.lccSize = lccSize;
            this.iterations = iterations;
            this.seed = seed;
        }
    }

    /**
     * Binary search on r for a graph whose LCC has between ceil(lo*n) and
     * floor(hi*n) vertices. The point set is drawn once from the seed and kept
     * fixed while r varies: then the edge set only grows with r, so |V_LCC| is
     * a non-decreasing function of r and binary search is valid. The search
     * stops at the first r whose LCC size is inside the window. Returns null
     * if the window is stepped over (the caller then tries another seed).
     */
    public static SearchResult findRadius(int n, double lo, double hi, long seed, int maxIter,
                                          Consumer<String> log) {
        int loT = (int) Math.ceil(lo * n - 1e-9);
        int hiT = (int) Math.floor(hi * n + 1e-9);
        double[][] pts = randomPoints(n, new Random(seed));
        double a = 0.0, b = Math.sqrt(2.0);        // r = sqrt(2): complete graph
        for (int it = 1; it <= maxIter; it++) {
            double r = (a + b) / 2.0;
            Graph g = fromPoints(pts, r, "geo");
            int size = Components.largestConnectedComponent(g).numVertices();
            if (log != null) {
                log.accept(String.format(java.util.Locale.ROOT,
                        "    seed=%d iter=%2d r=%.6f |V_LCC|=%d", seed, it, r, size));
            }
            if (loT <= size && size <= hiT) {
                return new SearchResult(g, r, size, it, seed);
            }
            if (size < loT) {
                a = r;
            } else {
                b = r;
            }
        }
        return null;
    }

    /**
     * Try seeds firstSeed, firstSeed+1, ... until the binary search succeeds.
     * Near the percolation threshold the LCC can jump by many vertices when a
     * single edge is added, so a narrow window may be stepped over.
     */
    public static SearchResult generateWithLccTarget(int n, double lo, double hi, long firstSeed,
                                                     Consumer<String> log) {
        for (long seed = firstSeed; seed < firstSeed + 1000; seed++) {
            SearchResult res = findRadius(n, lo, hi, seed, 60, log);
            if (res != null) {
                return res;
            }
            if (log != null) {
                log.accept("  seed " + seed + ": window stepped over, trying next seed");
            }
        }
        throw new IllegalStateException("no seed produced a graph in the target window");
    }
}
