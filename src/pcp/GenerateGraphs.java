package pcp;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Generates the three random geometric graphs (n = 600) of the project by
 * binary search on r, and stores them in augmented EDGES format
 * (u x_u y_u v x_v y_v) in data/generated/.
 *
 * <pre>  java -cp out pcp.GenerateGraphs [firstSeed]</pre>
 *
 * The seed and number of binary-search iterations are written to the file
 * header, to generation_log.txt and to generation.csv, so every graph can be
 * regenerated exactly.
 */
public final class GenerateGraphs {
    static final int N = 600;
    static final Object[][] TARGETS = {
        {"geo600_A", 0.90, 0.95},
        {"geo600_B", 0.80, 0.89},
        {"geo600_C", 0.70, 0.79},
    };

    public static void main(String[] args) throws IOException {
        long firstSeed = args.length > 0 ? Long.parseLong(args[0]) : 1;
        String outDir = "data/generated";
        Files.createDirectories(Paths.get(outDir));
        List<String> log = new ArrayList<>();
        List<String> csv = new ArrayList<>();
        csv.add("name,lo,hi,seed,r,iterations,n,E,V_LCC");
        for (int idx = 0; idx < TARGETS.length; idx++) {
            String name = (String) TARGETS[idx][0];
            double lo = (Double) TARGETS[idx][1];
            double hi = (Double) TARGETS[idx][2];
            say(log, String.format(Locale.ROOT, "%s: target %.2f*n <= |V_LCC| <= %.2f*n  (n=%d)",
                    name, lo, hi, N));
            GeometricGenerator.SearchResult res = GeometricGenerator.generateWithLccTarget(
                    N, lo, hi, firstSeed + 100L * idx, s -> say(log, s));
            Graph g = res.graph;
            say(log, String.format(Locale.ROOT,
                    "  -> FOUND seed=%d r=%.6f |V|=%d |E|=%d |V_LCC|=%d (%.3f n) after %d iterations",
                    res.seed, res.r, g.numVertices(), g.numEdges(), res.lccSize,
                    res.lccSize / (double) N, res.iterations));
            Map<String, String> header = new LinkedHashMap<>();
            header.put("name", name);
            header.put("n", Integer.toString(N));
            header.put("r", String.format(Locale.ROOT, "%.10f", res.r));
            header.put("seed", Long.toString(res.seed));
            header.put("lcc", Integer.toString(res.lccSize));
            header.put("iterations", Integer.toString(res.iterations));
            String path = outDir + "/" + name + ".edges";
            GraphIO.writeEdges(g, path, header, true);
            say(log, "  written " + path);
            csv.add(String.format(Locale.ROOT, "%s,%.2f,%.2f,%d,%.10f,%d,%d,%d,%d", name, lo, hi,
                    res.seed, res.r, res.iterations, N, g.numEdges(), res.lccSize));
        }
        write(outDir + "/generation_log.txt", log);
        write(outDir + "/generation.csv", csv);
    }

    static void say(List<String> log, String s) {
        System.out.println(s);
        log.add(s);
    }

    static void write(String path, List<String> lines) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Paths.get(path),
                StandardCharsets.UTF_8))) {
            for (String l : lines) {
                w.println(l);
            }
        }
    }
}
