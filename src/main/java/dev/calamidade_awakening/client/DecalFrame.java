package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.CookieAtlas;
import dev.calamidade_awakening.api.DecalMath;
import dev.calamidade_awakening.api.EnergyMaterialMath;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.api.v1.Decal;
import dev.calamidade_awakening.api.v1.Emission;
import dev.calamidade_awakening.api.v1.EnergyMaterial;
import dev.calamidade_awakening.api.v1.Timeline;
import dev.calamidade_awakening.net.StageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Surface decals of the current frame (0.16.7). Resolves the {@link Decal decals} of every resident instance each
 * frame (moving anchors, sockets and terrain fronts follow), keeps the ones whose instance ended naturally as detached
 * aftermath (frozen where they were, finishing their own envelope; bounded by {@value Decal#MAX_DETACHED}), culls them
 * by distance and bounding sphere against the camera, admits HERO and higher priorities first, then the nearest, up to
 * the profile's cap ({@link DecalMath#cap}), and packs one data row each for the terrain surface pass (no pass of its
 * own: one shared full-screen pass draws heat and decals). Textures live in the light-cookie atlas
 * ({@link LightCookies}): one upload per PNG, shared with the lights. Receiver masks (surface-locked decals, projected
 * decals that skip entities) live in {@link DecalReceiverStore}. Render thread only.
 */
final class DecalFrame {
    static final int TEXELS = DecalMath.TEXELS, ROWS = DecalMath.MAX_PER_FRAME;
    /** Frames a resident decal that cannot be resolved (its anchor vanished) is kept before it is dropped. */
    private static final int STALE_FRAMES = 40;

    /** One resolved decal (live or detached). Positions are absolute world coordinates. */
    static final class Item {
        final long order;
        final int index;
        final Decal decal;
        final ResourceLocation effect;
        boolean hero;
        double range;
        double cx, cy, cz;
        final double[] n = new double[3], t = new double[3], w = new double[3];
        float halfWidth, halfLength;
        Decal.State state;
        float glowIntensity;
        int glowColor;
        EnergyMaterial material;
        EnergyMaterial.State materialState;
        float seed;
        /** Decal age (ticks since its start) at the last resolution; for a detached decal, at the detach. */
        double age;
        /** Decal age when its instance ended (NaN while attached). */
        double endedAt = Double.NaN;
        /** Game time (with partial) of the detach. */
        double detachedAt;
        long lastFrame;

        Item(long order, int index, Decal decal, ResourceLocation effect) {
            this.order = order; this.index = index; this.decal = decal; this.effect = effect;
        }

        boolean detached() { return !Double.isNaN(endedAt); }

        /** Decal age now. */
        double ageAt(double now) { return detached() ? endedAt + (now - detachedAt) : age; }
    }

    /** A decal admitted this frame with its per-frame values. */
    private record Drawn(Item item, double age, float envelope, float fade, double distance) {}

    /** Frame counters (F7, tests): resident live, detached, drawn, culled, rejected by the cap, textured, cancelled. */
    static final class Stats {
        int live, detached, drawn, culled, rejected, textured, waiting, receiverWait;
        long cancelled, expired, evicted, unloaded;
    }

    private final StageScene scene;
    private final LightCookies cookies;
    private final DataTexture texture = new DataTexture(TEXELS, ROWS);
    private final float[] data = new float[TEXELS * 4 * ROWS];
    private final Map<Long, Item> live = new LinkedHashMap<>();
    private final List<Item> detached = new ArrayList<>();
    private final List<Drawn> drawn = new ArrayList<>();
    private final Set<Long> seen = new HashSet<>();
    private final Stats stats = new Stats();
    private final DecalReceiverStore receivers = new DecalReceiverStore();
    private final float[] rect = new float[4], glow = new float[3];
    private long frame;
    private String profile = "BALANCED";
    private int atlas;

    DecalFrame(StageScene scene, LightCookies cookies) {
        this.scene = scene;
        this.cookies = cookies;
    }

    /** Counters of the last frame. */
    Stats stats() { return stats; }

    /** True when this frame has decals to draw. */
    boolean any() { return !drawn.isEmpty(); }

    /** Decals drawn this frame. */
    int count() { return drawn.size(); }

    /** True when a drawn decal belongs to a HERO effect. */
    boolean heroNeeds() {
        for (Drawn d : drawn) if (d.item().hero) return true;
        return false;
    }

    /** Resolves, detaches, culls and admits this frame's decals. */
    void collect(Vec3 camera, float partial, String profileName) {
        frame++;
        profile = profileName;
        drawn.clear();
        stats.live = stats.detached = stats.drawn = stats.culled = stats.rejected = stats.textured = stats.waiting = 0;
        stats.receiverWait = 0;
        var mc = Minecraft.getInstance();
        if (mc.level == null) {
            clear();
            return;
        }
        double now = mc.level.getGameTime() + partial;
        resolve(now, partial);
        retire(now);
        // Receiver masks: captured when a decal activates (visible or not), regrown as a live decal moves or grows.
        receivers.beginFrame();
        List<Item> alive = new ArrayList<>(live.size() + detached.size());
        for (Item it : live.values()) if (it.lastFrame == frame && it.state != null) { receivers.ensure(it, mc.level); alive.add(it); }
        for (Item it : detached) { receivers.ensure(it, mc.level); alive.add(it); }
        for (Item it : live.values()) if (it.lastFrame != frame) alive.add(it);
        receivers.retain(alive);
        List<DecalMath.Candidate<Drawn>> candidates = new ArrayList<>();
        for (Item it : live.values()) if (it.lastFrame == frame) consider(it, it.age, camera, candidates);
        for (Item it : detached) consider(it, it.ageAt(now), camera, candidates);
        stats.live = live.size();
        stats.detached = detached.size();
        stats.rejected = DecalMath.admit(candidates, DecalMath.cap(profile));
        for (var c : candidates) drawn.add(c.item());
        stats.drawn = drawn.size();
    }

    /** Resolves the decals of every resident instance. */
    private void resolve(double now, float partial) {
        seen.clear();
        for (StageEvent ev : scene.events()) {
            VisualKind kind = VisualKind.byId(ev.visual());
            if (kind == null) continue;
            List<Decal> list = kind.decals();
            if (list.isEmpty()) continue;
            double realAge = now - ev.tick();
            if (realAge < 0) continue;
            double local = scene.localAge(ev, realAge);
            Timeline.Sampler sampler = kind.clock().at(local);
            Vec3 center = scene.origin(ev, partial);
            if (center == null) continue;
            Basis basis = scene.basis(ev, partial);
            double[] l = vec(StageScene.turn(basis, 1, 0, 0)), u = vec(StageScene.turn(basis, 0, 1, 0)),
                f = vec(StageScene.turn(basis, 0, 0, 1));
            for (int i = 0; i < list.size(); i++) {
                Decal d = list.get(i);
                double age = local - d.start(kind.timeline());
                long key = ev.order() * Decal.MAX_PER_EFFECT + i;
                if (age < 0 || DecalMath.dead(d, age, Double.NaN)) {
                    live.remove(key);
                    continue;
                }
                seen.add(key);
                Item it = live.get(key);
                if (it == null) {
                    it = new Item(ev.order(), i, d, ResourceLocation.tryParse(kind.networkKey()));
                    live.put(key, it);
                }
                if (place(it, ev, kind, sampler, center, basis, l, u, f, age, partial)) it.lastFrame = frame;
            }
        }
    }

    /** Places one decal (frame, state, glow); false when its points cannot be resolved this frame. */
    private boolean place(Item it, StageEvent ev, VisualKind kind, Timeline.Sampler sampler, Vec3 center, Basis basis,
                          double[] l, double[] u, double[] f, double age, float partial) {
        Decal d = it.decal;
        Decal.State st = d.sample(sampler, age / 20.0);
        Vec3 a = scene.point(ev, center, basis, d.from(), partial);
        if (a == null) return false;
        Vec3 off = StageScene.turn(basis, st.x(), st.y(), st.z());
        DecalMath.axes(l, u, f, d.yaw(), d.pitch(), d.kind() == Decal.Kind.SPAN ? 0 : st.rotation(), it.n, it.t, it.w);
        if (d.kind() == Decal.Kind.SPAN) {
            Vec3 b = scene.point(ev, center, basis, d.to(), partial);
            if (b == null) return false;
            double[] c = new double[3];
            double half = DecalMath.span(vec(a.add(off)), vec(b.add(off)), it.n, it.t, it.w, c);
            if (half < 0) return false;
            DecalMath.rotate(it.n, it.t, it.w, st.rotation());
            it.cx = c[0]; it.cy = c[1]; it.cz = c[2];
            it.halfLength = (float) half;
        } else {
            it.cx = a.x + off.x; it.cy = a.y + off.y; it.cz = a.z + off.z;
            it.halfLength = d.length() * st.size();
        }
        it.halfWidth = d.width() * st.size();
        it.state = st;
        it.hero = kind.hero();
        it.range = kind.range;
        it.seed = (ev.seed() & 0xFFFFL) / 65535f;
        it.age = age;
        Emission em = d.emission();
        if (em != null) {
            Emission.State es = em.sample(sampler);
            it.glowColor = em.coreColor();
            it.glowIntensity = Math.min(Decal.MAX_INTENSITY, st.intensity() * es.coreIntensity());
        } else {
            it.glowColor = d.glow();
            it.glowIntensity = st.intensity();
        }
        it.material = d.material() != null ? d.material() : em != null ? em.material() : null;
        it.materialState = it.material == null ? null : it.material.sample(sampler);
        return true;
    }

    /** Detaches the decals of instances that ended naturally; drops dead, unloaded and excess aftermath. */
    private void retire(double now) {
        var level = Minecraft.getInstance().level;
        for (Iterator<Map.Entry<Long, Item>> iter = live.entrySet().iterator(); iter.hasNext(); ) {
            Item it = iter.next().getValue();
            long key = it.order * Decal.MAX_PER_EFFECT + it.index;
            if (scene.awaiting(it.order)) continue;
            if (seen.contains(key)) {
                if (frame - it.lastFrame > STALE_FRAMES) iter.remove();
                continue;
            }
            iter.remove();
            if (scene.has(it.order) || it.state == null) continue;
            // The instance is gone without a stop: the decal plays its aftermath on its own.
            it.endedAt = it.age;
            it.detachedAt = now;
            if (!DecalMath.dead(it.decal, it.age, it.endedAt)) detached.add(it);
        }
        for (Iterator<Item> iter = detached.iterator(); iter.hasNext(); ) {
            Item it = iter.next();
            if (DecalMath.dead(it.decal, it.ageAt(now), it.endedAt)) {
                iter.remove();
                stats.expired++;
            } else if (level != null && !level.getChunkSource().hasChunk(
                    net.minecraft.util.Mth.floor(it.cx) >> 4, net.minecraft.util.Mth.floor(it.cz) >> 4)) {
                // The client chunk cache, not ClientLevel.hasChunk (always true on the client).
                iter.remove();
                stats.unloaded++;
            }
        }
        if (detached.size() > Decal.MAX_DETACHED) {
            // Least important first, then the oldest.
            detached.sort(java.util.Comparator.<Item>comparingInt(i -> DecalMath.tier(i.decal, i.hero))
                .thenComparingDouble(i -> -i.ageAt(now)));
            int drop = detached.size() - Decal.MAX_DETACHED;
            detached.subList(0, drop).clear();
            stats.evicted += drop;
        }
    }

    /** Envelope, distance and frustum test of one decal; adds it to the candidates when it shows. */
    private void consider(Item it, double age, Vec3 camera, List<DecalMath.Candidate<Drawn>> out) {
        Decal d = it.decal;
        Decal.State st = it.state;
        if (st == null || !st.visible()) return;
        if (DecalReceiverStore.mode(d) != dev.calamidade_awakening.api.DecalReceivers.Mode.NONE) {
            if (receivers.oversized(it)) { receivers.rejected++; return; }
            var grid = receivers.grid(it);
            if (grid == null || !grid.captured()) { stats.receiverWait++; return; }
        }
        float env = DecalMath.envelope(d, age, it.endedAt);
        if (env <= 1e-3f) return;
        double rx = it.cx - camera.x, ry = it.cy - camera.y, rz = it.cz - camera.z;
        double radius = DecalMath.boundingRadius(it.halfWidth, it.halfLength, d.depth());
        double distance = Math.max(0, Math.sqrt(rx * rx + ry * ry + rz * rz) - radius);
        float far = d.fadeFar() > 0 ? d.fadeFar() : (float) it.range;
        float near = d.fadeFar() > 0 ? d.fadeNear() : far * .75f;
        far = Math.min(far, LightFrame.sharedFogEnd() + (float) radius);
        if (distance >= far || !LightFrame.sphereInView(rx, ry, rz, radius)) {
            stats.culled++;
            return;
        }
        float fade = DecalMath.distanceFade(distance, Math.min(near, far * .99f), far);
        out.add(new DecalMath.Candidate<>(DecalMath.tier(d, it.hero), distance, new Drawn(it, age, env, fade, distance)));
    }

    /**
     * Writes the admitted decals into the data texture (textures resolved through the shared cookie atlas) and returns
     * the uniforms for the terrain surface pass.
     */
    void bind(cyou.rimuru.rimulib.mc1211.client.render.Uniforms u, Vec3 camera, boolean flashAllowed) {
        int k, rows = 0;
        boolean anyTexture = false;
        List<Item> items = new ArrayList<>(drawn.size());
        for (Drawn dr : drawn) items.add(dr.item());
        int mask = receivers.prepare(items);
        for (Drawn dr : drawn) {
            if (rows >= ROWS) break;
            Item it = dr.item();
            Decal d = it.decal;
            Decal.State st = it.state;
            boolean textured = false;
            if (d.texture() != null) {
                LightCookies.Entry entry = cookies.get(d.texture(), 512);
                if (entry.ready()) {
                    LightCookies.Version v = entry.std;
                    int f = d.frames() <= 1 ? 0 : (int) Math.floor(st.frame() + (it.detached() ? d.fps() * (dr.age() - it.endedAt) / 20.0 : 0));
                    CookieAtlas.frameRect(v.cell, v.width, v.height, 1, d.frames(), f, rect);
                    textured = true;
                    anyTexture = true;
                    stats.textured++;
                } else {
                    stats.waiting++;
                    if (d.pattern() == Decal.Pattern.TEXTURE) continue;
                }
            }
            var mode = DecalReceiverStore.mode(d);
            int maskOffset = mode == dev.calamidade_awakening.api.DecalReceivers.Mode.NONE ? 0 : receivers.offset(it);
            if (!dev.calamidade_awakening.api.DecalReceivers.drawable(mode, maskOffset)) {
                receivers.rejected++;
                continue;
            }
            k = rows * TEXELS * 4;
            float opacity = dr.envelope() * st.weight() * st.alpha() * dr.fade() * ((d.color() >>> 24) / 255f);
            // A detached decal keeps turning with its spin.
            double[] n = it.n, t = it.t.clone(), w = it.w.clone();
            if (it.detached() && d.spin() != 0) DecalMath.rotate(n, t, w, (float) (d.spin() * (dr.age() - it.endedAt) / 20.0));
            k = put(k, (float) (it.cx - camera.x), (float) (it.cy - camera.y), (float) (it.cz - camera.z), opacity);
            k = put(k, (float) w[0], (float) w[1], (float) w[2], it.halfWidth);
            k = put(k, (float) t[0], (float) t[1], (float) t[2], it.halfLength);
            k = put(k, (float) n[0], (float) n[1], (float) n[2], d.depth());
            boolean material = it.material != null && it.materialState != null;
            k = put(k, DecalMath.code(d, textured, material), d.normalFilter(), d.softness(), st.reveal());
            int tint = st.tint();
            k = put(k, red(d.color()) * red(tint), green(d.color()) * green(tint), blue(d.color()) * blue(tint), d.revealGlow());
            float heat = DecalMath.heat(d.cooling(), dr.age());
            float gain = dr.envelope() * st.weight() * dr.fade();
            if (d.cooling() > 0) DecalMath.glow(it.glowColor, d.coolColor(), heat, it.glowIntensity * gain, glow);
            else DecalMath.glow(it.glowColor, it.glowColor, 1, it.glowIntensity * gain, glow);
            k = put(k, glow[0], glow[1], glow[2], it.seed);
            k = put(k, d.uScale(), d.vScale(), st.uOffset(), st.vOffset());
            k = textured ? put(k, rect[0], rect[1], rect[2], rect[3]) : put(k, 0, 0, 0, 0);
            double seconds = dr.age() / 20.0;
            k = put(k, d.patternScale(), d.detail(), (float) (seconds % 4096.0), 0);
            if (material)
                EnergyMaterialMath.pack(it.material, it.materialState, seconds, it.seed, gain * heat,
                    EnergyMaterialMath.layers(profile), EnergyMaterialMath.octaves(profile), data, k);
            // 16-17: receiver mask (grid corner relative to the camera, texel offset; size, mode 0 none / 1 locked / 2 solid).
            int m = (rows * TEXELS + 16) * 4;
            var grid = receivers.grid(it);
            if (grid != null && mode != dev.calamidade_awakening.api.DecalReceivers.Mode.NONE) {
                put(m, (float) (grid.x0 - camera.x), (float) (grid.y0 - camera.y), (float) (grid.z0 - camera.z), maskOffset);
                put(m + 4, grid.nx, grid.ny, grid.nz, mode.ordinal());
            } else {
                put(m, 0, 0, 0, 0);
                put(m + 4, 0, 0, 0, 0);
            }
            rows++;
        }
        stats.drawn = rows;
        int id = texture.upload(data, rows);
        atlas = cookies.texture();
        int count = rows;
        u.glTexture("CaDecalData", id);
        u.glTexture("CaDecalAtlas", atlas != 0 && anyTexture ? atlas : id);
        u.glTexture("CaDecalMask", mask != 0 ? mask : id);
        u.f4("CaDecalInfo", count, DecalMath.overlap(profile), DecalMath.octaves(profile), atlas != 0 && anyTexture ? 1 : 0);
        u.f1("CaDecalSide", CookieAtlas.SIDE);
    }

    /** Uniforms of a terrain pass with no decals (the shader skips the decal code). */
    static void none(cyou.rimuru.rimulib.mc1211.client.render.Uniforms u, int dataTexture) {
        u.glTexture("CaDecalData", dataTexture);
        u.glTexture("CaDecalAtlas", dataTexture);
        u.glTexture("CaDecalMask", dataTexture);
        u.f4("CaDecalInfo", 0, 0, 0, 0);
        u.f1("CaDecalSide", CookieAtlas.SIDE);
    }

    /**
     * An instance was stopped (end packet, or dropped by the server's live list): its decals go, except those with
     * {@link Decal.Builder#keepOnCancel}, which persist as after a natural end.
     */
    void cancel(long order, double now) {
        for (Iterator<Item> iter = live.values().iterator(); iter.hasNext(); ) {
            Item it = iter.next();
            if (it.order != order) continue;
            iter.remove();
            if (it.decal.keepOnCancel() && it.state != null) {
                it.endedAt = it.age;
                it.detachedAt = now;
                if (!DecalMath.dead(it.decal, it.age, it.endedAt)) detached.add(it);
            } else stats.cancelled++;
        }
    }

    /** Removes every decal (level change, disconnect, explicit clear). */
    void clear() {
        stats.cancelled += live.size() + detached.size();
        live.clear();
        detached.clear();
        drawn.clear();
        receivers.clear();
    }

    /** Removes every decal of one effect (live and detached); returns how many went. */
    int clear(ResourceLocation effect) {
        int before = live.size() + detached.size();
        live.values().removeIf(it -> effect.equals(it.effect));
        detached.removeIf(it -> effect.equals(it.effect));
        int removed = before - live.size() - detached.size();
        stats.cancelled += removed;
        return removed;
    }

    /** Decals alive on this client (attached and detached). */
    int resident() { return live.size() + detached.size(); }

    /** Detached (aftermath) decals on this client. */
    int detachedCount() { return detached.size(); }

    /** Releases the GL data texture (resource reload); it is created again on use. */
    void release() {
        texture.release();
        receivers.release();
    }

    /** A client block change: updates the receiver masks that contain it. */
    void blockChanged(net.minecraft.client.multiplayer.ClientLevel level, net.minecraft.core.BlockPos pos,
                      net.minecraft.world.level.block.state.BlockState before, net.minecraft.world.level.block.state.BlockState after) {
        receivers.blockChanged(level, pos, before, after);
    }

    void chunkChanged(int x, int z) { receivers.chunkChanged(x, z); }

    /** Receiver mask summary (F7 line, tests). */
    String receiverSummary() { return receivers.summary(); }

    /** One-line F7 and test summary. */
    String summary() {
        var s = stats;
        return String.format(java.util.Locale.ROOT,
            "decals: %d live · %d aftermath · %d drawn (cap %d, overlap %d) · %d culled · %d over cap · %d textured · %d loading · %d receivers pending · cancelled %d · expired %d · evicted %d · unloaded %d",
            s.live, s.detached, s.drawn, DecalMath.cap(profile), DecalMath.overlap(profile), s.culled, s.rejected,
            s.textured, s.waiting, s.receiverWait, s.cancelled, s.expired, s.evicted, s.unloaded);
    }

    private int put(int k, float x, float y, float z, float w) {
        data[k] = x; data[k + 1] = y; data[k + 2] = z; data[k + 3] = w;
        return k + 4;
    }

    private static double[] vec(Vec3 v) { return new double[] {v.x, v.y, v.z}; }
    private static float red(int argb) { return ((argb >> 16) & 255) / 255f; }
    private static float green(int argb) { return ((argb >> 8) & 255) / 255f; }
    private static float blue(int argb) { return (argb & 255) / 255f; }
}
