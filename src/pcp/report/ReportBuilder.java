package pcp.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import pcp.Graph;
import pcp.Heuristics;

/**
 * Builds the project report as a Word document (report/rebuilt.docx) from the
 * files written by GenerateGraphs, RunExperiments and ValidateSmall.
 * Tables use the current CSV files. The discussion interprets the six supplied inputs.
 *
 * <pre>  java -cp out pcp.report.ReportBuilder</pre>
 */
public final class ReportBuilder {

    static final String[] H = Heuristics.NAMES;
    static final String[] HS = {"H1 DFS", "H2 Greedy", "H3 Dijkstra", "H4 Custom"};
    static final String[] GEO = {"geo600_A", "geo600_B", "geo600_C"};
    static final String DS = "DSJC500-5", EU = "Euroroad", PW = "inf-power";
    static final String KBAR = "k̄(LCC)";
    static final String VL = "|*V*_{LCC}|";
    static final String EL = "|*E*_{LCC}|";

    final Map<String, Map<String, String>> graphs = new LinkedHashMap<>();
    final Map<String, Map<String, String>> results = new HashMap<>();   // graph|alg
    final List<Map<String, String>> validation;
    ReportBuilder() throws IOException {
        for (Map<String, String> r : csv("results/graphs.csv")) {
            graphs.put(r.get("graph"), r);
        }
        for (Map<String, String> r : csv("results/results.csv")) {
            results.put(r.get("graph") + "|" + r.get("algorithm"), r);
        }
        validation = csv("results/validation.csv");
    }

    static List<Map<String, String>> csv(String path) throws IOException {
        List<String> lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
        String[] head = lines.get(0).split(",", -1);
        List<Map<String, String>> out = new ArrayList<>();
        for (String l : lines.subList(1, lines.size())) {
            if (l.isEmpty()) {
                continue;
            }
            String[] f = l.split(",", -1);
            Map<String, String> m = new LinkedHashMap<>();
            for (int i = 0; i < head.length; i++) {
                m.put(head[i], f[i]);
            }
            out.add(m);
        }
        return out;
    }

    // ----------------------------------------------------------- accessors
    String g(String graph, String key) {
        return graphs.get(graph).get(key);
    }

    double gd(String graph, String key) {
        return Double.parseDouble(g(graph, key));
    }

    Map<String, String> res(String graph, int h) {
        return results.get(graph + "|" + H[h]);
    }

    int P(String graph, int h) {
        return Integer.parseInt(res(graph, h).get("P"));
    }

    int bestBaseline(String graph) {
        return Math.min(P(graph, 0), Math.min(P(graph, 1), P(graph, 2)));
    }

    int bestOverall(String graph) {
        return Math.min(bestBaseline(graph), P(graph, 3));
    }

    static String f(String fmt, Object... a) {
        return String.format(Locale.ROOT, fmt, a);
    }

    void requiredTable(Docx d, int num, String gname) {
        boolean geo = g(gname, "kind").equals("generated");
        List<String> head = new ArrayList<>(Arrays.asList("Algorithm", "*n*"));
        if (geo) {
            head.add("*r*");
        }
        head.addAll(Arrays.asList(VL, "Δ(LCC)", KBAR, "|*P*|"));
        List<String[]> rows = new ArrayList<>();
        for (int h = 0; h < 4; h++) {
            List<String> c = new ArrayList<>(Arrays.asList(H[h], g(gname, "n")));
            if (geo) {
                c.add(f("%.6f", gd(gname, "r")));
            }
            c.add(g(gname, "V_LCC"));
            c.add(g(gname, "max_degree"));
            c.add(f("%.3f", gd(gname, "avg_degree")));
            String p = Integer.toString(P(gname, h));
            c.add(P(gname, h) == bestOverall(gname) ? "**" + p + "**" : p);
            rows.add(c.toArray(new String[0]));
        }
        int[] w = geo ? new int[] {2900, 750, 1150, 1050, 1050, 1100, 800}
                      : new int[] {2900, 850, 1150, 1150, 1200, 900};
        d.table(head.toArray(new String[0]), rows, w, geo ? "lrrrrrr" : "lrrrrr", false, null);
        d.caption(f("**Table %d:** Results for the %s **%s**%s. %s = %s. Best |*P*| in bold.", num,
                geo ? "random geometric graph" : "online graph", gname,
                geo ? f(" (*n* = 600, seed %s)", g(gname, "seed")) : "", EL, g(gname, "E_LCC")));
    }

    void validationTable(Docx d, int num) {
        String[] head = {"Method", "valid", "= optimum", "% optimal", "mean |difference|"};
        List<String[]> rows = new ArrayList<>();
        int graphsN = 0;
        for (Map<String, String> r : validation) {
            graphsN = Integer.parseInt(r.get("graphs"));
            String m = r.get("method");
            int idx = Arrays.asList(H).indexOf(m);
            rows.add(new String[] {idx >= 0 ? HS[idx] : "Lower bound (LB)", r.get("valid"),
                r.get("optimal"), f("%.1f%%", 100.0 * Integer.parseInt(r.get("optimal")) / graphsN),
                f("%.3f", Integer.parseInt(r.get("excess")) / (double) graphsN)});
        }
        d.table(head, rows, new int[] {2200, 1100, 1300, 1300, 2000}, "lrrrr", true, null);
        d.caption(f("**Table %d:** Exact comparison on the LCCs of %d random graphs "
                + "with up to 12 vertices (seed %s). For the lower "
                + "bound the difference is optimum − LB.", num, graphsN, validation.get(0).get("seed")));
    }

    static String pathsText(List<int[]> paths) {
        List<String> parts = new ArrayList<>();
        for (int[] p : paths) {
            StringBuilder sb = new StringBuilder("⟨");
            for (int i = 0; i < p.length; i++) {
                sb.append(i > 0 ? "–" : "").append(p[i]);
            }
            parts.add(sb.append("⟩").toString());
        }
        return String.join(", ", parts);
    }

    void build(String out) throws IOException {
        Docx d = new Docx("Path covers on six undirected graphs");
        d.titleBlock("Path covers on six undirected graphs");
        d.subtitle("COMP 6651 Algorithm Design Techniques");
        d.subtitle("Sunny Yadav  ·  40351075       |       Manan Behl  ·  40334649");
        d.h1("1   Problem and approach");
        d.para("On the power-grid graph, one search found a path through 892 vertices. It still needed 1,637 paths to cover the whole component. Our custom method’s longest path had only 51 vertices, yet it finished with 1,089 paths. That difference illustrates the question behind this project. How can we cover every vertex while leaving as few separate paths as possible?");
        d.para("Each path follows edges of an undirected graph, and every vertex must appear exactly once. A single vertex counts as a path. A cover with one path is a Hamilton path, so an exact solver for this problem would also decide Hamilton path, an NP-complete problem [1]. We compared four heuristics and used exact solutions only on small cases.");
        d.h2("Choosing the component");
        d.para("Each experiment uses the largest connected component (LCC). This choice matters on Euroroad. The input contains 1,174 vertices spread over 26 components. Only 1,039 belong to the largest. The tables keep the full graph size n alongside the LCC size to make that distinction visible.");
        d.code(String.join("\n", "best ← empty", "for s in vertices ordered by label:", "    if s is unseen: visit its component with an explicit DFS stack", "    else: continue", "    if this component is larger than best: save it as best", "return the subgraph induced by best"));
        d.para("The stack stores the current vertex and the next neighbour to visit. Marking a vertex when it enters the stack prevents duplicate visits. A strict size comparison keeps the first component on a tie.");
        d.h2("Generating the three geometric inputs");
        d.para("For each seed, draw 600 points uniformly in the unit square. Join two points when their squared distance is at most r². Keep the points fixed during the binary search on r. Increasing r can only add edges, so the LCC can grow or stay the same. If a jump skips the target range, try the next seed. Save the accepted graph and read it back for the experiment. Coordinate records for isolated vertices preserve the full count of 600.");

        d.pageBreak();
        d.h1("2   How the four covers are built");
        d.h2("DFS branches and greedy extension");
        d.para("H1 extends the current path when DFS discovers the first child of a vertex. A later child starts another path because its parent already belongs to the earlier branch. H2 grows one path at a time. It follows the first uncovered neighbour from the tail, then tries the head before starting again. Both use increasing vertex labels to resolve arbitrary choices.");
        d.h2("Modified Dijkstra search");
        d.para("H3 gives priority to the largest tentative distance in an indexed max-heap [3]. On a single undirected edge, relaxing back into the source would let the two endpoints become each other’s predecessor. The implementation freezes a vertex when it leaves the heap. Following predecessors then always moves to an earlier extraction, so the chain cannot cycle.");
        d.code(String.join("\n","while uncovered vertices remain:", "    sweep from an uncovered source using a max-heap", "    for each extracted u, relax only uncovered, unsettled neighbours", "    if d[u] + 1 improves d[v], update d[v], parent[v] and its heap key", "    reconstruct the path to the largest-distance endpoint t", "    sweep again from t and keep the longer of the two paths", "    mark every vertex of the retained path covered"));
        d.h2("Custom heuristic: degree-guided construction and repair");
        d.para("A leaf has only one chance to join a longer path. H4 starts with the uncovered vertex that has the fewest uncovered neighbours and applies the same rule when extending either end [4]. It then looks for edges joining endpoints of different paths. Each such merge reduces the path count by one.");
        d.code(String.join("\n","build disjoint paths, choosing minimum residual degree first", "while above the leaf bound and below the failure limit:", "    choose a path endpoint e and start a bounded walk", "    if e touches another path’s endpoint: merge and end the walk", "    otherwise rotate within its path or exchange a segment with another", "    continue from the new endpoint until the walk stops", "    reset the failure counter on a merge; otherwise increment it"));
        d.para("A rotation reverses a suffix to expose a different end [5]. An exchange joins an endpoint to the interior of another path and cuts that second path at the join. Both moves preserve the partition. H4 uses adjacency alone. Coordinates serve only to generate and draw the geometric graphs.");

        d.pageBreak();
        d.h1("3   Checking correctness");
        d.h2("A six-vertex example");
        d.para("Take the tree with edges 1–2, 1–3, 2–4, 2–5 and 3–6. Its three leaves are 4, 5 and 6. A single path can accommodate at most two leaves, so any cover needs at least two paths. The table shows the actual paths returned on this tree.");
        Graph tree = new Graph("example");
        for (int[] edge : new int[][] {{1,2},{1,3},{2,4},{2,5},{3,6}}) tree.addEdge(edge[0], edge[1]);
        List<String[]> trace = new ArrayList<>();
        for (int h = 0; h < H.length; h++) {
            List<int[]> paths = Heuristics.run(h, tree, null, 2026);
            trace.add(new String[] {HS[h], pathsText(paths), Integer.toString(paths.size())});
        }
        d.table(new String[]{"Method","Paths","Count"}, trace, new int[]{2100,5400,900},"llr",false,null);
        d.para("DFS follows 1–2–4 first. After backtracking, it has already used vertex 2, leaving 5 on its own. Greedy can still extend the head at 1 through 3 to 6. H4 reaches the same optimum of two with a different partition.");
        d.h2("Boundary tests and an exact comparison");
        d.para("The 27 unit tests include an empty graph, a single vertex, tied components, a 100,000-vertex path, and a file round trip with isolated vertices. A separate verifier checks that consecutive vertices are adjacent and that every vertex appears exactly once. A cover can pass that test and still use too many paths.");
        d.para("For an independent quality check, the exact solver records which vertex subsets form one path, then finds the smallest partition into those subsets [6]. Each of 500 trials chooses either an independent-edge graph or a geometric graph and evaluates its LCC. The original graph has at most 12 vertices.");
        validationTable(d, 1);
        d.para("The custom method reached the exact optimum in all 500 trials. On the large inputs, matching a valid lower bound certifies optimality. A gap above the bound leaves the optimum open.");

        d.pageBreak();
        d.h1("4   Results on repository graphs");
        d.para("All six simulations read stored EDGES files. The two original Matrix Market downloads are included alongside the converted edge lists [2]. Each table gives the full vertex count, LCC size, maximum degree, mean degree and number of paths. Mean degree equals twice the LCC edge count divided by its vertex count. Smaller path counts are better.");
        requiredTable(d,2,DS);
        requiredTable(d,3,EU);
        requiredTable(d,4,PW);
        d.para("On DSJC500-5, H3 and H4 both found a Hamilton path. On Euroroad, H4 used 133 paths against 214 for greedy, the best baseline. On inf-power the corresponding counts were 1,089 and 1,497. Its 1,226 leaves constrain the available endpoints and help explain why even a good cover needs many paths.");

        d.pageBreak();
        d.h1("5   Results on geometric graphs");
        d.para("The accepted LCCs contain 546, 524 and 430 of the 600 vertices. Their shares of 91.0%, 87.3% and 71.7% lie in the requested bands of 90–95%, 80–89% and 70–79%. A and B to accept the same radius on different point sets.");
        for (int i = 0; i < GEO.length; i++) requiredTable(d,5+i,GEO[i]);
        d.para("Among the geometric graphs, the repair step removed the most paths on A. Degree-guided construction left 31 paths, and endpoint moves brought that down to 16. The same step took B from 26 to 14 and C from 24 to 15. All three final covers have zero singleton paths. With one graph per band, these runs cannot isolate the effect of LCC size from the effect of the particular point set.");

        d.pageBreak();
        d.h1("6   Interpretation and limits");
        d.para("H4 won outright on five inputs and tied H3 on the dense graph. The strongest counterexample to choosing the longest path first was inf-power. After H3 chose its long paths, it left 1,029 singletons. H4 left 265. A path that consumes a useful junction early can leave several neighbours with no way to extend.");
        d.para("The default H4 walk uses seed 2026 and at most 100 moves per attempt. Over 20 seeds, B sometimes needed 13 paths instead of the default 14. A and C stayed at 16 and 15. The default run is the value in each main table. The seed-by-seed variation is summarized in results/sensitivity.csv.");
        d.h2("Cost of the search");
        d.para("DFS and greedy scan the prepared adjacency arrays in O(n + m) time for n vertices and m edges. Preparing those arrays also sorts the labels and neighbour lists. One max-heap sweep takes O((n + m) log n) in the worst case, with at most two sweeps per path removed. Elapsed times in results/results.csv include preparation and depend on the machine.");
        d.para("For H4, let k be the number of paths before repair. At most k − 1 merges can succeed. Each success resets the failure counter. With patience b and walk length w, the search therefore takes at most k × b attempts of at most w moves each. A move may scan the endpoint’s neighbours and copy or reindex a path segment.");
        d.imageRow(Arrays.asList(
                Files.readAllBytes(Paths.get("results/figures/geo600_A_dfs.png")),
                Files.readAllBytes(Paths.get("results/figures/geo600_A_custom.png"))),
                new int[] {1000, 1000}, new int[] {1044, 1044}, 5.8);
        d.caption("Geometric A. DFS leaves 25 singleton paths (red points, left). H4 covers the same component with 16 paths and no singletons (right).");
        d.h2("Reproducing the tables");
        d.para("Run the launcher from the README with JDK 11 or newer. It compiles the source, runs the tests, regenerates the graphs, evaluates the covers and rebuilds a separate Word copy. To check one result directly, open results/covers/geo600_A__H4_Custom.txt. Skip the comment header and count the 16 path lines. The 546 vertex labels on those lines cover the LCC once.");

        d.pageBreak();
        d.h1("7   Team contributions");
        d.table(new String[] {"Team member","Assigned responsibilities"}, Arrays.asList(
                new String[] {"Sunny Yadav","Graph inputs and baseline implementation. Check the EDGES conversion, radius search and LCC metrics, then trace the DFS, greedy and modified Dijkstra covers on the six-vertex tree."},
                new String[] {"Manan Behl","Custom heuristic and experimental validation. Check the degree rule and endpoint moves, compare covers with the exact small-graph solver, and verify the six results tables against the saved paths."}),
                new int[] {2500,6200},"ll",false,null);
        d.h1("References");
        d.numbered(Arrays.asList("M. R. Garey and D. S. Johnson. Computers and Intractability. W. H. Freeman, 1979.",
                "R. A. Rossi and N. K. Ahmed. The Network Data Repository with Interactive Graph Analytics and Visualization. AAAI, 2015. Dataset pages at networkrepository.com: DSJC500-5, inf-euroroad and inf-power.",
                "T. H. Cormen, C. E. Leiserson, R. L. Rivest and C. Stein. Introduction to Algorithms, 4th ed. MIT Press, 2022. Sections 6.5, 20.3 and 22.3.",
                "H. C. von Warnsdorff. Des Rösselsprunges einfachste und allgemeinste Lösung. 1823.",
                "L. Pósa. Hamiltonian circuits in random graphs. Discrete Mathematics 14, 359–364, 1976.",
                "M. Held and R. M. Karp. A dynamic programming approach to sequencing problems. Journal of SIAM 10, 196–210, 1962."));
        d.h1("8   AI use statement");
        d.para("[Team to complete before submission.]");
        d.save(out);
        System.out.println("Wrote " + out);
    }

    public static void main(String[] args) throws IOException {
        new ReportBuilder().build(args.length == 0 ? "report/rebuilt.docx" : args[0]);
    }
}
