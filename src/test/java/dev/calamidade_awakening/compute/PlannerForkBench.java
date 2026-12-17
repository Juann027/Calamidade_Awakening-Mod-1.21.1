package dev.calamidade_awakening.compute;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import dev.calamidade_awakening.api.v1.TerrainShape;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fast planner against the dense reference, one JVM per path and case (0.21.x, {@code ./gradlew computePlannerForks}).
 * <p>
 * Phase A measured both paths in one JVM and found the fast path 7 % slower on a rough r16 sphere. Run that way, the
 * second path inherits the JIT state the first one left (shared callees such as the noise and the palette are compiled
 * for the first caller), so the comparison depends on the order. Here every (case, path) pair gets a fresh JVM, warms
 * up for {@code compute.warm} seconds, measures for {@code compute.measure} seconds and prints its median; each pair is
 * repeated {@code compute.forks} times so the run-to-run spread stays visible. Output: stdout and
 * {@code build/compute-planner-forks/planner-forks.txt}. A measurement, never a gate: it fails on nothing but an error.
 */
public final class PlannerForkBench {
    private PlannerForkBench() {}

    private record Case(String name, String spec) {}

    private static final List<Case> CASES = List.of(
        new Case("sphere r8", "sphere 8 0 3"),
        new Case("sphere r8 rough 2/3", "sphere 8 2 3"),
        new Case("sphere r12", "sphere 12 0 3"),
        new Case("sphere r12 rough 2/3", "sphere 12 2 3"),
        new Case("sphere r12 rough 4/5", "sphere 12 4 5"),
        new Case("sphere r16 rough 2/3", "sphere 16 2 3"),
        new Case("sphere r16 rough 4/5", "sphere 16 4 5"),
        new Case("crater r12 rough 2/5", "crater 12 2 5"),
        new Case("crater r24 rough 2/5", "crater 24 2 5"));

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("child")) {
            child(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        int forks = Integer.getInteger("compute.forks", 3);
        String warm = System.getProperty("compute.warm", "3"), measure = System.getProperty("compute.measure", "3");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String cp = System.getProperty("java.class.path");
        List<String> lines = new ArrayList<>();
        lines.add("Planner forks: fast (TerrainPlanner.plan) against reference (planReference), one fresh JVM per path and case,"
            + " p50 ms per plan, " + forks + " forks each, warm " + warm + " s, measure " + measure + " s, shell 2, seed 42");
        lines.add("java " + System.getProperty("java.version") + ", " + Runtime.getRuntime().availableProcessors() + " cpus");
        lines.add(String.format(Locale.ROOT, "%-22s %-26s %-26s %8s", "case", "fast p50 per fork", "reference p50 per fork", "fast/ref"));
        System.out.println(String.join("\n", lines));
        for (Case c : CASES) {
            double[][] ms = new double[2][forks];
            for (int path = 0; path < 2; path++)
                for (int f = 0; f < forks; f++) {
                    List<String> cmd = new ArrayList<>(List.of(java, "-cp", cp, PlannerForkBench.class.getName(), "child",
                        path == 0 ? "fast" : "reference", warm, measure));
                    cmd.addAll(Arrays.asList(c.spec.split(" ")));
                    ms[path][f] = run(cmd);
                }
            String line = String.format(Locale.ROOT, "%-22s %-26s %-26s %8.2f", c.name, join(ms[0]), join(ms[1]),
                median(ms[0]) / median(ms[1]));
            System.out.println(line);
            lines.add(line);
        }
        Path out = Path.of(System.getProperty("compute.out", "build/compute-planner-forks"), "planner-forks.txt");
        Files.createDirectories(out.getParent());
        Files.write(out, lines, StandardCharsets.UTF_8);
        System.out.println("Wrote " + out.toAbsolutePath());
    }

    private static double run(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String result = null;
        StringBuilder all = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = in.readLine()) != null; ) {
                all.append(l).append('\n');
                if (l.startsWith("p50 ")) result = l.substring(4);
            }
        }
        if (p.waitFor() != 0 || result == null) throw new IllegalStateException("child failed: " + cmd + "\n" + all);
        return Double.parseDouble(result);
    }

    /** One path, one case: warm up, then the median of single plans. Args: path warm measure kind radius amp scale. */
    private static void child(String[] a) {
        boolean fast = a[0].equals("fast");
        long warm = (long) (Double.parseDouble(a[1]) * 1e9), measure = (long) (Double.parseDouble(a[2]) * 1e9);
        int r = Integer.parseInt(a[4]);
        float amp = Float.parseFloat(a[5]), scale = Float.parseFloat(a[6]);
        TerrainShape shape = a[3].equals("crater") ? TerrainShape.crater(r, r * 0.4f) : TerrainShape.sphere(r);
        if (amp > 0) shape = shape.rough(amp, scale);
        TerrainEdit edit = TerrainEdit.carve(shape).commitAt("impact").burn(TerrainPalette.burnt(), 2).build();
        TerrainPlanner.Request request = new TerrainPlanner.Request(edit, 0.5, 64, 0.5, 30f, 0f, 42, -64, 320, null);
        long sink = 0, end = System.nanoTime() + warm;
        while (System.nanoTime() < end) sink += plan(fast, request).total();
        long[] ns = new long[200_000];
        int n = 0;
        end = System.nanoTime() + measure;
        while (System.nanoTime() < end && n < ns.length) {
            long t0 = System.nanoTime();
            sink += plan(fast, request).total();
            ns[n++] = System.nanoTime() - t0;
        }
        Arrays.sort(ns, 0, n);
        System.out.println("p50 " + String.format(Locale.ROOT, "%.4f", ns[n / 2] / 1e6));
        if (sink == Long.MIN_VALUE) System.out.println();
    }

    private static TerrainPlan plan(boolean fast, TerrainPlanner.Request request) {
        return fast ? TerrainPlanner.plan(request) : TerrainPlanner.planReference(request);
    }

    private static double median(double[] v) {
        double[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    private static String join(double[] v) {
        StringBuilder b = new StringBuilder();
        for (double d : v) b.append(String.format(Locale.ROOT, "%.3f ", d));
        return b.toString().trim();
    }
}
