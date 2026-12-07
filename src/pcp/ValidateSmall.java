package pcp;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Validates the heuristics against the exact optimum on many small random
 * graphs (exact optimum from the exponential DP in {@link Verify}).
 *
 * <pre>  java -cp out pcp.ValidateSmall [graphs] [seed]</pre>
 * Writes results/validation.csv and prints a summary table.
 */
public final class ValidateSmall {
    public static void main(String[] args) throws IOException {
        int graphs = args.length > 0 ? Integer.parseInt(args[0]) : 500;
        long seed = args.length > 1 ? Long.parseLong(args[1]) : 7;
        Random rng = new Random(seed);
        String[] methods = {Heuristics.NAMES[0], Heuristics.NAMES[1], Heuristics.NAMES[2],
                            Heuristics.NAMES[3], "lower bound"};
        int[] valid = new int[5], optimal = new int[5];
        long[] excess = new long[5];
        double[] ps = {0.15, 0.25, 0.4, 0.6};
        double[] rs = {0.3, 0.45, 0.6};
        for (int t = 0; t < graphs; t++) {
            int n = 2 + rng.nextInt(11);                       // 2..12 vertices
            Graph g;
            if (rng.nextDouble() < 0.5) {
                g = new Graph("gnp");
                double p = ps[rng.nextInt(ps.length)];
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
            } else {
                g = GeometricGenerator.generateGeometricGraph(n, rs[rng.nextInt(rs.length)], rng, "geo");
            }
            g = Components.largestConnectedComponent(g);
            int opt = Verify.exactMinPathCover(g);
            for (int h = 0; h < 4; h++) {
                List<int[]> paths = Heuristics.run(h, g, null, 2026);
                Verify.verifyPathCover(g, paths);
                if (paths.size() < opt) {
                    throw new AssertionError("heuristic below the optimum?!");
                }
                valid[h]++;
                if (paths.size() == opt) {
                    optimal[h]++;
                }
                excess[h] += paths.size() - opt;
            }
            int lb = Verify.lowerBound(g);
            if (lb > opt) {
                throw new AssertionError("lower bound above the optimum?!");
            }
            valid[4]++;
            if (lb == opt) {
                optimal[4]++;
            }
            excess[4] += opt - lb;
        }
        System.out.println(graphs + " largest components of random graphs with up to 12 vertices (seed " + seed + ")");
        System.out.printf("%-30s %6s %7s %7s %12s%n", "method", "valid", "= opt", "% opt", "mean |diff|");
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Paths.get("results/validation.csv"),
                StandardCharsets.UTF_8))) {
            w.println("method,graphs,seed,valid,optimal,excess");
            for (int i = 0; i < 5; i++) {
                System.out.printf(Locale.ROOT, "%-30s %6d %7d %6.1f%% %12.3f%n", methods[i], valid[i],
                        optimal[i], 100.0 * optimal[i] / graphs, excess[i] / (double) graphs);
                w.printf(Locale.ROOT, "%s,%d,%d,%d,%d,%d%n", methods[i], graphs, seed, valid[i],
                        optimal[i], excess[i]);
            }
        }
    }
}
