package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.Basis;
import dev.calamidade_awakening.api.FrameBudget;
import dev.calamidade_awakening.api.FrameLimits;
import dev.calamidade_awakening.api.Quality;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.net.StageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Independent client timeline; no framebuffers or game state mutations. */
public final class StageScene {
    /** Mark slots of the engine field shader ({@code awakening_field.fsh}). */
    static final int MAX_VOLUMES = 4;
    /**
     * {@code age} is the real age with the partial tick; {@code localAge} the timeline age (equal without sustain).
     * Progress, opacity and the impact accent follow the local age (0.7.0). {@code basis} is the instance frame of this
     * frame (0.10.0): the start orientation, or the anchor's interpolated body yaw plus the yaw offset.
     */
    public record Sample(StageEvent event, VisualKind kind, Vec3 relative, float progress,
                         float opacity, float seed, double distance, double age, double localAge, Basis basis) {
        /** World vector of a local one (x left, y up, z forward) in this instance's frame. */
        public Vec3 turn(double x, double y, double z) { return StageScene.turn(basis, x, y, z); }
        /** Public clock handed to addon layers, with the timeline sampled at the local age. */
        public dev.calamidade_awakening.api.v1.client.AddonLayers.Time time() {
            return new dev.calamidade_awakening.api.v1.client.AddonLayers.Time(progress, opacity, seed, kind.radius,
                kind.clock().at(localAge));
        }
    }
    /**
     * Selection of one frame. {@code limits} are the caps applied (0.11.2: a quality profile or the test profile);
     * {@code quality()} is the tier addons see. {@code eligible} counts the visible instances that competed for the
     * frame, so {@code eligible > effects.size()} means the caps cut something (AUTO quality, 0.11.2).
     */
    public record Plan(List<Sample> effects, List<Sample> volumes, FrameLimits limits, int eligible, List<Sample> lit,
                       Coverage coverage) {
        /** Fase 3 form: the light lane is the drawn instances (no decoupling), no coverage counters. */
        public Plan(List<Sample> effects, List<Sample> volumes, FrameLimits limits, int eligible) {
            this(effects, volumes, limits, eligible, effects, Coverage.NONE);
        }
        public Quality quality() { return limits.tier(); }
        /** True when the effect cap left visible instances out of this frame. */
        public boolean cut() { return eligible > effects.size(); }
    }
    /**
     * Where the instances of a frame went (0.15.0, fase 4, F7): resident; eligible (in range, visible envelope, anchor
     * loaded); drawn (the effect cap); light-only (not drawn, but their lights still compete in the lights pass);
     * excluded (out of range, faded out or anchor not loaded). Lights declared by each group, before any light culling.
     */
    public record Coverage(int resident, int eligible, int drawn, int lightOnly, int excluded, int declared,
                           int declaredDrawn, int declaredLightOnly, int declaredExcluded) {
        public static final Coverage NONE = new Coverage(0, 0, 0, 0, 0, 0, 0, 0, 0);
    }
    private final Map<Long, StageEvent> active = new LinkedHashMap<>();
    /** Real release age of sustained instances, by order (0.7.0). */
    private final Map<Long, Long> released = new HashMap<>();
    private ClientLevel level;
    private long previousTick = Long.MIN_VALUE;
    private static final int[] CORE_TICKS = {4, 69, 120, 145};
    private static final String[] CORE_SOUNDS = {"core_gather", "core_tension", "core_rupture", "core_echo"};
    private static final int MAX_LIVE = 96;

    public boolean updateLevel(ClientLevel current) {
        if (level == current) return false;
        level = current;
        previousTick = current == null ? Long.MIN_VALUE : current.getGameTime() - 1;
        active.clear();
        awaiting.clear();
        aims.clear();
        released.clear();
        return true;
    }

    // A fast local clock can finish drawing before the authoritative end. Keep only the id until end/live list.
    private final java.util.Set<Long> awaiting = new java.util.HashSet<>();

    public boolean awaiting(long order) { return awaiting.contains(order); }

    public boolean remove(long order) {
        released.remove(order);
        return active.remove(order) != null || awaiting.remove(order);
    }

    /** Instances dropped by the server's live lists since the client started (0.15.0, F7). */
    private int reconciled;

    /**
     * 0.15.0: the server's list of the instances this client should show; any other resident instance lost its end
     * packet and is dropped. Returns the orders for the shared termination path.
     */
    public java.util.List<Long> reconcile(long[] orders) {
        java.util.Set<Long> keep = new java.util.HashSet<>();
        for (long o : orders) keep.add(o);
        java.util.List<Long> gone = new java.util.ArrayList<>();
        for (long order : active.keySet()) if (!keep.contains(order)) gone.add(order);
        for (long order : awaiting) if (!keep.contains(order)) gone.add(order);
        reconciled += gone.size();
        return gone;
    }

    /** Instances dropped by reconciliation so far (F7). */
    public int reconciled() { return reconciled; }

    /** Resident sustained instances and how many of them are released (F7, 0.15.0). */
    public int[] sustained() {
        int held = 0, out = 0;
        for (StageEvent e : active.values()) if (VisualKind.byId(e.visual()).sustained()) {
            if (released.containsKey(e.order())) out++; else held++;
        }
        return new int[] {held, out};
    }

    /** Release of a sustained instance, sent by the server (also to late arrivals right after the start). */
    public void release(long order, long age) {
        if (active.containsKey(order)) released.put(order, age);
    }

    /** 0.16.0: true when a sustained instance received its release. */
    public boolean released(long order) { return released.containsKey(order); }

    /** Timeline age of an instance at a real age; equal to the real age without sustain. */
    public double localAge(StageEvent event, double realAge) {
        return VisualKind.byId(event.visual()).localAge(realAge, released.getOrDefault(event.order(), -1L));
    }

    /** Without sustain: the real age reached the duration. With sustain: the release played out. */
    private boolean expired(StageEvent event, long realAge) {
        VisualKind kind = VisualKind.byId(event.visual());
        if (!kind.sustained()) return realAge >= kind.duration;
        Long release = released.get(event.order());
        return release != null && realAge >= kind.timeline().endAge(release, kind.duration);
    }
    /** Resident instances, read-only (0.11.0: dust bursts of terrain edits). */
    public java.util.Collection<StageEvent> events() { return java.util.Collections.unmodifiableCollection(active.values()); }

    /** 0.16.8: true when no instance is active (lets idle lanes skip without allocating an iterator). */
    public boolean noEvents() { return active.isEmpty(); }

    /** True while the instance with this order is resident (0.11.0, terrain state pruning). */
    public boolean has(long order) { return active.containsKey(order); }

    /** True while a HERO effect is resident on this client (0.11.2: AUTO quality never changes during one). */
    public boolean heroActive() {
        for (StageEvent effect : active.values()) if (VisualKind.byId(effect.visual()).hero()) return true;
        return false;
    }

    /** Resident sequences on this client, for diagnostics. */
    public int size() { return active.size(); }

    /** Resident sequences by source kind, in {@code EffectSource.Kind} order (0.10.0, F7). */
    public int[] sizeBySource() {
        int[] counts = new int[dev.calamidade_awakening.api.v1.EffectSource.Kind.values().length];
        for (StageEvent event : active.values()) counts[event.source().ordinal()]++;
        return counts;
    }

    /**
     * 0.16.0: interpolated center of an instance (follows its anchor), or null while the anchor is not loaded. Used by
     * the trail lane, which samples every resident instance with trails, drawn or not.
     */
    public Vec3 origin(StageEvent event, float partial) { return center(event, partial); }

    /** 0.16.0: the client level the scene belongs to (null before the first one). */
    public ClientLevel level() { return level; }

    private Vec3 center(StageEvent event, float partial) {
        if (event.entityId() < 0) return event.center();
        var entity = level.getEntity(event.entityId());
        if (entity == null || !entity.getUUID().equals(event.anchorUuid()) || entity.isRemoved()) return null;
        Vec3 o = event.offset();
        // 0.13.0: Effects.anchorSocket: the center follows a rig anchor (offset in the anchor's frame).
        VisualKind kind = VisualKind.byId(event.visual());
        if (kind != null && kind.socket() != null)
            return dev.calamidade_awakening.client.boss.AnchorCache.resolve(entity, kind.socket(), partial).at(-o.x, o.y, o.z);
        return entity.getPosition(partial).add(turn(basis(event, partial), o.x, o.y, o.z));
    }

    /**
     * Frame of an instance this frame (0.10.0): the start orientation, or, when the yaw follows the anchor's body, the
     * body yaw interpolated like the entity renderer does ({@code Mth.rotLerp} of {@code yBodyRotO} and
     * {@code yBodyRot}) plus the yaw offset. Falls back to the start orientation while the anchor is not loaded.
     */
    public Basis basis(StageEvent event, float partial) {
        if (!event.followBody()) return event.basis();
        var entity = anchor(event);
        if (entity == null) return event.basis();
        float body = entity instanceof net.minecraft.world.entity.LivingEntity living
            ? net.minecraft.util.Mth.rotLerp(partial, living.yBodyRotO, living.yBodyRot) : entity.getViewYRot(partial);
        return Basis.of(body + event.yaw(), event.pitch());
    }

    /** World vector of a local one (x left, y up, z forward); no work for the identity frame. */
    static Vec3 turn(Basis basis, double x, double y, double z) {
        if (basis.identity()) return new Vec3(x, y, z);
        return new Vec3(basis.worldX(x, y, z), basis.worldY(x, y, z), basis.worldZ(x, y, z));
    }

    /** Aim rays already cast this frame, by entity id and reach (several beams may share one). */
    private final Map<Long, Vec3> aims = new HashMap<>();

    /** (0.16.6) Resolves {@code Point.terrainFront} from the client terrain state; set by the client hooks. */
    interface FrontResolver {
        Vec3 resolve(StageEvent event, Vec3 center, Basis basis, int edit, double up, float partial);
    }

    static FrontResolver fronts;
    /** 0.17.0: camera-relative unit direction of a sky model socket (model id, bone) of the last drawn frame, or null. */
    static java.util.function.BiFunction<String, String, double[]> skySockets;

    /** 0.17.1: world point of an object (or socket) of an instance's cinematic scene, from the last evaluated frame. */
    interface CinematicPoints {
        Vec3 resolve(long order, String object, String socket);
    }

    static CinematicPoints cinematicPoints;

    /** Forgets the aim rays of the previous frame. */
    void newFrame() { aims.clear(); }

    /**
     * World position of a {@link dev.calamidade_awakening.api.v1.Point} of an instance (0.9.0), or null when the
     * entity it needs (anchor or caster) is not loaded on this client. {@code center} is the interpolated center and
     * {@code basis} the instance frame (0.10.0), which turns the offsets of center points.
     */
    public Vec3 point(StageEvent event, Vec3 center, Basis basis, dev.calamidade_awakening.api.v1.Point point, float partial) {
        var source = point.source();
        if (source == dev.calamidade_awakening.api.v1.Point.Source.CENTER) return center.add(turn(basis, point.x(), point.y(), point.z()));
        if (source == dev.calamidade_awakening.api.v1.Point.Source.WORLD) return new Vec3(point.x(), point.y(), point.z());
        if (source == dev.calamidade_awakening.api.v1.Point.Source.TERRAIN_FRONT)
            return fronts == null ? null : fronts.resolve(event, center, basis, point.terrainEdit(), point.y(), partial);
        if (source == dev.calamidade_awakening.api.v1.Point.Source.SKY_SOCKET) {
            // 0.17.0: a direction in the sky (no world position): the point is placed at the requested camera distance.
            double[] dir = skySockets == null ? null : skySockets.apply(point.skyModel(), point.skyBone());
            if (dir == null) return null;
            Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            return eye.add(dir[0] * point.reach(), dir[1] * point.reach(), dir[2] * point.reach());
        }
        if (source == dev.calamidade_awakening.api.v1.Point.Source.CINEMATIC)
            return cinematicPoints == null ? null : cinematicPoints.resolve(event.order(), point.cinematicObject(), point.cinematicSocket());
        net.minecraft.world.entity.Entity entity = source.caster() ? caster(event) : anchor(event);
        if (entity == null) return null;
        // 0.13.0: rig anchors (visual pose: capture, carried capture, provider, static, eyes).
        if (source.socket()) return socketPoint(entity, point, partial);
        if (source.aim()) {
            long key = ((long) entity.getId() << 32) ^ Double.doubleToLongBits(point.reach());
            Vec3 cached = aims.get(key);
            if (cached != null) return cached;
            Vec3 eye = entity.getEyePosition(partial);
            Vec3 end = eye.add(entity.getViewVector(partial).scale(point.reach()));
            var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, end,
                net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, entity));
            Vec3 at = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : hit.getLocation();
            aims.put(key, at);
            return at;
        }
        Vec3 base = source.eye() ? entity.getEyePosition(partial) : entity.getPosition(partial);
        return base.add(point.x(), point.y(), point.z());
    }

    /** 0.13.0: a socket point, or the first block hit ahead of the anchor for {@code ANCHOR_SOCKET_AIM}. */
    private Vec3 socketPoint(net.minecraft.world.entity.Entity entity, dev.calamidade_awakening.api.v1.Point point, float partial) {
        var pose = dev.calamidade_awakening.client.boss.AnchorCache.resolve(entity, point.socket(), partial);
        if (point.source() == dev.calamidade_awakening.api.v1.Point.Source.ANCHOR_SOCKET) return pose.at(point.x(), point.y(), point.z());
        Vec3 from = pose.position();
        Vec3 end = from.add(pose.forward().scale(point.reach()));
        var hit = level.clip(new net.minecraft.world.level.ClipContext(from, end,
            net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, entity));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : hit.getLocation();
    }

    private net.minecraft.world.entity.Entity anchor(StageEvent event) {
        if (event.entityId() < 0 || level == null) return null;
        var entity = level.getEntity(event.entityId());
        return entity == null || entity.isRemoved() || !entity.getUUID().equals(event.anchorUuid()) ? null : entity;
    }

    private net.minecraft.world.entity.Entity caster(StageEvent event) {
        if (level == null || event.caster() == null
            || (event.caster().getMostSignificantBits() == 0 && event.caster().getLeastSignificantBits() == 0)) return null;
        var player = level.getPlayerByUUID(event.caster());
        return player == null || player.isRemoved() ? null : player;
    }

    /** 0.22.0: the live caster ({@code caster}) or anchor entity of an instance, for actor shots; null when gone. */
    net.minecraft.world.entity.Entity actor(StageEvent event, boolean caster) {
        return caster ? caster(event) : anchor(event);
    }

    public boolean accept(StageEvent event, ClientLevel current) {
        updateLevel(current);
        VisualKind kind = VisualKind.byId(event.visual());
        if (current == null || kind == null || !current.dimension().location().equals(event.dimension())
            || !finite(event.center()) || active.containsKey(event.order()) || awaiting.contains(event.order())
            || active.size() >= MAX_LIVE) return false;
        long age = current.getGameTime() - event.tick();
        // A sustained instance may be older than its duration while it loops; the server ends it explicitly.
        if ((!kind.sustained() && age >= kind.duration) || age < -40) return false;
        active.put(event.order(), event);
        var definition = kind.definition();
        Vec3 at = center(event, 1);
        if (definition != null && definition.sound() != null && at != null && age >= 0 && age <= 2) {
            current.playLocalSound(at.x, at.y, at.z, net.minecraft.sounds.SoundEvent.createVariableRangeEvent(definition.sound()),
                net.minecraft.sounds.SoundSource.PLAYERS, 1f, 1f, false);
        }
        return true;
    }

    public void tick(ClientLevel current) {
        updateLevel(current);
        if (current == null) return;
        long now = current.getGameTime();
        for (StageEvent event : active.values()) {
            var definition = VisualKind.byId(event.visual()).definition();
            long local = (long) localAge(event, now - event.tick());
            if (definition != null && definition.particle() != null && now > previousTick
                && now >= event.tick() && local % 4 == 0 && local < definition.ticks()) {
                Vec3 at = center(event, 1);
                var type = net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE.get(definition.particle());
                if (at != null && type instanceof net.minecraft.core.particles.SimpleParticleType particle)
                    current.addParticle(particle, at.x, at.y, at.z, 0, .035, 0);
            }
            if (event.visual() != VisualKind.NEXUS.id) continue;
            for (int i = 0; i < CORE_TICKS.length; i++) {
                long cue = event.tick() + CORE_TICKS[i];
                if (previousTick >= cue || now < cue || now - cue > 2) continue;
                Vec3 p = event.center();
                var soundId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    dev.calamidade_awakening.CalamidadeAwakening.ID, CORE_SOUNDS[i]);
                current.playLocalSound(p.x, p.y, p.z, net.minecraft.sounds.SoundEvent.createVariableRangeEvent(soundId),
                    net.minecraft.sounds.SoundSource.PLAYERS, 2f, 1f, false);
            }
        }
        previousTick = now;
        active.values().removeIf(e -> {
            if (!expired(e, current.getGameTime() - e.tick())) return false;
            awaiting.add(e.order());
            released.remove(e.order());
            return true;
        });
    }

    public Plan frame(Vec3 camera, Vec3 look, float partial, FrameLimits limits) {
        return frame(camera, look, partial, limits, false);
    }

    /**
     * Selection of one frame. {@code decouple} (0.15.0, fase 4, coverage first): instances left out by the effect cap,
     * or whose own frustum box is off screen, still hand their lights to the lights pass ({@link Plan#lit}), which has
     * its own cap, priority, culling per light and screen tiles. Without it the light lane is the drawn instances
     * (fase 3). Nothing else of a light-only instance is drawn: no addon pass, beam, mesh, volume or card shader.
     */
    public Plan frame(Vec3 camera, Vec3 look, float partial, FrameLimits limits, boolean decouple) {
        if (level == null || active.isEmpty()) return new Plan(List.of(), List.of(), limits, 0);
        List<FrameBudget.Candidate<Sample>> candidates = new ArrayList<>(active.size());
        List<FrameBudget.Candidate<Sample>> offscreen = new ArrayList<>();
        double now = level.getGameTime() + partial;
        Frustum frustum = Minecraft.getInstance().levelRenderer.getFrustum();
        int declared = 0, declaredExcluded = 0, excluded = 0;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            int lightCount = kind.lights().size();
            declared += lightCount;
            double age = now - effect.tick();
            double local = localAge(effect, age);
            double p = Math.clamp(local / kind.duration, 0, 1);
            double alpha = FrameBudget.envelope(local, kind.duration);
            if (kind.definition() != null && kind.definition().impact() != null)
                alpha = Math.max(alpha, kind.definition().impact().weight(local));
            Vec3 origin = center(effect, partial);
            if (origin == null) {
                excluded++;
                declaredExcluded += lightCount;
                continue;
            }
            Vec3 relative = origin.subtract(camera);
            double distance = relative.length();
            boolean visible = isVisible(frustum, origin, kind.radius);
            if (!visible && (!decouple || lightCount == 0)) continue;
            float seed = (effect.seed() & 0xFFFFL) / 65535f;
            Sample mark = new Sample(effect, kind, relative, (float) p, (float) alpha, seed, distance, age, local,
                basis(effect, partial));
            var candidate = new FrameBudget.Candidate<>(mark, distance, alpha, effect.order(), kind.range, kind.hero());
            (visible ? candidates : offscreen).add(candidate);
        }
        // 0.9.0: HERO instances first (nearest 2), never cut by the effect limit; NORMAL ones fill the rest.
        List<Sample> selected = FrameBudget.select(candidates, limits.effects(), limits.heroes());
        // The engine field shader has 4 mark slots (AwakeningMark0..3), whatever the pass budget of the profile.
        List<Sample> volumes = selected.stream().filter(sample -> sample.kind().volume != VisualKind.Volume.NONE)
            .limit(Math.min(limits.marks(), MAX_VOLUMES)).toList();
        int eligible = (int) candidates.stream().filter(FrameBudget.Candidate::eligible).count();
        int declaredDrawn = 0;
        for (Sample s : selected) declaredDrawn += s.kind().lights().size();
        List<Sample> lit = selected;
        int lightOnly = 0, declaredLightOnly = 0;
        if (decouple) {
            // Light lane: the drawn instances first (their order), then every other eligible instance with lights,
            // HERO first, then by weight, ties by order (stable across frames).
            java.util.Set<Long> drawn = new java.util.HashSet<>();
            for (Sample s : selected) drawn.add(s.event().order());
            List<FrameBudget.Candidate<Sample>> rest = new ArrayList<>();
            for (var list : List.of(candidates, offscreen)) for (var c : list)
                if (!drawn.contains(c.value().event().order()) && !c.value().kind().lights().isEmpty() && c.eligible()) rest.add(c);
            rest.sort(java.util.Comparator.<FrameBudget.Candidate<Sample>, Boolean>comparing(c -> !c.hero())
                .thenComparing(java.util.Comparator.comparingDouble(FrameBudget.Candidate<Sample>::weight).reversed())
                .thenComparingLong(FrameBudget.Candidate::order));
            if (!rest.isEmpty()) {
                lit = new ArrayList<>(selected.size() + rest.size());
                lit.addAll(selected);
                for (var c : rest) {
                    lit.add(c.value());
                    declaredLightOnly += c.value().kind().lights().size();
                }
                lightOnly = rest.size();
            }
        }
        int outOfRange = 0, declaredOut = 0;
        for (var list : List.of(candidates, offscreen)) for (var c : list) if (!c.eligible()) {
            outOfRange++;
            declaredOut += c.value().kind().lights().size();
        }
        var coverage = new Coverage(active.size(), eligible, selected.size(), lightOnly, excluded + outOfRange, declared,
            declaredDrawn, declaredLightOnly, declaredExcluded + declaredOut);
        return new Plan(selected, volumes, limits, eligible, lit, coverage);
    }

    /**
     * Atmosphere of every active instance that has one (0.8.0), resolved at the local age. Not limited by the
     * frustum or the frame budget: turning away from the effect keeps its sky. The weight is the opacity envelope
     * times a fade over the last quarter of the effect's range.
     */
    public List<dev.calamidade_awakening.api.v1.Atmosphere.State> atmospheres(Vec3 camera, float partial) {
        if (level == null || active.isEmpty()) return List.of();
        List<dev.calamidade_awakening.api.v1.Atmosphere.State> states = new ArrayList<>(2);
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            var atmosphere = kind.atmosphere();
            if (atmosphere == null) continue;
            double age = now - effect.tick();
            Vec3 origin = age < 0 ? null : center(effect, partial);
            if (origin == null) continue;
            double local = localAge(effect, age);
            float weight = (float) FrameBudget.envelope(local, kind.duration)
                * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
            states.add(atmosphere.sample(kind.clock().at(local), weight));
        }
        return states;
    }

    /**
     * Sky layers of every active instance that has them (0.12.0), resolved at the local age: candidates for the sky pass,
     * not limited by the frustum or the effect budget. The instance weight is the opacity envelope times a fade over the
     * last quarter of the effect's range, as for the atmosphere; {@code timeOfDay} places layers on the sun and moon.
     */
    List<dev.calamidade_awakening.api.SkyMath.Candidate<SkyFrame.Resolved>> skies(Vec3 camera, float partial, double timeOfDay) {
        if (level == null || active.isEmpty()) return List.of();
        List<dev.calamidade_awakening.api.SkyMath.Candidate<SkyFrame.Resolved>> out = new ArrayList<>(2);
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            var layers = kind.sky();
            if (layers.isEmpty()) continue;
            double age = now - effect.tick();
            Vec3 origin = age < 0 ? null : center(effect, partial);
            if (origin == null) continue;
            double local = localAge(effect, age);
            float weight = (float) FrameBudget.envelope(local, kind.duration)
                * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
            if (!(weight > 0)) continue;
            var sampler = kind.clock().at(local);
            Basis basis = basis(effect, partial);
            float seed = (effect.seed() & 0xFFFFL) / 65535f;
            for (var layer : layers) {
                var state = layer.sample(sampler, weight);
                if (!state.visible()) continue;
                var anchor = anchorDirection(layer, camera, origin, basis, timeOfDay);
                if (anchor == null) continue;
                out.add(new dev.calamidade_awakening.api.SkyMath.Candidate<>(new SkyFrame.Resolved(layer, state,
                    state.direction(anchor), seed, effect.seed(), age, effect.order(), kind.hero()), kind.hero(),
                    state.weight(), effect.order()));
            }
        }
        return out;
    }

    /**
     * Celestial overrides of every active instance that has them (0.16.1), weighted like the sky layers (opacity
     * envelope times the range fade), appended to {@code out}; nothing is allocated without overrides.
     */
    void celestials(Vec3 camera, float partial,
                    List<dev.calamidade_awakening.api.CelestialMath.Candidate<CelestialFrame.Source>> out) {
        if (level == null || active.isEmpty()) return;
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            var overrides = kind.celestial();
            if (overrides.isEmpty()) continue;
            double age = now - effect.tick();
            Vec3 origin = age < 0 ? null : center(effect, partial);
            if (origin == null) continue;
            double local = localAge(effect, age);
            float weight = (float) FrameBudget.envelope(local, kind.duration)
                * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
            if (!(weight > 0)) continue;
            var sampler = kind.clock().at(local);
            int rank = kind.hero() ? dev.calamidade_awakening.api.CelestialMath.RANK_HERO : dev.calamidade_awakening.api.CelestialMath.RANK_EFFECT;
            for (var c : overrides) {
                var state = c.sample(sampler, weight);
                if (!(state.weight() > 0)) continue;
                out.add(new dev.calamidade_awakening.api.CelestialMath.Candidate<>(new CelestialFrame.Source(c, state,
                    c.emission() == null ? null : c.emission().sample(sampler), age / 20.0,
                    c.solid() == null ? null : c.solid().sample(sampler)), c.mode(), state.weight(),
                    c.priority(), rank, effect.order()));
            }
        }
    }

    /**
     * Custom backgrounds of every active instance that has one (0.14.0), weighted like the sky layers (opacity
     * envelope times the range fade), with the instance's real age in seconds for the spin.
     */
    List<dev.calamidade_awakening.api.BackdropMath.Candidate<BackdropFrame.Source>> backdrops(Vec3 camera, float partial) {
        if (level == null || active.isEmpty()) return List.of();
        List<dev.calamidade_awakening.api.BackdropMath.Candidate<BackdropFrame.Source>> out = new ArrayList<>(1);
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            var backdrop = kind.backdrop();
            if (backdrop == null) continue;
            double age = now - effect.tick();
            Vec3 origin = age < 0 ? null : center(effect, partial);
            if (origin == null) continue;
            double local = localAge(effect, age);
            float weight = (float) FrameBudget.envelope(local, kind.duration)
                * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
            if (!(weight > 0)) continue;
            var sampler = kind.clock().at(local);
            var state = backdrop.sample(sampler, 1f);
            out.add(new dev.calamidade_awakening.api.BackdropMath.Candidate<>(new BackdropFrame.Source(backdrop, state, age / 20.0),
                kind.hero(), weight, state.opacity(), effect.order(), 0));
        }
        return out;
    }

    /**
     * Star fields and nebulae of every active instance that has them (0.14.0, phase 3), weighted like the backgrounds
     * (opacity envelope times the range fade), with the instance's real age in seconds for the spin and the twinkle.
     */
    List<dev.calamidade_awakening.api.SkyObjectsMath.Candidate<SkyObjectsFrame.Source>> skyObjects(Vec3 camera, float partial) {
        if (level == null || active.isEmpty()) return List.of();
        List<dev.calamidade_awakening.api.SkyObjectsMath.Candidate<SkyObjectsFrame.Source>> out = new ArrayList<>(2);
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            if (!kind.hasSkyObjects()) continue;
            double age = now - effect.tick();
            Vec3 origin = age < 0 ? null : center(effect, partial);
            if (origin == null) continue;
            double local = localAge(effect, age);
            float weight = (float) FrameBudget.envelope(local, kind.duration)
                * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
            if (!(weight > 0)) continue;
            var sampler = kind.clock().at(local);
            for (var field : kind.stars()) {
                var state = field.sample(sampler, 1f);
                out.add(new dev.calamidade_awakening.api.SkyObjectsMath.Candidate<>(new SkyObjectsFrame.Source(field,
                    state.brightness(), state.rotation(), state.spin(), age / 20.0), kind.hero(), weight, state.opacity(),
                    effect.order(), dev.calamidade_awakening.api.SkyObjectsMath.RANK_EFFECT, field.order()));
            }
            for (var nebula : kind.nebulae()) {
                var state = nebula.sample(sampler, 1f);
                out.add(new dev.calamidade_awakening.api.SkyObjectsMath.Candidate<>(new SkyObjectsFrame.Source(nebula,
                    state.brightness(), state.rotation(), state.spin(), age / 20.0), kind.hero(), weight, state.opacity(),
                    effect.order(), dev.calamidade_awakening.api.SkyObjectsMath.RANK_EFFECT, nebula.order()));
            }
            // 0.14.0 (phase 4): images and impostors, on the instance clock.
            if (!kind.images().isEmpty() || !kind.impostors().isEmpty())
                SkyObjectsFrame.sprites(out, kind.images(), kind.impostors(), sampler, kind.clock().at(local + 1), kind.hero(), weight,
                    effect.order(), dev.calamidade_awakening.api.SkyObjectsMath.RANK_EFFECT, age / 20.0);
            // 0.17.0: Blockbench models, on the instance clock.
            if (!kind.models().isEmpty())
                SkyObjectsFrame.models(out, kind.models(), sampler, kind.clock().at(local + 1), kind.hero(), weight,
                    effect.order(), dev.calamidade_awakening.api.SkyObjectsMath.RANK_EFFECT, age / 20.0);
        }
        return out;
    }

    /**
     * 0.17.1: one instance with a synthetic cinematic scene: its event, kind, interpolated center, local age (ticks,
     * partial included, the timeline's clock), real age (ticks) and weight (opacity envelope times the range fade).
     */
    record Cine(StageEvent event, VisualKind kind, Vec3 center, double local, double age, float weight) {}

    /** 0.17.1: every active instance whose effect has a cinematic scene (empty, without allocation, when none does). */
    List<Cine> cinematics(Vec3 camera, float partial) {
        if (level == null || active.isEmpty()) return List.of();
        List<Cine> out = null;
        double now = level.getGameTime() + partial;
        for (StageEvent effect : active.values()) {
            VisualKind kind = VisualKind.byId(effect.visual());
            if (kind.cinematic() == null) continue;
            Cine c = cine(effect, kind, camera, now, partial);
            if (c == null) continue;
            if (out == null) out = new ArrayList<>(2);
            out.add(c);
        }
        return out == null ? List.of() : out;
    }

    /** 0.17.1: the cinematic state of one instance, or null (no scene, not started, ended). */
    Cine cinematic(long order, Vec3 camera, float partial) {
        StageEvent effect = active.get(order);
        if (effect == null || level == null) return null;
        VisualKind kind = VisualKind.byId(effect.visual());
        return kind.cinematic() == null ? null : cine(effect, kind, camera, level.getGameTime() + partial, partial);
    }

    private Cine cine(StageEvent effect, VisualKind kind, Vec3 camera, double now, float partial) {
        double age = now - effect.tick();
        Vec3 origin = age < 0 ? null : center(effect, partial);
        if (origin == null) return null;
        double local = localAge(effect, age);
        float weight = (float) FrameBudget.envelope(local, kind.duration)
            * dev.calamidade_awakening.api.AtmosphereMath.rangeFade(origin.distanceTo(camera), kind.range);
        if (!(weight > 0)) return null;
        return new Cine(effect, kind, origin, local, age, weight);
    }

    /** Anchor direction of a sky layer from the camera, or null when its point coincides with the camera. */
    static dev.calamidade_awakening.api.v1.Sky.Direction anchorDirection(dev.calamidade_awakening.api.v1.Sky layer,
            Vec3 camera, Vec3 center, Basis basis, double timeOfDay) {
        return switch (layer.anchor()) {
            case DIRECTION -> dev.calamidade_awakening.api.v1.Sky.Direction.of(layer.anchorX(), layer.anchorY());
            // 0.16.1: on a replaced body, the replacement's direction (custom orbit or fixed spot).
            case SUN -> CelestialFrame.anchor(false, timeOfDay);
            case MOON -> CelestialFrame.anchor(true, timeOfDay);
            case WORLD -> toward(camera, new Vec3(layer.anchorX(), layer.anchorY(), layer.anchorZ()));
            case CENTER -> toward(camera, center.add(turn(basis, layer.anchorX(), layer.anchorY(), layer.anchorZ())));
        };
    }

    private static dev.calamidade_awakening.api.v1.Sky.Direction toward(Vec3 camera, Vec3 point) {
        Vec3 d = point.subtract(camera);
        return d.lengthSqr() < 1e-6 ? null : new dev.calamidade_awakening.api.v1.Sky.Direction(d.x, d.y, d.z);
    }

    static boolean isVisible(Frustum frustum, Vec3 center, double radius) {
        if (frustum == null) return true;
        double extent = Math.max(2.5, radius * 2.5);
        return frustum.isVisible(new AABB(center.x - extent, center.y - extent, center.z - extent,
            center.x + extent, center.y + extent, center.z + extent));
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
