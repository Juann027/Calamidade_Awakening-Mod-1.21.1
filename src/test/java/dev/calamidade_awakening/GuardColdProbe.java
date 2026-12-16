package dev.calamidade_awakening;

import dev.calamidade_awakening.api.TerrainPlan;
import dev.calamidade_awakening.api.TerrainPlanner;
import dev.calamidade_awakening.api.v1.TerrainEdit;
import dev.calamidade_awakening.api.v1.TerrainPalette;
import dev.calamidade_awakening.api.v1.TerrainShape;
import dev.calamidade_awakening.terrain.GuardRules;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Calamidade Compute Engine, phase B (0.21.x experiment): the terrain protection check runs once per edit, so in the
 * game its loops seldom reach the optimizing compiler. This probe times the first call of the per-position work (spawn
 * rule and kept-position matching, same stand-ins as section 5 of {@link ComputeBaselineCheck}) in fresh JVMs, before
 * and after phase B, after loading and linking the classes involved on tiny inputs, as the game would have done long
 * before. It is a measurement, not a test. Run with {@code ./gradlew computeGuardCold}; results go to
 * {@code build/compute-guard-cold/<date>/summary.txt}. System property {@code compute.runs} (fresh JVMs per variant,
 * default 9).
 */
public final class GuardColdProbe {
    private static final int RUNS = Integer.getInteger("compute.runs", 9);
    private static volatile double sink;

    private record Pos(int x, int y, int z) {
        long asLong() { return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (y & 0xFFFL); }
    }

    private GuardColdProbe() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("child")) {
            child(args[1].equals("after"));
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("Terrain protection check, first call per fresh JVM (r24 sphere, shell 2), stand-ins for vanilla calls");
        lines.add("JVM " + Runtime.version() + " | logical CPUs " + Runtime.getRuntime().availableProcessors() + " | runs " + RUNS);
        lines.add(String.format(Locale.ROOT, "%-8s %12s %12s %12s %12s", "variant", "rules p50", "rules max", "match p50", "match max"));
        for (String variant : new String[] {"before", "after"}) {
            double[] rules = new double[RUNS], match = new double[RUNS];
            for (int r = 0; r < RUNS; r++) {
                String[] out = runChild(variant).split(" ");
                rules[r] = Double.parseDouble(out[0]);
                match[r] = Double.parseDouble(out[1]);
            }
            Arrays.sort(rules);
            Arrays.sort(match);
            lines.add(String.format(Locale.ROOT, "%-8s %12.3f %12.3f %12.3f %12.3f", variant, rules[RUNS / 2], rules[RUNS - 1],
                match[RUNS / 2], match[RUNS - 1]));
        }
        lines.add("ms. Not included: block reads, the offered list, the explosion events and their listeners (game only).");
        lines.forEach(System.out::println);
        Path dir = Path.of(System.getProperty("compute.out", "build/compute-guard-cold"))
            .resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        Files.createDirectories(dir);
        Files.write(dir.resolve("summary.txt"), lines);
        System.out.println("Wrote " + dir.toAbsolutePath());
    }

    private static String runChild(String variant) throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        // The game's class path is too long for a Windows command line: pass it in a java argument file.
        Path args = Files.createTempFile("guard-cold", ".args");
        String cp = System.getProperty("java.class.path").replace("\\", "\\\\").replace("\"", "\\\"");
        Files.writeString(args, "-cp \"" + cp + "\"\n");
        Process p = new ProcessBuilder(java.toString(), "@" + args, GuardColdProbe.class.getName(), "child", variant)
            .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes()).trim();
        int exit = p.waitFor();
        Files.deleteIfExists(args);
        if (exit != 0) throw new IllegalStateException("child failed: " + out);
        String[] all = out.split("\\R");
        return all[all.length - 1];   // the JVM may print notices first; the result is the last line
    }

    private static void child(boolean after) {
        var edit = TerrainEdit.carve(TerrainShape.sphere(24)).commitAt("impact");
        edit.burn(TerrainPalette.burnt(), 2);
        TerrainPlan plan = TerrainPlanner.plan(new TerrainPlanner.Request(edit.build(), 0.5, 64, 0.5, 30f, 0f, 42, -64, 320, null));
        List<Pos> positions = new ArrayList<>(plan.total());
        for (TerrainPlan.Section s : plan.sections())
            for (int i = 0; i < s.size(); i++) positions.add(new Pos(s.blockX(i), s.blockY(i), s.blockZ(i)));
        Map<String, Object> ops = new HashMap<>();
        ops.put(UUID.randomUUID().toString(), Boolean.TRUE);
        UUID player = UUID.randomUUID();
        int radius = 16;

        // Load and link on tiny inputs first: in the game these classes and call sites are linked long before.
        List<Pos> tiny = List.of(new Pos(1, 2, 3));
        GuardRules.keptByListeners(tiny, new ArrayList<>(tiny), Pos::asLong, new BitSet()::set);
        LongOpenHashSet warm = new LongOpenHashSet(1);
        warm.add(1L);
        sink += (warm.contains(2L) ? 1 : 0) + player.toString().length() + (GuardRules.Spawn.of(0, 0, radius).covers(1, 1) ? 1 : 0);

        long t0 = System.nanoTime();
        int refused = 0;
        GuardRules.Spawn rule = GuardRules.Spawn.of(0, 0, radius);
        for (Pos p : positions) {
            boolean under;
            if (after) under = rule.covers(p.x, p.z);
            else if (ops.isEmpty() || ops.containsKey(player.toString()) || radius <= 0) under = false;
            else {
                int[] spawn = {0, 64, 0};   // vanilla builds a new spawn position per call
                under = Math.max(Math.abs(p.x - spawn[0]), Math.abs(p.z - spawn[2])) <= radius;
            }
            if (under) refused++;
        }
        long t1 = System.nanoTime();
        List<Pos> kept = new ArrayList<>(positions);   // vanilla's Explosion copies the offered list
        BitSet allowed = new BitSet(positions.size());
        if (after) GuardRules.keptByListeners(positions, kept, Pos::asLong, allowed::set);
        else {
            LongOpenHashSet keys = new LongOpenHashSet(kept.size());
            for (Pos k : kept) keys.add(k.asLong());
            for (int i = 0; i < positions.size(); i++) if (keys.contains(positions.get(i).asLong())) allowed.set(i);
        }
        long t2 = System.nanoTime();
        sink += refused + allowed.cardinality();
        System.out.println(String.format(Locale.ROOT, "%.3f %.3f", (t1 - t0) / 1e6, (t2 - t1) / 1e6));
    }
}
