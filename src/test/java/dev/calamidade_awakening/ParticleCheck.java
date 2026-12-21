package dev.calamidade_awakening;

import dev.calamidade_awakening.api.EmissionRows;
import dev.calamidade_awakening.api.ParticleBudget;
import dev.calamidade_awakening.api.ParticleMath;
import dev.calamidade_awakening.api.v1.Effects;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.Light;
import dev.calamidade_awakening.api.v1.ParticleEmitter;
import dev.calamidade_awakening.api.v1.Point;
import dev.calamidade_awakening.api.v1.Primitive;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.api.v1.Trail;
import net.minecraft.resources.ResourceLocation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/**
 * Particle Engine 0.16.8: the ParticleEmitter API (validation, window, phase, tracks, integrated flag), deterministic
 * variation, birth shapes and cones, the closed-form motion against a fine numeric integration, the exact constant-rate
 * schedule under arbitrary frame splits, budgets (HERO and priority first, coverage, emitter and draw caps, density),
 * registration and the shader/row wiring (rows without the particle flag are untouched). Pure; part of checkBudget,
 * also alone through {@code ./gradlew testParticles}.
 */
public final class ParticleCheck {
    private ParticleCheck() {}
    private static int passed;

    public static void main(String[] args) {
        run();
        System.out.println("testParticles: " + passed + " checks passed");
    }

    static void run() {
        group("api", ParticleCheck::api);
        group("determinism", ParticleCheck::determinism);
        group("shapes", ParticleCheck::shapes);
        group("motion", ParticleCheck::motion);
        group("schedule", ParticleCheck::schedule);
        group("budget", ParticleCheck::budget);
        group("registration", ParticleCheck::registration);
        group("wiring", ParticleCheck::wiring);
        group("cost", ParticleCheck::cost);
    }

    private static void group(String name, Runnable body) {
        int before = passed;
        body.run();
        System.out.println("PASS particle." + name + " (" + (passed - before) + " checks)");
    }

    // ---------------------------------------------------------------- API

    private static void api() {
        Point c = Point.center();
        fails(() -> ParticleEmitter.at(c).build(), "rate or burst required");
        fails(() -> ParticleEmitter.at(c).rate(10).lifetime(0, 5), "lifetime >= 1");
        fails(() -> ParticleEmitter.at(c).rate(10).lifetime(10, 5), "lifetime min <= max");
        fails(() -> ParticleEmitter.at(c).rate(10).lifetime(1, ParticleEmitter.MAX_LIFETIME + 1), "lifetime cap");
        fails(() -> ParticleEmitter.at(c).rate(ParticleEmitter.MAX_RATE + 1), "rate cap");
        fails(() -> ParticleEmitter.at(c).burst(0), "burst >= 1");
        fails(() -> ParticleEmitter.at(c).maxParticles(ParticleEmitter.MAX_PARTICLES + 1), "max particles cap");
        fails(() -> ParticleEmitter.at(c).aftermath(ParticleEmitter.MAX_AFTERMATH + 1), "aftermath cap");
        fails(() -> ParticleEmitter.at(c).direction(0, 0, 0), "zero direction");
        fails(() -> ParticleEmitter.at(c).startAt("Bad-Name"), "marker name");
        fails(() -> ParticleEmitter.between(c, Point.center(0, 1, 0)).sphere(1), "segment keeps its shape");
        fails(() -> ParticleEmitter.at(c).look(Primitive.streak(c, Point.center(0, 1, 0), .1f).build()), "look must be radial");
        fails(() -> ParticleEmitter.at(c).sheet(2, 2, 5, ParticleEmitter.Animation.LOOP, 10), "frames <= cells");
        var simple = ParticleEmitter.at(c).rate(50).lifetime(10, 20).speed(1, 2).gravity(10).drag(1).build();
        require(!simple.integrated(), "gravity and drag stay analytic");
        require(simple.cancel() == ParticleEmitter.Cancel.DRAIN && simple.aftermath() == 60, "default end policy DRAIN, aftermath 60");
        require(simple.collision() == ParticleEmitter.Collision.NONE, "collision off by default");
        require(simple.look() == null && simple.blend() == Trail.Blend.ALPHA, "cheap path by default");
        require(ParticleEmitter.at(c).rate(1).turbulence(1, 1).build().integrated(), "turbulence integrates");
        require(ParticleEmitter.at(c).rate(1).attract(Point.center(), 2).build().integrated(), "attraction integrates");
        require(ParticleEmitter.at(c).rate(1).orbit(90).build().integrated(), "orbit integrates");
        require(ParticleEmitter.at(c).rate(1).collide(ParticleEmitter.Collision.BOUNCE, .5f, 2).build().integrated(), "collision integrates");
        require(simple.reach() > 0 && simple.reach() < 512, "reach bounded");
        require(ParticleEmitter.at(c).rate(1).box(1, 2, 3).build().extent() > 3, "box extent");
        // Window, phase and tracks.
        Timeline tl = Timeline.builder(100).phase("burn", 20, 60, 5, 5).marker("go", 30).marker("halt", 70)
            .track("pulse", keyframe(0, 0), keyframe(100, 1)).build();
        var windowed = ParticleEmitter.at(c).rate(100).startAt("go").stopAt("halt").build();
        windowed.validate(tl);
        require(!windowed.sample(tl, tl.at(10)).emitting(), "before the start marker: paused");
        require(windowed.sample(tl, tl.at(40)).emitting(), "inside the window: emitting");
        require(!windowed.sample(tl, tl.at(80)).emitting(), "after the stop marker: stopped");
        var phased = ParticleEmitter.at(c).rate(100).emitPhase("burn").track(ParticleEmitter.Param.RATE, "pulse").build();
        phased.validate(tl);
        require(!phased.sample(tl, tl.at(10)).emitting(), "outside the phase: paused");
        float mid = phased.sample(tl, tl.at(40)).rate();
        require(Math.abs(mid - .4f) < .02f, "phase weight × RATE track: " + mid);
        fails(() -> ParticleEmitter.at(c).rate(1).startAt("missing").build().validate(tl), "unknown marker rejected");
        fails(() -> ParticleEmitter.at(c).burstAt("missing", 3).build().validate(tl), "unknown burst marker rejected");
        fails(() -> ParticleEmitter.at(c).rate(1).track(ParticleEmitter.Param.SIZE, "nope").build().validate(tl), "unknown track");
        var w = ParticleEmitter.at(c).rate(10).window(10, 20).build();
        require(w.start(tl) == 10 && w.end(tl, 100) == 20, "explicit window");
        require(ParticleEmitter.at(c).burst(5).build().end(tl, 100) == 100, "default window ends with the timeline");
    }

    // ---------------------------------------------------------------- determinism

    private static void determinism() {
        long k = ParticleMath.key(12345, 2, 7);
        require(k == ParticleMath.key(12345, 2, 7), "same key for the same instance, emitter and seed");
        require(k != ParticleMath.key(12345, 3, 7) && k != ParticleMath.key(12345, 2, 8), "emitter index and seed separate keys");
        double sum = 0;
        int same = 0;
        for (int i = 0; i < 20000; i++) {
            float u = ParticleMath.unit(k, i, ParticleMath.SPEED);
            require(u >= 0 && u < 1, "unit in [0,1)");
            sum += u;
            if (u == ParticleMath.unit(k, i, ParticleMath.SPEED)) same++;
        }
        require(same == 20000, "repeatable per index");
        require(Math.abs(sum / 20000 - .5) < .01, "uniform mean " + sum / 20000);
        require(ParticleMath.unit(k, 5, 0) != ParticleMath.unit(k, 5, 1), "channels independent");
        require(ParticleMath.burstIndex(0, 3) != ParticleMath.burstIndex(1, 3) && ParticleMath.burstIndex(0, 3) > 1L << 39,
            "burst indices separate from continuous ones");
    }

    // ---------------------------------------------------------------- shapes

    private static void shapes() {
        double[] o = new double[6], s = new double[6];
        Point c = Point.center();
        var sphere = ParticleEmitter.at(c).rate(1).sphere(2).build();
        var shell = ParticleEmitter.at(c).rate(1).sphere(2).surfaceOnly().build();
        var hemi = ParticleEmitter.at(c).rate(1).hemisphere(2).build();
        var disc = ParticleEmitter.at(c).rate(1).disc(3).build();
        var ring = ParticleEmitter.at(c).rate(1).ring(3, .5f).build();
        var box = ParticleEmitter.at(c).rate(1).box(1, 2, 3).build();
        var cone = ParticleEmitter.at(c).rate(1).cone(20, .5f).direction(0, 0, 1).build();
        for (int i = 0; i < 2000; i++) {
            float a = ParticleMath.unit(9, i, 0), b = ParticleMath.unit(9, i, 1), d = ParticleMath.unit(9, i, 2);
            ParticleMath.shape(sphere, a, b, d, o, s);
            require(len(o) <= 2 + 1e-9, "sphere inside");
            ParticleMath.shape(shell, a, b, d, o, s);
            require(Math.abs(len(o) - 2) < 1e-9, "shell on the surface");
            ParticleMath.shape(hemi, a, b, d, o, s);
            require(o[1] >= 0, "hemisphere upper half");
            ParticleMath.shape(disc, a, b, d, o, s);
            require(o[1] == 0 && Math.hypot(o[0], o[2]) <= 3 + 1e-9, "disc flat inside");
            ParticleMath.shape(ring, a, b, d, o, s);
            double r = Math.hypot(o[0], o[2]);
            require(r >= 2.75 - 1e-9 && r <= 3.25 + 1e-9, "ring band");
            ParticleMath.shape(box, a, b, d, o, s);
            require(Math.abs(o[0]) <= 1 && Math.abs(o[1]) <= 2 && Math.abs(o[2]) <= 3, "box inside");
            ParticleMath.shape(cone, a, b, d, o, s);
            require(Math.abs(o[2]) < 1e-9 && Math.hypot(o[0], o[1]) <= .5 + 1e-9, "cone disc perpendicular to the direction");
            ParticleMath.cone(0, 0, 1, 20, a, b, o, s);
            require(Math.abs(len3(o) - 1) < 1e-9 && o[2] >= Math.cos(Math.toRadians(20)) - 1e-9, "direction inside the cone");
            ParticleMath.cone(0, 1, 0, 180, a, b, o, s);
            require(Math.abs(len3(o) - 1) < 1e-9, "full sphere of directions");
        }
    }

    private static double len(double[] o) { return Math.sqrt(o[0] * o[0] + o[1] * o[1] + o[2] * o[2]); }
    private static double len3(double[] o) { return len(o); }

    // ---------------------------------------------------------------- motion

    private static void motion() {
        double[] m = new double[6];
        ParticleMath.ballistic(1.5, 0, 2, 5, -1, 0, -10, 0, m);
        require(Math.abs(m[0] - 3) < 1e-9 && Math.abs(m[1] - (7.5 - 11.25)) < 1e-9 && Math.abs(m[4] - (5 - 15)) < 1e-9,
            "no drag: v·t + a·t²/2");
        // Drag: compare with a fine semi-implicit integration.
        double k = 2.5, vx = 4, vy = 6, vz = -2, ax = .5, ay = -16, az = 1, t = 1.2;
        double x = 0, y = 0, z = 0, ux = vx, uy = vy, uz = vz, h = 1e-5;
        for (double s = 0; s < t - h / 2; s += h) {
            ux += (ax - k * ux) * h; uy += (ay - k * uy) * h; uz += (az - k * uz) * h;
            x += ux * h; y += uy * h; z += uz * h;
        }
        ParticleMath.ballistic(t, k, vx, vy, vz, ax, ay, az, m);
        require(Math.abs(m[0] - x) < 1e-3 && Math.abs(m[1] - y) < 1e-3 && Math.abs(m[2] - z) < 1e-3, "drag closed form = integration");
        require(Math.abs(m[4] - uy) < 1e-3, "drag velocity");
        // Frame-rate independence: the analytic position depends only on the age.
        ParticleMath.ballistic(.7, k, vx, vy, vz, ax, ay, az, m);
        double y1 = m[1];
        ParticleMath.ballistic(.7, k, vx, vy, vz, ax, ay, az, m);
        require(y1 == m[1], "analytic position independent of frame history");
        // Terminal velocity under drag: a/k.
        ParticleMath.ballistic(60, 3, 0, 0, 0, 0, -12, 0, m);
        require(Math.abs(m[4] + 4) < 1e-6, "terminal velocity a/k");
        // Turbulence: bounded, deterministic.
        double[] tb = new double[3], tb2 = new double[3];
        ParticleMath.turbulence(1, 2, 3, 4, .5, 6, 1, tb);
        ParticleMath.turbulence(1, 2, 3, 4, .5, 6, 1, tb2);
        require(tb[0] == tb2[0] && Math.abs(tb[0]) <= 6 + 1e-9 && Math.abs(tb[1]) <= 6 + 1e-9, "turbulence bounded and repeatable");
        // Frames.
        var sheet = ParticleEmitter.at(Point.center()).rate(1).sheet(4, 2, 8, ParticleEmitter.Animation.LIFETIME, 10).build();
        require(ParticleMath.frame(sheet, 0, 0, 0) == 0 && ParticleMath.frame(sheet, .99f, 0, 0) == 7, "frames over life");
        var loop = ParticleEmitter.at(Point.center()).rate(1).sheet(4, 1, 4, ParticleEmitter.Animation.LOOP, 10).build();
        require(ParticleMath.frame(loop, 0, .25, 0) == 2 && ParticleMath.frame(loop, 0, .45, 0) == 0, "looping frames");
        var rnd = ParticleEmitter.at(Point.center()).rate(1).sheet(4, 1, 4, ParticleEmitter.Animation.RANDOM, 10).build();
        require(ParticleMath.frame(rnd, .1f, 1, .6f) == ParticleMath.frame(rnd, .9f, 3, .6f), "random frame is constant per particle");
    }

    // ---------------------------------------------------------------- schedule

    /** Constant-rate spawn times are identical whatever the frame splits (two clients, any frame rate). */
    private static void schedule() {
        double rate = 37;
        List<Double> a = births(rate, new double[] {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1});
        List<Double> b = births(rate, new double[] {.3, 2.2, .5, 4, 1, 3.7, .1, .2, 1.3, 6.7});
        require(a.size() == b.size(), "same count " + a.size() + " vs " + b.size());
        for (int i = 0; i < a.size(); i++) require(Math.abs(a.get(i) - b.get(i)) < 1e-6, "same birth time #" + i);
        for (int i = 0; i < a.size(); i++) require(Math.abs(a.get(i) - (i + 1) * 20 / rate) < 1e-6, "exact schedule #" + i);
    }

    private static List<Double> births(double rate, double[] frames) {
        List<Double> out = new ArrayList<>();
        double carry = 0, now = 0;
        for (double dt : frames) {
            now += dt;
            double total = ParticleMath.due(carry, rate, dt);
            int count = (int) Math.floor(total);
            carry = total - count;
            for (int j = 0; j < count; j++) out.add(now - ParticleMath.birthAgo(j, count, carry, rate));
        }
        return out;
    }

    // ---------------------------------------------------------------- budget

    private static void budget() {
        var low = ParticleBudget.of("LOW");
        var ultra = ParticleBudget.of("ULTRA");
        require(low.drawn() < ParticleBudget.of("BALANCED").drawn() && ParticleBudget.of("HIGH").drawn() < ultra.drawn(), "caps grow by profile");
        require(low.draws() <= ParticleBudget.MAX_DRAWS && ultra.looks() <= ParticleBudget.MAX_LOOKS, "absolute caps");
        require(ParticleBudget.of("UNLIMITED").drawn() >= 65536, "test profile");
        // HERO (priority 2..3) first, then nearest; decorative emitters take what is left.
        List<ParticleBudget.Request> r = List.of(
            new ParticleBudget.Request(1, 5, 1500, 0),     // near decorative
            new ParticleBudget.Request(2, 40, 1500, 0),    // far HERO
            new ParticleBudget.Request(0, 2, 800, 0));     // nearest, lowest
        int[] totals = new int[3];
        int[] got = ParticleBudget.allocate(r, low, totals);
        require(got[1] == 1500, "HERO gets its full population first on LOW: " + got[1]);
        require(got[0] == 500 && got[2] == 0, "the rest by priority then distance: " + got[0] + "/" + got[2]);
        require(totals[0] == 2000 && totals[1] == 1800 && totals[2] == 1, "totals drawn/rejected/emitters");
        // Coverage guard (overdraw): huge particles near the camera are capped by screens, not by count.
        int[] cov = ParticleBudget.allocate(List.of(new ParticleBudget.Request(1, 1, 1000, .05)), low, null);
        require(cov[0] == 60, "coverage cap 3 screens / 0.05 = 60: " + cov[0]);
        // Emitter cap.
        List<ParticleBudget.Request> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) many.add(new ParticleBudget.Request(1, i, 10, 0));
        int[] e = ParticleBudget.allocate(many, low, totals);
        int drawnEmitters = 0;
        for (int v : e) if (v > 0) drawnEmitters++;
        require(drawnEmitters == low.emitters() && totals[2] == 40 - low.emitters(), "emitter cap");
        // Density: important emitters never thin; decorative ones by profile and distance.
        require(ParticleBudget.density("LOW", 2, 200) == 1 && ParticleBudget.density("LOW", 3, 0) == 1, "HERO/critical keep density");
        require(ParticleBudget.density("ULTRA", 1, 10) == 1, "ULTRA near: full");
        require(ParticleBudget.density("LOW", 1, 10) == .5f && ParticleBudget.density("LOW", 0, 10) < .5f, "LOW thins decoration");
        require(ParticleBudget.density("HIGH", 1, 60) < ParticleBudget.density("HIGH", 1, 10)
            && ParticleBudget.density("HIGH", 1, 120) < ParticleBudget.density("HIGH", 1, 60), "distance LOD");
        require(ParticleBudget.stride(1000, 250) == 4 && ParticleBudget.stride(10, 20) == 1, "uniform decimation stride");
    }

    // ---------------------------------------------------------------- registration

    private static void registration() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("particlecheck", "sparks");
        Effects.register(id, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        Effects.timeline(id, Timeline.builder(60).marker("hit", 20).build());
        Effects.particles(id, ParticleEmitter.at(Point.center()).burstAt("hit", 40).lifetime(5, 10).build());
        fails(() -> Effects.particles(id, ParticleEmitter.at(Point.center()).burst(1).build()), "registered once: duplicate refused");
        ResourceLocation id2 = ResourceLocation.fromNamespaceAndPath("particlecheck", "many");
        Effects.register(id2, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        ParticleEmitter[] nine = new ParticleEmitter[ParticleEmitter.MAX_PER_EFFECT + 1];
        for (int i = 0; i < nine.length; i++) nine[i] = ParticleEmitter.at(Point.center()).burst(1).build();
        fails(() -> Effects.particles(id2, nine), "at most " + ParticleEmitter.MAX_PER_EFFECT + " emitters");
        ResourceLocation id3 = ResourceLocation.fromNamespaceAndPath("particlecheck", "nomarker");
        Effects.register(id3, new Effects.Definition(60, 4, 0xffffffff, Effects.Shape.NONE, Effects.Material.NONE, null, null));
        fails(() -> Effects.particles(id3, ParticleEmitter.at(Point.center()).burstAt("hit", 3).build()), "marker needs a timeline");
        fails(() -> Effects.particles(ResourceLocation.fromNamespaceAndPath("particlecheck", "absent"),
            ParticleEmitter.at(Point.center()).burst(1).build()), "effect must be registered");
        // A look reuses a radial primitive (one row per emitter).
        var look = ParticleEmitter.at(Point.center()).rate(5)
            .look(Primitive.billboard(Point.center(), .2f).emission(Emission.builder().core(0xffffffff, 2).build()).build()).build();
        require(look.look() != null && look.priority() == Light.Priority.NORMAL, "look attached");
    }

    // ---------------------------------------------------------------- wiring

    private static void wiring() {
        require(EmissionRows.FLAG_PARTICLE == 64 && (EmissionRows.FLAG_PARTICLE & (EmissionRows.FLAG_EXTENDED | EmissionRows.FLAG_MATERIAL)) == 0,
            "particle flag distinct");
        String fsh = read("src/main/resources/assets/calamidade_awakening/shaders/core/trail.fsh");
        require(fsh.contains("bool particle = (flags & 64) != 0;"), "trail.fsh reads the particle flag");
        require(fsh.contains("age = particle ? trailAge : clamp(abs(b), 0.0, 1.0);"), "radial rows keep their radial age without the flag");
        require(fsh.contains("vec3 particleTint = particle ? caeToLinear(vertexColor.rgb) : vec3(1.0);"), "tint is 1 without the flag");
        String emission = read("src/main/java/dev/calamidade_awakening/client/TrailEmission.java");
        require(emission.contains("ParticleBudget.MAX_LOOKS"), "emission rows reserve the particle looks");
        String frame = read("src/main/java/dev/calamidade_awakening/client/TrailFrame.java");
        require(frame.contains("particles.update(") && frame.contains("particles.build("), "particles drawn by the trail lane");
        require(frame.indexOf("particles.build(") > frame.indexOf("for (Item it : items)"), "particle runs after trails and primitives");
    }

    // ---------------------------------------------------------------- cost

    /** Informative: closed-form evaluation of 10 000 particles (the analytic path's whole per-frame motion cost). */
    private static void cost() {
        double[] m = new double[6];
        double sink = 0;
        long best = Long.MAX_VALUE;
        for (int rep = 0; rep < 30; rep++) {
            long t0 = System.nanoTime();
            for (int i = 0; i < 10000; i++) {
                ParticleMath.ballistic(i * 1e-4, 1.5, 1, 2, 3, 0, -9.8, 0, m);
                sink += m[1];
            }
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.println("MEASURE particle analytic motion 10000 particles " + String.format(java.util.Locale.ROOT, "%.3f", best / 1e6)
            + " ms (best of 30, JIT warm; sink " + (sink != 0) + ")");
        require(best > 0, "measured");
    }

    // ---------------------------------------------------------------- helpers

    private static String read(String path) {
        try { return Files.readString(Path.of(path)); } catch (java.io.IOException e) { throw new IllegalStateException(path, e); }
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (IllegalArgumentException expected) {
            passed++;
            return;
        }
        throw new AssertionError("Expected a failure: " + what);
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }
}
