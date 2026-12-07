package pcp;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;

/**
 * Reading and writing graph files.
 *
 * <ul>
 * <li><b>EDGES</b> ({@code .edges}): one undirected edge {@code u v} per line;
 * lines starting with {@code %} or {@code #} are comments; extra columns
 * (weights) are ignored. Our generated graphs use the <i>augmented</i> format
 * {@code u x_u y_u v x_v y_v} (6 columns), which also stores positions.</li>
 * <li><b>Matrix Market</b> ({@code .mtx}): {@code %} comments, then a size line
 * {@code rows cols nnz} (gives n, it is not an edge), then one entry
 * {@code i j [value]} per line. The files are symmetric, so each entry is added
 * as the undirected edge {i, j}, i.e. both (i, j) and (j, i).</li>
 * </ul>
 */
public final class GraphIO {
    private GraphIO() {
    }

    /** A graph together with its declared number of vertices n. */
    public static final class Loaded {
        public final Graph graph;
        public final int n;

        Loaded(Graph graph, int n) {
            this.graph = graph;
            this.n = n;
        }
    }

    private static boolean isComment(String s) {
        return s.isEmpty() || s.charAt(0) == '%' || s.charAt(0) == '#';
    }

    /**
     * Read an EDGES or MTX file. n is the number of vertices declared by the
     * file (MTX size line or our {@code % n=...} header), otherwise the number
     * of distinct vertices. When n is declared, vertices 1..n are created even
     * if isolated, because the EDGES format cannot list isolated vertices.
     */
    public static Loaded read(String path, String name) throws IOException {
        Graph g = new Graph(name);
        Integer declared = null;
        boolean mtx = path.toLowerCase(Locale.ROOT).endsWith(".mtx");
        boolean sizeSeen = false;
        try (BufferedReader in = Files.newBufferedReader(Paths.get(path), StandardCharsets.UTF_8)) {
            String raw;
            while ((raw = in.readLine()) != null) {
                String line = raw.trim();
                if (isComment(line)) {
                    String body = line.replaceFirst("^[%#]+", "").trim();
                    String[] parts = body.isEmpty() ? new String[0] : body.split("\\s+");
                    for (String tok : parts) {              // "% n=600 r=0.05 ..."
                        int eq = tok.indexOf('=');
                        if (eq > 0) {
                            String k = tok.substring(0, eq);
                            String v = tok.substring(eq + 1);
                            g.meta.put(k, v);
                            if (k.equals("n")) {
                                declared = Integer.parseInt(v);
                            }
                        }
                    }
                    if (parts.length == 4 && parts[0].equals("isolated")) {
                        int v = Integer.parseInt(parts[1]);
                        g.addVertex(v);
                        g.pos.put(v, new double[] {Double.parseDouble(parts[2]),
                                                   Double.parseDouble(parts[3])});
                    }
                    continue;
                }
                String[] p = line.split("\\s+");
                if (mtx && !sizeSeen) {
                    sizeSeen = true;
                    declared = Integer.parseInt(p[0]);
                    continue;
                }
                int u, v;
                if (!mtx && p.length >= 6) {                // augmented EDGES
                    u = Integer.parseInt(p[0]);
                    v = Integer.parseInt(p[3]);
                    g.pos.put(u, new double[] {Double.parseDouble(p[1]), Double.parseDouble(p[2])});
                    g.pos.put(v, new double[] {Double.parseDouble(p[4]), Double.parseDouble(p[5])});
                } else {
                    u = Integer.parseInt(p[0]);
                    v = Integer.parseInt(p[1]);
                }
                g.addEdge(u, v);
            }
        }
        if (declared != null) {
            boolean inRange = true;
            for (int v : g.vertices()) {
                if (v < 1 || v > declared) {
                    inRange = false;
                    break;
                }
            }
            if (inRange) {
                for (int v = 1; v <= declared; v++) {
                    g.addVertex(v);
                }
            }
        }
        int n = declared != null ? declared : g.numVertices();
        return new Loaded(g, n);
    }

    public static Loaded read(String path) throws IOException {
        String base = Paths.get(path).getFileName().toString();
        int dot = base.lastIndexOf('.');
        return read(path, dot > 0 ? base.substring(0, dot) : base);
    }

    /**
     * Write the graph in EDGES format, one line per undirected edge. With
     * positions the augmented format {@code u x_u y_u v x_v y_v} is used and
     * isolated vertices are recorded as {@code % isolated v x y} comments, so
     * the whole graph (including isolated vertices) can be read back.
     */
    public static void writeEdges(Graph g, String path, Map<String, String> header,
                                  boolean withPositions) throws IOException {
        Path p = Paths.get(path);
        if (p.getParent() != null) {
            Files.createDirectories(p.getParent());
        }
        try (BufferedWriter out = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
            if (header != null && !header.isEmpty()) {
                StringBuilder sb = new StringBuilder("%");
                for (Map.Entry<String, String> e : header.entrySet()) {
                    sb.append(' ').append(e.getKey()).append('=').append(e.getValue());
                }
                out.write(sb.append('\n').toString());
            }
            if (withPositions) {
                out.write("% format: u x_u y_u v x_v y_v  (undirected edge {u,v})\n");
                for (int v : g.vertices()) {
                    if (g.degree(v) == 0) {
                        double[] xy = g.pos.get(v);
                        out.write(String.format(Locale.ROOT, "%% isolated %d %.6f %.6f%n", v, xy[0], xy[1]));
                    }
                }
            }
            for (int[] e : g.edges()) {
                if (withPositions) {
                    double[] a = g.pos.get(e[0]);
                    double[] b = g.pos.get(e[1]);
                    out.write(String.format(Locale.ROOT, "%d %.6f %.6f %d %.6f %.6f%n",
                            e[0], a[0], a[1], e[1], b[0], b[1]));
                } else {
                    out.write(e[0] + " " + e[1] + "\n");
                }
            }
        }
    }
}
