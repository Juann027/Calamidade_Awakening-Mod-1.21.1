package dev.calamidade_awakening.api.v1;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable temporary surface effect (0.16.7 Experimental): a decal projected onto whatever the camera sees inside an
 * oriented box — ground, walls, ceilings, crater walls, uneven terrain — without changing a single block. Scorch marks,
 * glowing cracks, ritual circles, frost, weapon slash marks, contamination, expanding shock rings, heated crater edges
 * or an addon's own transparent texture. Attach them with {@link Effects#decals}. Pure Java, no Minecraft types.
 *
 * <p><b>Three independent layers.</b> Physical destruction is {@link TerrainEdit#carve}; permanent material change is an
 * explicit {@link TerrainPalette}; a decal is the third layer, purely visual and temporary. A decal never writes a block,
 * never creates a light source on its own (pair it with {@link Light} through the same timeline track when the surface
 * should light its surroundings) and never sends a packet: every client resolves it from the synchronized instance.
 *
 * <p><b>Projection.</b> The decal is a box: {@code width × length} on its surface plane and {@code ±depth} along its
 * normal. Each pixel of the scene whose depth-reconstructed world position falls inside the box receives the decal, in
 * the box's own world-space coordinates (no camera-dependent stretching, no z-fighting: nothing is drawn as geometry).
 * Only the nearest visible surface is touched, so it never shows through opaque foreground geometry. The
 * {@link Builder#normalFilter normal filter} rejects surfaces that face away from the decal's normal (a ground decal does
 * not climb a cliff face) and fades the grazing ones instead of stretching the image over them.
 *
 * <p><b>Rendering and cost.</b> All decals of the frame are drawn in the engine's existing terrain surface pass (the same
 * full-screen pass that draws terrain heat, shared depth reconstruction and normals): there is never a full-screen pass
 * per decal, and with no decal (and no terrain heat) the pass is not queued at all. Each decal is culled by its bounding
 * sphere against the camera and its distance; inside the pass each pixel tests only boxes that contain it and stops after
 * the profile's overlap cap. Textures share the light-cookie atlas (one upload per PNG, mipmapped, evicted when idle);
 * procedural patterns and {@link EnergyMaterial materials} use the engine's shared GLSL. Caps per frame:
 * {@code 16 / 32 / 48 / 64} decals and {@code 3 / 4 / 6 / 8} overlapping decals per pixel (LOW / BALANCED / HIGH /
 * ULTRA), HERO effects first, then higher {@link Light.Priority priorities}, then the nearest. LOW and BALANCED keep
 * silhouettes, colors and timing and simplify optional detail (noise octaves, material layers).
 *
 * <p><b>Lifetime.</b> A decal has its own clock that starts at the instance start or at a timeline
 * {@link Builder#startAt marker}: {@link Builder#fade fade in}, a {@link Builder#lifetime lifetime} (or sustained while the
 * instance lives), a {@link Builder#fade fade out} and an independent {@link Builder#cooling cooling} of its glow. With
 * {@link Builder#persist persist} the decal outlives its effect: when the instance ends naturally, the client detaches
 * the decal (frozen where it was, its tracks frozen at their last values) and lets it finish its own envelope, without
 * keeping the effect instance alive. Detached decals are bounded ({@value #MAX_DETACHED} per client), dropped when their
 * chunk unloads, on dimension change and disconnect; stopping an instance cancels its decals unless
 * {@link Builder#keepOnCancel()}.
 *
 * <p><b>Receivers.</b> By default a decal is {@link Receivers#SURFACE_LOCKED surface-locked}: when it activates, the
 * client records which block surfaces inside its box receive it (a bounded cell mask, see {@link Receivers}); mobs,
 * players, dropped items and blocks placed later never receive the pattern, they occlude it, and removing them reveals
 * it again. A receiving block that is broken or replaced by another block loses its part of the decal for good;
 * {@link Builder#acquireExposed()} lets surfaces exposed by destruction join while the instance lives (progressive
 * terrain fronts). {@link Receivers#PROJECTED} keeps a dynamic projector instead (magic projectors, light-like marks),
 * with entity reception chosen by {@link Builder#receiveEntities}.
 *
 * <p><b>Limitations.</b> Decals land on what the depth buffer holds when the engine's passes run: translucent blocks
 * and water may or may not receive them depending on whether that layer wrote depth (with Fabulous graphics they do
 * not), and shaderpacks that replace the world pipeline may skip the engine's post passes entirely.
 *
 * <pre>{@code
 * // A scorch mark left by an impact: appears at the impact, glows, cools in 8 s, stays 40 s after the effect ends.
 * Effects.decals(ID, Decal.ground(Point.center(), 6).pattern(Decal.Pattern.SCORCH).color(0xff120c08).alpha(.85f)
 *     .glow(0xffff7020, 2.5f).cooling(160, 0xff6a1004).startAt("impact").fade(4, 120).persist(800).build());
 * }</pre>
 */
public final class Decal {
    /** Most decals per effect ({@link Effects#decals}). */
    public static final int MAX_PER_EFFECT = 8;
    /** Largest half-width or half-length of a decal, blocks. */
    public static final float MAX_SIZE = 64f;
    /** Largest projection depth (half-depth along the normal), blocks. */
    public static final float MAX_DEPTH = 24f;
    /** Largest glow intensity (linear light multiplier). */
    public static final float MAX_INTENSITY = 8f;
    /** Longest lifetime, persistence, fade or cooling, ticks (5 minutes). */
    public static final int MAX_LIFETIME = 6000;
    /** Most frames of a vertical sprite sheet. */
    public static final int MAX_FRAMES = 64;
    /** Most color stops of a color ramp. */
    public static final int MAX_STOPS = 8;
    /** Largest track offset, blocks per axis. */
    public static final float MAX_TRACK_OFFSET = 256f;
    /** Most detached (persisting) decals one client keeps at once; the oldest least important go first. */
    public static final int MAX_DETACHED = 96;

    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[a-z0-9_]{1,64}");

    /** How the decal is placed. */
    public enum Kind {
        /** Centered on one point, oriented in the instance frame (ground by default). */
        AT,
        /** Stretched from one point to another on the surface plane (slash marks, trench scars, beam scorches). */
        SPAN
    }

    /** Surface pattern. Every pattern is procedural except {@link #TEXTURE}; all of them use the decal's colors. */
    public enum Pattern {
        /** A plain soft shape (rectangle or, with {@link Builder#round}, an ellipse): stains, shadows, wet marks. */
        SOLID,
        /** A burn: dark irregular center, ragged noisy edge, ember speckles where it glows. */
        SCORCH,
        /** Fissures radiating from the center plus a cellular network; the glow sits inside the cracks. */
        CRACKS,
        /** A ritual circle: concentric rings, a ring of glyph cells and inner spokes; turns with spin. */
        RUNES,
        /** Frost: crystalline branching veins over a pale fbm sheet, densest at the center. */
        FROST,
        /** A weapon slash: a long tapered gash along the length with a hot core line. */
        SLASH,
        /** An expanding shock ring: a band at the edge of the shape (pair with the SIZE track). */
        RING,
        /** Energy contamination: cellular blotches that creep and pulse. */
        CONTAMINATION,
        /** The addon texture alone (premultiplied alpha is respected): {@link Builder#texture}. */
        TEXTURE
    }

    /** How the decal composes with the surface under it. */
    public enum Blend {
        /** Covers the surface with its color by its opacity (stains, paint, frost sheet). */
        ALPHA,
        /** Darkens: multiplies the surface by its color (soot, scorch, shadows). Glow is still added. */
        MULTIPLY,
        /** Adds its color as light (energy residue, luminous runes). */
        ADDITIVE
    }

    /**
     * Which surfaces receive the decal (0.16.7 receiver fix).
     *
     * <p>{@link #SURFACE_LOCKED} (default): bound to the block surfaces that existed when the decal activated. At
     * activation the client scans the cells of the decal's box once (bounded, budgeted per frame) and keeps a bit mask
     * of receiving cells and of the open cells they faced; the surface pass draws a pixel only when its surface belongs
     * to a receiving cell and faces a cell that was open. Block changes inside the box (client block updates, no world
     * scan) invalidate a receiving cell that is broken or replaced by another block. Entities and later blocks occupy
     * cells that were open, so they occlude the decal without receiving it.
     *
     * <p>{@link #PROJECTED}: a dynamic projector (the behaviour of every decal before this fix): whatever surface is inside the box when the pixel is drawn
     * receives the decal, including blocks placed later; entities too unless {@link Builder#receiveEntities
     * receiveEntities(false)}, which limits it to cells currently holding a block.
     */
    public enum Receivers {
        /** Bound to the original receiving block surfaces (default). */
        SURFACE_LOCKED,
        /** A dynamic projector onto whatever is inside the box (explicit opt-in). */
        PROJECTED
    }

    /** How {@link Param#REVEAL} uncovers the decal. */
    public enum Reveal {
        /** From the center outward (frost spreading, a burn growing). */
        RADIAL,
        /** Along the length from its start (a slash being drawn, a scar following a beam). */
        LINEAR,
        /** Around the center (a ritual circle being traced). */
        ANGULAR
    }

    /** Parameters that can come from a timeline track ({@link Builder#track}), clamped to their range. */
    public enum Param {
        /** Size multiplier of width and length, 0..64 (an expanding ring or spreading frost). */
        SIZE(0, 64),
        /** Opacity multiplier, 0..1. */
        ALPHA(0, 1),
        /** Glow intensity multiplier, 0..{@value Decal#MAX_INTENSITY}. */
        INTENSITY(0, MAX_INTENSITY),
        /** Rotation on the surface plane, degrees, added to roll and spin, -36000..36000. */
        ROTATION(-36000, 36000),
        /** Revealed fraction 0..1 (see {@link Reveal}). */
        REVEAL(0, 1),
        /** Offset added to the anchor, instance frame x (left), blocks. */
        X(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Offset added to the anchor, y (up), blocks. */
        Y(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Offset added to the anchor, z (forward), blocks. */
        Z(-MAX_TRACK_OFFSET, MAX_TRACK_OFFSET),
        /** Position along the {@link Builder#colorRamp color ramp} tinting the decal color, 0..1. */
        COLOR(0, 1),
        /** Extra multiplier of the weight, 0..1. */
        WEIGHT(0, 1),
        /** Texture or pattern U offset (the scroll is added to it), -10000..10000. */
        U_OFFSET(-10000, 10000),
        /** Texture or pattern V offset (the scroll is added to it), -10000..10000. */
        V_OFFSET(-10000, 10000);

        /** Range of the parameter. */
        public final float min, max;
        Param(float min, float max) { this.min = min; this.max = max; }
        /** The value clamped to the range (NaN becomes the lowest valid value). */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * Animated values of one frame (from the instance timeline; frozen at their last values once detached).
     *
     * @param weight    0..1 (phase × WEIGHT track)
     * @param size      size multiplier
     * @param alpha     opacity multiplier (base opacity included)
     * @param intensity glow multiplier (base glow intensity included)
     * @param rotation  degrees on the surface plane (roll + spin × time + ROTATION)
     * @param reveal    revealed fraction 0..1
     * @param x         offset x (instance frame), blocks
     * @param y         offset y, blocks
     * @param z         offset z, blocks
     * @param uOffset   U offset (scroll included)
     * @param vOffset   V offset (scroll included)
     * @param tint      ARGB tint from the color ramp (white without one)
     * @param frame     sprite-sheet frame (fractional)
     */
    public record State(float weight, float size, float alpha, float intensity, float rotation, float reveal,
                        float x, float y, float z, float uOffset, float vOffset, int tint, float frame) {
        /** True when the decal can show anything (its own life envelope is applied separately). */
        public boolean visible() { return weight > 1e-3f && alpha > 1e-3f && size > 0 && reveal > 1e-3f; }
    }

    private final Kind kind;
    private final Point from, to;
    private final float width, length, depth, normalFilter, softness, alpha, intensity, yaw, pitch, roll, spin,
        patternScale, detail, uScale, vScale, uScroll, vScroll, fps, revealGlow, fadeNear, fadeFar;
    private final int frames, color, glow, coolColor, startTick, lifetime, fadeIn, fadeOut, cooling, persist;
    private final int[] ramp;
    private final boolean round, pixelated, keepOnCancel, receiveEntities, acquireExposed;
    private final Receivers receivers;
    private final Pattern pattern;
    private final Blend blend;
    private final Reveal reveal;
    private final String texture, startMarker, weightPhase;
    private final EnergyMaterial material;
    private final Emission emission;
    private final Light.Priority priority;
    private final Map<Param, String> tracks;

    private Decal(Builder b) {
        kind = b.kind; from = b.from; to = b.to; width = b.width; length = b.length; depth = b.depth;
        normalFilter = b.normalFilter; softness = b.softness; alpha = b.alpha; intensity = b.intensity; yaw = b.yaw;
        pitch = b.pitch; roll = b.roll; spin = b.spin; patternScale = b.patternScale; detail = b.detail;
        uScale = b.uScale; vScale = b.vScale; uScroll = b.uScroll; vScroll = b.vScroll; fps = b.fps;
        revealGlow = b.revealGlow; fadeNear = b.fadeNear; fadeFar = b.fadeFar; frames = b.frames; color = b.color;
        glow = b.glow; coolColor = b.coolColor; startTick = b.startTick; lifetime = b.lifetime; fadeIn = b.fadeIn;
        fadeOut = b.fadeOut; cooling = b.cooling; persist = b.persist; ramp = b.ramp; round = b.round;
        pixelated = b.pixelated; keepOnCancel = b.keepOnCancel; pattern = b.pattern; blend = b.blend; reveal = b.reveal;
        texture = b.texture; startMarker = b.startMarker; weightPhase = b.weightPhase; material = b.material;
        emission = b.emission; priority = b.priority; tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
        receivers = b.receivers; acquireExposed = b.acquireExposed;
        receiveEntities = b.receiveEntities != null ? b.receiveEntities : b.receivers == Receivers.PROJECTED;
    }

    /**
     * A round decal of {@code radius} blocks lying on the ground at {@code at} (normal = the instance's up), projected
     * 2 blocks up and down. Scorches, craters' edges, ritual circles, frost, shock rings.
     */
    public static Builder ground(Point at, float radius) {
        return new Builder(Kind.AT, at, null).size(radius, radius).round(true);
    }

    /**
     * A {@code width × height} decal standing in front of the instance, its normal facing back toward the instance
     * origin (yaw 180, pitch 0): projected onto a wall ahead. Slash marks on walls, glyphs, impact splats.
     */
    public static Builder wall(Point at, float width, float height) {
        return new Builder(Kind.AT, at, null).size(width * .5f, height * .5f).orientation(180, 0);
    }

    /** A round decal of {@code radius} blocks on a ceiling (normal pointing down, pitch -90). */
    public static Builder ceiling(Point at, float radius) {
        return new Builder(Kind.AT, at, null).size(radius, radius).round(true).orientation(0, -90);
    }

    /**
     * A rectangular decal of {@code width × length} blocks centered at {@code at}, lying flat by default; turn it with
     * {@link Builder#orientation}.
     */
    public static Builder at(Point at, float width, float length) {
        return new Builder(Kind.AT, at, null).size(width * .5f, length * .5f);
    }

    /**
     * A decal stretched on the ground from {@code from} to {@code to} (its length follows the segment, measured on the
     * surface plane), {@code width} blocks across: slash marks, scars along a beam, a trench's scorched lips. Both points
     * are resolved every frame (rig sockets and terrain fronts follow).
     */
    public static Builder span(Point from, Point to, float width) {
        Builder b = new Builder(Kind.SPAN, from, Objects.requireNonNull(to, "to"));
        b.width = range("width", width, .01f, MAX_SIZE * 2) * .5f;
        b.length = 1;
        return b;
    }

    /** Kind. */
    public Kind kind() { return kind; }
    /** Anchor (AT) or first point (SPAN). */
    public Point from() { return from; }
    /** Second point (SPAN), or null. */
    public Point to() { return to; }
    /** Half-width on the surface plane, blocks. */
    public float width() { return width; }
    /** Half-length on the surface plane, blocks (SPAN: the half-length is the segment's). */
    public float length() { return length; }
    /** Projection half-depth along the normal, blocks. */
    public float depth() { return depth; }
    /** Normal filter: smallest cosine between a surface normal and the decal normal that still receives it, 0..1. */
    public float normalFilter() { return normalFilter; }
    /** Edge softness 0..1. */
    public float softness() { return softness; }
    /** Base opacity 0..1. */
    public float alpha() { return alpha; }
    /** Base glow intensity. */
    public float intensity() { return intensity; }
    /** Yaw in the instance frame, degrees. */
    public float yaw() { return yaw; }
    /** Pitch in the instance frame, degrees (90 = ground, 0 = wall facing forward, -90 = ceiling). */
    public float pitch() { return pitch; }
    /** Roll on the surface plane, degrees. */
    public float roll() { return roll; }
    /** Spin on the surface plane, degrees per second. */
    public float spin() { return spin; }
    /** Pattern repetitions across the decal. */
    public float patternScale() { return patternScale; }
    /** Pattern detail / sharpness 0..1. */
    public float detail() { return detail; }
    /** Texture repetitions along U. */
    public float uScale() { return uScale; }
    /** Texture repetitions along V. */
    public float vScale() { return vScale; }
    /** U scroll, repetitions per second. */
    public float uScroll() { return uScroll; }
    /** V scroll, repetitions per second. */
    public float vScroll() { return vScroll; }
    /** Sprite-sheet frames per second. */
    public float fps() { return fps; }
    /** Sprite-sheet frames (1 = one image). */
    public int frames() { return frames; }
    /** Glow added at the reveal front, 0..4. */
    public float revealGlow() { return revealGlow; }
    /** Distance where the decal starts to fade out, blocks (0 = the effect range). */
    public float fadeNear() { return fadeNear; }
    /** Distance where the decal is gone, blocks (0 = the effect range). */
    public float fadeFar() { return fadeFar; }
    /** Surface color (ARGB; alpha multiplies the opacity). */
    public int color() { return color; }
    /** Glow color (ARGB), black without glow. */
    public int glow() { return glow; }
    /** Color the glow cools toward (ARGB). */
    public int coolColor() { return coolColor; }
    /** Color ramp sampled by the COLOR track (empty without one). */
    public int[] colorRamp() { return ramp.clone(); }
    /** True for an elliptic footprint, false for a rectangle. */
    public boolean round() { return round; }
    /** Nearest texel filtering. */
    public boolean pixelated() { return pixelated; }
    /** True when stopping the instance keeps the decal (it then plays its persistence like a natural end). */
    public boolean keepOnCancel() { return keepOnCancel; }
    /** Which surfaces receive the decal (default {@link Receivers#SURFACE_LOCKED}). */
    public Receivers receivers() { return receivers; }
    /** True when entities receive the decal (only a {@link Receivers#PROJECTED} decal can; default true there). */
    public boolean receiveEntities() { return receiveEntities; }
    /** True when surfaces exposed by destruction join the receivers while the instance lives (surface-locked only). */
    public boolean acquireExposed() { return acquireExposed; }
    /** Pattern. */
    public Pattern pattern() { return pattern; }
    /** Blend. */
    public Blend blend() { return blend; }
    /** Reveal mode. */
    public Reveal reveal() { return reveal; }
    /** Texture ({@code namespace:textures/...png}) or null. */
    public String texture() { return texture; }
    /** Marker the decal clock starts at, or null (instance start, or {@link #startTick}). */
    public String startMarker() { return startMarker; }
    /** Instance tick the decal clock starts at, when no marker is given. */
    public int startTick() { return startTick; }
    /** Own lifetime in ticks from its start, 0 = sustained while the instance lives. */
    public int lifetime() { return lifetime; }
    /** Fade-in ticks. */
    public int fadeIn() { return fadeIn; }
    /** Fade-out ticks (at the end of the lifetime, or when the instance ends without persistence). */
    public int fadeOut() { return fadeOut; }
    /** Ticks for the glow to cool from full to nothing, 0 = no cooling. */
    public int cooling() { return cooling; }
    /** Ticks the decal may outlive its instance (fade-out included), 0 = it ends with the instance. */
    public int persist() { return persist; }
    /** Phase that weights the decal, or null. */
    public String weightPhase() { return weightPhase; }
    /** Energy material over the glow, or null. */
    public EnergyMaterial material() { return material; }
    /** Emission the glow comes from, or null. */
    public Emission emission() { return emission; }
    /** Budget priority. */
    public Light.Priority priority() { return priority; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** All track bindings (read-only). */
    public Map<Param, String> tracks() { return tracks; }
    /** True when the decal has any glow (a glow color with intensity, an emission or a material). */
    public boolean glows() { return (glow & 0xffffff) != 0 && intensity > 0 || emission != null; }

    /** Checks the tracks, phase and start marker against the host effect's timeline. */
    public void validate(Timeline timeline) {
        if (emission != null) emission.validate(timeline);
        if (material != null) material.validate(timeline);
        if (tracks.isEmpty() && weightPhase == null && startMarker == null) return;
        if (timeline == null)
            throw new IllegalArgumentException("Decal reads tracks, a phase or a marker: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Decal " + param + " reads unknown track: " + track);
        });
        if (weightPhase != null && !timeline.hasPhase(weightPhase))
            throw new IllegalArgumentException("Decal weight reads unknown phase: " + weightPhase);
        if (startMarker != null && !timeline.hasMarker(startMarker))
            throw new IllegalArgumentException("Decal starts at unknown marker: " + startMarker);
    }

    /** Instance tick (timeline age) at which the decal clock starts. */
    public int start(Timeline timeline) {
        return startMarker != null && timeline != null && timeline.hasMarker(startMarker) ? timeline.tick(startMarker) : startTick;
    }

    /** Samples the animated values at the sampler's time ({@code seconds} = decal age in seconds, for spin and scroll). */
    public State sample(Timeline.Sampler timeline, double seconds) {
        Objects.requireNonNull(timeline, "timeline");
        float weight = weightPhase == null ? 1 : timeline.weight(weightPhase);
        weight *= value(Param.WEIGHT, 1, timeline);
        float rotation = (float) (roll + spin * seconds) + value(Param.ROTATION, 0, timeline);
        int tint = ramp.length == 0 ? 0xffffffff : Light.rampColor(ramp, value(Param.COLOR, 0, timeline));
        float u = (float) (uScroll * seconds) + value(Param.U_OFFSET, 0, timeline);
        float v = (float) (vScroll * seconds) + value(Param.V_OFFSET, 0, timeline);
        float frame = frames <= 1 ? 0 : (float) (fps * seconds);
        return new State(Math.clamp(weight, 0f, 1f), value(Param.SIZE, 1, timeline), value(Param.ALPHA, alpha, timeline),
            value(Param.INTENSITY, intensity, timeline), rotation, value(Param.REVEAL, 1, timeline),
            value(Param.X, 0, timeline), value(Param.Y, 0, timeline), value(Param.Z, 0, timeline), u, v, tint, frame);
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null ? constant : param.clamp(timeline.value(track));
    }

    /** Readable form. */
    @Override public String toString() {
        return "Decal[" + kind + " " + pattern + " " + blend + " " + width + "x" + length + (glows() ? " glowing" : "") + "]";
    }

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private final Kind kind;
        private final Point from, to;
        private float width = 1, length = 1, depth = 2, normalFilter = .35f, softness = .25f, alpha = 1, intensity = 1,
            yaw, pitch = 90, roll, spin, patternScale = 1, detail = .5f, uScale = 1, vScale = 1, uScroll, vScroll, fps,
            revealGlow, fadeNear, fadeFar;
        private int frames = 1, color = 0xff000000, glow = 0xff000000, coolColor = 0xff000000, startTick, lifetime,
            fadeIn = 4, fadeOut = 20, cooling, persist;
        private int[] ramp = {};
        private boolean round, pixelated, keepOnCancel, acquireExposed;
        private Receivers receivers = Receivers.SURFACE_LOCKED;
        private Boolean receiveEntities;
        private Pattern pattern = Pattern.SOLID;
        private Blend blend = Blend.ALPHA;
        private Reveal reveal = Reveal.RADIAL;
        private String texture, startMarker, weightPhase;
        private EnergyMaterial material;
        private Emission emission;
        private Light.Priority priority = Light.Priority.NORMAL;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);

        private Builder(Kind kind, Point from, Point to) {
            this.kind = kind;
            this.from = Objects.requireNonNull(from, "point");
            this.to = to;
        }

        /**
         * Half-width and half-length on the surface plane, 0.01..{@value Decal#MAX_SIZE} blocks each (a SPAN keeps its
         * length from its points: only the width is used).
         */
        public Builder size(float halfWidth, float halfLength) {
            width = range("half-width", halfWidth, .01f, MAX_SIZE);
            length = range("half-length", halfLength, .01f, MAX_SIZE);
            return this;
        }
        /** Projection half-depth along the normal, 0.05..{@value Decal#MAX_DEPTH} blocks (default 2; deep for craters). */
        public Builder depth(float blocks) { depth = range("depth", blocks, .05f, MAX_DEPTH); return this; }
        /**
         * Normal filter 0..1 (default 0.35): the cosine between a surface's normal and the decal normal under which the
         * surface stops receiving the decal (it fades over the 0.15 above). 0.9 keeps only surfaces facing the decal,
         * 0 accepts everything up to perpendicular (rough terrain, crater walls).
         */
        public Builder normalFilter(float minCosine) { normalFilter = range("normal filter", minCosine, 0, 1); return this; }
        /** Edge softness 0 (crisp) .. 1 (fades from the center), default 0.25. */
        public Builder softness(float value) { softness = range("softness", value, 0, 1); return this; }
        /** Elliptic footprint (true; default for ground and ceiling) or rectangle (false). */
        public Builder round(boolean value) { round = value; return this; }
        /**
         * Orientation in the instance frame, degrees: {@code yaw} turns around up, {@code pitch} tilts the normal down
         * from horizontal-forward (90 = ground, facing up, the default; 0 = wall facing forward; -90 = ceiling).
         */
        public Builder orientation(float yaw, float pitch) {
            this.yaw = finite("yaw", yaw);
            this.pitch = range("pitch", pitch, -90, 90);
            return this;
        }
        /** Rotation on the surface plane, degrees. */
        public Builder roll(float degrees) { roll = finite("roll", degrees); return this; }
        /** Continuous rotation on the surface plane, degrees per second, ±7200. */
        public Builder spin(float degreesPerSecond) { spin = range("spin", degreesPerSecond, -7200, 7200); return this; }
        /** Pattern (default SOLID; TEXTURE needs {@link #texture}). */
        public Builder pattern(Pattern value) { pattern = Objects.requireNonNull(value, "pattern"); return this; }
        /**
         * Pattern repetitions across the decal, 0.1..64 (default 1), and its detail or sharpness 0..1 (default 0.5):
         * more cracks, finer frost, thinner glyphs.
         */
        public Builder patternScale(float scale, float detail) {
            patternScale = range("pattern scale", scale, .1f, 64);
            this.detail = range("detail", detail, 0, 1);
            return this;
        }
        /** Surface color (ARGB; alpha multiplies the opacity). Default opaque black. */
        public Builder color(int argb) { color = argb; return this; }
        /** 2..{@value Decal#MAX_STOPS} colors sampled by the {@link Param#COLOR} track as a tint of the surface color. */
        public Builder colorRamp(int... argb) {
            Objects.requireNonNull(argb, "ramp");
            if (argb.length < 2 || argb.length > MAX_STOPS)
                throw new IllegalArgumentException("A color ramp takes 2.." + MAX_STOPS + " stops");
            ramp = Arrays.copyOf(argb, argb.length);
            return this;
        }
        /** Base opacity 0..1 (default 1). */
        public Builder alpha(float value) { alpha = range("alpha", value, 0, 1); return this; }
        /** Blend (default ALPHA). */
        public Builder blend(Blend value) { blend = Objects.requireNonNull(value, "blend"); return this; }
        /**
         * Glow (emitted light on the surface, never a light source): color and intensity
         * 0..{@value Decal#MAX_INTENSITY}. Where it appears depends on the pattern (ember speckles, inside cracks, the
         * rune lines, the slash core, the ring band); a SOLID or TEXTURE decal glows where it covers.
         */
        public Builder glow(int argb, float intensity) {
            glow = argb;
            this.intensity = range("intensity", intensity, 0, MAX_INTENSITY);
            return this;
        }
        /**
         * Glow from an {@link Emission} (0.16.1): its core color and core intensity (tracks included) and its
         * {@link Emission#material() material}; halo, falloffs and bloom do not apply to surfaces.
         */
        public Builder emission(Emission value) { emission = Objects.requireNonNull(value, "emission"); return this; }
        /** Procedural {@link EnergyMaterial} (0.16.4) modulating the glow (plasma veins, runes, filaments). */
        public Builder material(EnergyMaterial value) { material = Objects.requireNonNull(value, "material"); return this; }
        /**
         * Texture ({@code namespace:textures/...png}) with premultiplied-friendly alpha, mapped once over the decal
         * (U across the width, V along the length). With the TEXTURE pattern it is the whole decal; with another pattern
         * it multiplies it (a mask).
         */
        public Builder texture(String location) {
            if (location == null || !location.contains(":") || !location.endsWith(".png"))
                throw new IllegalArgumentException("Expected a texture location like namespace:textures/name.png: " + location);
            texture = location;
            if (pattern == Pattern.SOLID) pattern = Pattern.TEXTURE;
            return this;
        }
        /** Texture repetitions along U and V, 0.01..256 each (default 1, 1). */
        public Builder uvScale(float u, float v) {
            uScale = range("u scale", u, .01f, 256);
            vScale = range("v scale", v, .01f, 256);
            return this;
        }
        /** Texture and pattern scroll, repetitions per second along U and V, ±64 each (animated UVs). */
        public Builder uvScroll(float u, float v) {
            uScroll = range("u scroll", u, -64, 64);
            vScroll = range("v scroll", v, -64, 64);
            return this;
        }
        /** Vertical sprite sheet of {@code count} frames (2..64) played at {@code fps} (0..60), looping. */
        public Builder frames(int count, float fps) {
            if (count < 2 || count > MAX_FRAMES) throw new IllegalArgumentException("Frames must be within 2.." + MAX_FRAMES);
            frames = count;
            this.fps = range("fps", fps, 0, 60);
            return this;
        }
        /** Nearest texel filtering (pixel art). */
        public Builder pixelated() { pixelated = true; return this; }
        /** Reveal mode of the {@link Param#REVEAL} track and the glow added at its front, 0..4 (default 0). */
        public Builder reveal(Reveal mode, float frontGlow) {
            reveal = Objects.requireNonNull(mode, "reveal");
            revealGlow = range("reveal glow", frontGlow, 0, 4);
            return this;
        }
        /**
         * Distance fade, blocks: full until {@code near}, gone at {@code far} (0 &lt;= near &lt; far &lt;= 1024).
         * Default: the effect's range.
         */
        public Builder distanceFade(float near, float far) {
            if (!(near >= 0 && far > near && far <= 1024)) throw new IllegalArgumentException("Expected 0 <= near < far <= 1024");
            fadeNear = near; fadeFar = far;
            return this;
        }
        /** The decal clock starts at this timeline marker (validated against the timeline). */
        public Builder startAt(String marker) {
            if (marker == null || !NAME.matcher(marker).matches())
                throw new IllegalArgumentException("Invalid marker name (expected [a-z0-9_], up to 64): " + marker);
            startMarker = marker;
            return this;
        }
        /** The decal clock starts at this instance tick, 0..12000 (default 0). */
        public Builder startAt(int tick) {
            if (tick < 0 || tick > 12000) throw new IllegalArgumentException("Start tick must be within 0..12000");
            startTick = tick;
            startMarker = null;
            return this;
        }
        /**
         * Own lifetime in ticks from its start, 1..{@value Decal#MAX_LIFETIME} (fade-out included), or 0 (default) for a
         * sustained decal that lives while its instance lives.
         */
        public Builder lifetime(int ticks) { lifetime = ticks(ticks, "lifetime"); return this; }
        /** Fade-in and fade-out ticks, 0..{@value Decal#MAX_LIFETIME} each (default 4, 20). */
        public Builder fade(int in, int out) {
            fadeIn = ticks(in, "fade in");
            fadeOut = ticks(out, "fade out");
            return this;
        }
        /**
         * Cooling: the glow fades from full to nothing over {@code ticks} (1..{@value Decal#MAX_LIFETIME}) of the decal's
         * age, shifting toward {@code coolColor} (ARGB) on the way, like a hot surface. The surface color stays.
         */
        public Builder cooling(int ticks, int coolColor) {
            if (ticks < 1) throw new IllegalArgumentException("Cooling must be at least 1 tick");
            cooling = ticks(ticks, "cooling");
            this.coolColor = coolColor;
            return this;
        }
        /**
         * Lets the decal outlive its instance by up to {@code ticks} (1..{@value Decal#MAX_LIFETIME}, fade-out
         * included): when the instance ends naturally the decal is detached and finishes its envelope on its own
         * (never longer than its lifetime, if it has one).
         */
        public Builder persist(int ticks) {
            if (ticks < 1) throw new IllegalArgumentException("Persistence must be at least 1 tick");
            persist = ticks(ticks, "persist");
            return this;
        }
        /** Stopping the instance keeps the decal (it then persists as after a natural end). Default: a stop removes it. */
        public Builder keepOnCancel() { keepOnCancel = true; return this; }
        /**
         * Which surfaces receive the decal (default {@link Receivers#SURFACE_LOCKED}: the block surfaces present when
         * it activates; {@link Receivers#PROJECTED}: a dynamic projector).
         */
        public Builder receivers(Receivers value) { receivers = Objects.requireNonNull(value, "receivers"); return this; }
        /**
         * Whether entities receive a {@link Receivers#PROJECTED} decal (default true). With false, only cells that
         * currently hold a block receive it. A surface-locked decal never paints entities: {@code build()} refuses
         * {@code receiveEntities(true)} on it.
         */
        public Builder receiveEntities(boolean value) { receiveEntities = value; return this; }
        /**
         * Surface-locked only: while the instance lives, block surfaces exposed by destruction inside the box (an
         * original block next to a cell that was just broken, e.g. by a progressive terrain front) join the
         * receivers, so the decal follows a crater as it opens. Blocks placed after the activation never join.
         * Default off: digging into a locked decal reveals undecorated walls.
         */
        public Builder acquireExposed() { acquireExposed = true; return this; }
        /** Budget priority (default NORMAL; a HERO effect counts as IMPORTANT). */
        public Builder priority(Light.Priority value) { priority = Objects.requireNonNull(value, "priority"); return this; }
        /** Phase of the effect's timeline that weights the decal. */
        public Builder weightPhase(String phase) {
            if (phase == null || !NAME.matcher(phase).matches())
                throw new IllegalArgumentException("Invalid phase name (expected [a-z0-9_], up to 64): " + phase);
            weightPhase = phase;
            return this;
        }
        /** Binds a parameter to a timeline track of the effect. */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            if (track == null || !NAME.matcher(track).matches())
                throw new IllegalArgumentException("Invalid track name (expected [a-z0-9_], up to 64): " + track);
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }

        /** Builds the decal. */
        public Decal build() {
            if (pattern == Pattern.TEXTURE && texture == null)
                throw new IllegalArgumentException("The TEXTURE pattern needs a texture");
            if (lifetime > 0 && fadeIn + fadeOut > lifetime)
                throw new IllegalArgumentException("Fade in + fade out must fit in the lifetime");
            if (receivers == Receivers.SURFACE_LOCKED && Boolean.TRUE.equals(receiveEntities))
                throw new IllegalArgumentException("A surface-locked decal never receives entities: use receivers(PROJECTED)");
            if (receivers == Receivers.PROJECTED && acquireExposed)
                throw new IllegalArgumentException("acquireExposed() applies to surface-locked decals only");
            return new Decal(this);
        }
    }

    private static int ticks(int value, String what) {
        if (value < 0 || value > MAX_LIFETIME) throw new IllegalArgumentException(what + " must be within 0.." + MAX_LIFETIME + " ticks");
        return value;
    }

    private static float range(String what, float value, float min, float max) {
        if (!(value >= min && value <= max))
            throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
        return value;
    }

    private static float finite(String what, float value) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException(what + " must be finite");
        return value;
    }
}
