package dev.calamidade_awakening.api.v1;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable procedural energy material (0.16.4): animated patterns that shape where an {@link Emission} glows. A
 * material never adds a new color model, pass or draw call: it modulates the existing emissive terms (core, halo, body
 * and rim) of whatever carries the emission, inside that host's own shader, and is attached with
 * {@link Emission.Builder#material}. Hosts: {@link Trail trails}, {@link Primitive primitives} (planar and polar
 * coordinates) and {@link Beam beams} (planar coordinates along and across the beam). Pure Java, no Minecraft types.
 *
 * <p><b>Layers.</b> Up to {@value #MAX_LAYERS} {@link Layer layers}, each a {@link Pattern} evaluated in the host's
 * coordinates, scaled, scrolled and evolving with the instance clock, then sharpened and applied to one
 * {@link Target} by an {@link Op}: {@code MULTIPLY} masks ({@code mix(1, pattern, amount)}), {@code ADD} boosts
 * ({@code 1 + pattern × amount}). Two layers compose: a slow plasma body masked by fast electric filaments, rings
 * traveling over a corona, runes over a pulsing disc. Addon textures still work: the host's texture and its masks stay
 * as they were, and {@link Pattern#TEXTURE} can flow the host's own texture as a layer.
 *
 * <p><b>Coordinates.</b> Planar: {@code u} along the host (trail: its texture U; beam: blocks from the start;
 * streak, column and across/flat plane: 0..1 along its length or width, times the texture U scale) and {@code v}
 * across it (-1..1 at the edges; beams: 0 on the axis, 1 at the halo width). Polar (radial primitives: billboards,
 * discs, rings): {@code u} the angle in turns (0..1; the U scale is rounded to a whole number of repetitions so
 * patterns wrap seamlessly around the circle), {@code v} the distance from the center (1 at the body edge) for discs
 * and billboards, and the position across the band (0 inner edge .. 1 outer edge) for rings. On a radial primitive
 * the planar coordinates are its cartesian position in body radii. {@link Space#AUTO}
 * picks polar for radial primitives and planar otherwise.
 *
 * <p><b>Shape modifiers.</b> {@link Builder#warp} bends the pattern coordinates with noise (turbulent flow);
 * {@link Builder#distort} wobbles the emissive profile itself (plasma and fire edges); {@link Builder#hot} adds a hot
 * color where the patterns peak (veins of white-hot energy); {@link Builder#flicker} scales the whole emission with smooth
 * deterministic noise. Every amount can follow a {@link Timeline} track ({@link Builder#track}), including an
 * {@link Timeline.Builder#oscillator oscillator} shared with lights and beams for exact synchrony.
 *
 * <p><b>Cost and quality.</b> Analytic value noise only (no raymarching, no textures): each layer costs a few hashes per
 * pixel, fixed and bounded. LOW keeps the first layer with two noise octaves (same colors, silhouette and timing,
 * less fine detail); BALANCED and above draw every layer with three octaves (four on ULTRA).
 *
 * <pre>{@code
 * // Flowing plasma with electric filaments and white-hot veins.
 * static final EnergyMaterial PLASMA = EnergyMaterial.builder()
 *     .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.PLASMA).scale(1.5f, 1.2f).speed(-1.2f, 0).evolve(.6f)
 *         .sharpness(.4f).amount(.8f).build())
 *     .layer(EnergyMaterial.layer(EnergyMaterial.Pattern.FILAMENTS).scale(3, 2).speed(-4, 0).evolve(3)
 *         .target(EnergyMaterial.Target.CORE).op(EnergyMaterial.Op.ADD).amount(1.5f).build())
 *     .warp(.35f).distort(.25f).hot(0xffffffff, 1.2f)
 *     .build();
 * Emission em = Emission.plasma(0xff40a0ff).material(PLASMA).build();
 * }</pre>
 */
public final class EnergyMaterial {
    /** Most layers per material. */
    public static final int MAX_LAYERS = 2;
    /** Largest pattern scale per axis (repetitions per unit of the coordinate). */
    public static final float MAX_SCALE = 64f;
    /** Largest scroll speed per axis (coordinate units per second). */
    public static final float MAX_SPEED = 64f;
    /** Largest ADD amount (MULTIPLY amounts are 0..1). */
    public static final float MAX_AMOUNT = 4f;
    /** Largest hot color intensity (linear light). */
    public static final float MAX_HOT = 16f;

    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[a-z0-9_]{1,64}");

    /** Procedural pattern of a layer (value about 0..1, bright where the energy is). */
    public enum Pattern {
        /** Smooth fractal noise: soft clouds of energy; sharpness raises the contrast. */
        NOISE,
        /** Ridged fractal noise: flowing plasma veins; sharpness thins the veins. */
        PLASMA,
        /** Thin wandering bright lines along U: electric filaments and arcs; sharpness thins them. */
        FILAMENTS,
        /** Noise stretched along U: speed lines and anisotropic streaks; sharpness sharpens the streaks. */
        STREAKS,
        /** Animated cell edges (Voronoi): cracks, scales, shield lattices; sharpness thins the edges. */
        CELLS,
        /** Noise along U only, constant along V: radial rays of a corona or a flare in polar space. */
        RAYS,
        /** Smooth bands along V: concentric rings in polar space, lanes across a ribbon; sharpness narrows them. */
        RINGS,
        /** Smooth bands along U: pulses traveling along a beam or a trail, spokes in polar space. */
        PULSE,
        /** A grid of procedural glyphs (strokes on a 3 × 3 lattice per cell) that glow and breathe: runic patterns. */
        RUNES,
        /**
         * The host's own texture (its luminance × alpha), sampled again at this layer's scale and scroll: flows an
         * addon texture as a material layer. Hosts without a texture (beams) read 1.
         */
        TEXTURE
    }

    /** Which emissive term a layer modulates. */
    public enum Target {
        /** Core, halo, body and rim. */
        ALL,
        /** The core only. */
        CORE,
        /** The halo only. */
        HALO,
        /** The body (the host's own color) only. */
        BODY,
        /** The rim only. */
        RIM,
        /** Core and halo (the glow), not the body. */
        GLOW
    }

    /** How a layer applies its pattern. */
    public enum Op {
        /** Mask: {@code mix(1, pattern, amount)}, amount 0..1; dark parts of the pattern remove energy. */
        MULTIPLY,
        /** Boost: {@code 1 + pattern × amount}, amount 0..{@value #MAX_AMOUNT}; bright parts add energy. */
        ADD
    }

    /** Coordinates a layer reads. */
    public enum Space {
        /** Polar on radial primitives (billboards, discs, rings), planar everywhere else. */
        AUTO,
        /** Along (u) and across (v). */
        PLANAR,
        /** Angle in turns (u) and distance from the center (v); planar on hosts without a center (trails, beams). */
        POLAR
    }

    /** Parameters that can come from a timeline track ({@link Builder#track}), clamped to their range. */
    public enum Param {
        /** Amount of the first layer (0..1 MULTIPLY, 0..{@value #MAX_AMOUNT} ADD). */
        AMOUNT(0, MAX_AMOUNT),
        /** Amount of the second layer. */
        AMOUNT_2(0, MAX_AMOUNT),
        /** Multiplier of the material clock (scroll and evolution), 0..8; changes jump, keep it smooth. */
        SPEED(0, 8),
        /** Multiplier of every layer scale, 0.05..16. */
        SCALE(.05f, 16),
        /** Coordinate warp, 0..2. */
        WARP(0, 2),
        /** Profile distortion, 0..1. */
        DISTORT(0, 1),
        /** Flicker amount, 0..1. */
        FLICKER(0, 1),
        /** Hot color intensity, 0..{@value #MAX_HOT}. */
        HOT(0, MAX_HOT);

        /** Range of the parameter. */
        public final float min, max;
        Param(float min, float max) { this.min = min; this.max = max; }
        /** The value clamped to the range (NaN becomes the lowest valid value). */
        public float clamp(float value) {
            return Float.isNaN(value) ? Math.clamp(0, min, max) : Math.clamp(value, min, max);
        }
    }

    /**
     * Animated values of one frame (constants unless a track is bound).
     *
     * @param amount   amount of the first layer
     * @param amount2  amount of the second layer
     * @param speed    clock multiplier
     * @param scale    scale multiplier
     * @param warp     coordinate warp
     * @param distort  profile distortion
     * @param flicker  flicker amount
     * @param hot      hot color intensity
     */
    public record State(float amount, float amount2, float speed, float scale, float warp, float distort, float flicker,
                        float hot) {}

    /** One immutable pattern layer; build with {@link EnergyMaterial#layer(Pattern)}. */
    public static final class Layer {
        private final Pattern pattern;
        private final Target target;
        private final Op op;
        private final Space space;
        private final float scaleU, scaleV, speedU, speedV, evolve, sharpness, amount;

        private Layer(LayerBuilder b) {
            pattern = b.pattern; target = b.target; op = b.op; space = b.space;
            scaleU = b.scaleU; scaleV = b.scaleV; speedU = b.speedU; speedV = b.speedV; evolve = b.evolve;
            sharpness = b.sharpness; amount = b.amount;
        }

        /** Pattern. */
        public Pattern pattern() { return pattern; }
        /** Emissive term it modulates. */
        public Target target() { return target; }
        /** How it applies. */
        public Op op() { return op; }
        /** Coordinates it reads. */
        public Space space() { return space; }
        /** Repetitions per unit along U. */
        public float scaleU() { return scaleU; }
        /** Repetitions per unit along V. */
        public float scaleV() { return scaleV; }
        /** Scroll along U, units of the scaled coordinate per second. */
        public float speedU() { return speedU; }
        /** Scroll along V, units of the scaled coordinate per second. */
        public float speedV() { return speedV; }
        /** Evolution in place (noise boiling), per second. */
        public float evolve() { return evolve; }
        /** Sharpness 0 (soft) .. 1 (thin, crisp). */
        public float sharpness() { return sharpness; }
        /** Amount (MULTIPLY 0..1, ADD 0..{@value #MAX_AMOUNT}). */
        public float amount() { return amount; }

        /** Readable form. */
        @Override public String toString() {
            return pattern + "(" + target + " " + op + " " + amount + ", scale " + scaleU + "x" + scaleV + ")";
        }
    }

    /** Builder of a {@link Layer}; every setter validates its range. */
    public static final class LayerBuilder {
        private final Pattern pattern;
        private Target target = Target.ALL;
        private Op op = Op.MULTIPLY;
        private Space space = Space.AUTO;
        private float scaleU = 1, scaleV = 1, speedU, speedV, evolve = .5f, sharpness = .3f, amount = 1;

        private LayerBuilder(Pattern pattern) { this.pattern = Objects.requireNonNull(pattern, "pattern"); }

        /** Repetitions per unit of U and V, each 0.01..{@value EnergyMaterial#MAX_SCALE} (default 1, 1). */
        public LayerBuilder scale(float u, float v) {
            scaleU = range("scale u", u, .01f, MAX_SCALE);
            scaleV = range("scale v", v, .01f, MAX_SCALE);
            return this;
        }
        /** Scroll in scaled units per second along U and V, each ±{@value EnergyMaterial#MAX_SPEED} (default 0). */
        public LayerBuilder speed(float u, float v) {
            speedU = range("speed u", u, -MAX_SPEED, MAX_SPEED);
            speedV = range("speed v", v, -MAX_SPEED, MAX_SPEED);
            return this;
        }
        /** Evolution in place per second, 0..16 (default 0.5): how fast the pattern boils without moving. */
        public LayerBuilder evolve(float perSecond) { evolve = range("evolve", perSecond, 0, 16); return this; }
        /** Sharpness 0 (soft) .. 1 (thin, crisp), default 0.3. */
        public LayerBuilder sharpness(float value) { sharpness = range("sharpness", value, 0, 1); return this; }
        /** Amount: 0..1 for MULTIPLY, 0..{@value EnergyMaterial#MAX_AMOUNT} for ADD (default 1). */
        public LayerBuilder amount(float value) { amount = range("amount", value, 0, MAX_AMOUNT); return this; }
        /** Emissive term to modulate (default ALL). */
        public LayerBuilder target(Target value) { target = Objects.requireNonNull(value, "target"); return this; }
        /** How the pattern applies (default MULTIPLY). */
        public LayerBuilder op(Op value) { op = Objects.requireNonNull(value, "op"); return this; }
        /** Coordinates (default AUTO). */
        public LayerBuilder space(Space value) { space = Objects.requireNonNull(value, "space"); return this; }

        /** The layer; a MULTIPLY layer must keep its amount within 0..1. */
        public Layer build() {
            if (op == Op.MULTIPLY && amount > 1)
                throw new IllegalArgumentException("A MULTIPLY layer takes an amount within 0..1");
            return new Layer(this);
        }
    }

    private final Layer[] layers;
    private final float warp, distort, flicker, flickerRate, hot;
    private final int hotColor;
    private final Map<Param, String> tracks;

    private EnergyMaterial(Builder b) {
        layers = b.layers.toArray(new Layer[0]);
        warp = b.warp; distort = b.distort; flicker = b.flicker; flickerRate = b.flickerRate; hot = b.hot; hotColor = b.hotColor;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
    }

    /** New material builder (no layers: add 1..{@value #MAX_LAYERS}). */
    public static Builder builder() { return new Builder(); }

    /** New layer builder for {@code pattern}. Defaults: scale 1 × 1, no scroll, evolve 0.5, sharpness 0.3, amount 1, ALL, MULTIPLY, AUTO. */
    public static LayerBuilder layer(Pattern pattern) { return new LayerBuilder(pattern); }

    /**
     * Starting point: flowing plasma (ridged noise scrolling along U, a soft noise boost on the core, warp and a
     * slightly distorted profile). Returns a builder to adjust.
     */
    public static Builder plasma() {
        return builder()
            .layer(layer(Pattern.PLASMA).scale(1.6f, 1.1f).speed(-1.4f, 0).evolve(.7f).sharpness(.35f).amount(.75f).build())
            .layer(layer(Pattern.NOISE).scale(2.5f, 2).speed(-2.5f, 0).evolve(1.2f).target(Target.CORE).op(Op.ADD)
                .amount(.8f).build())
            .warp(.3f).distort(.2f);
    }

    /**
     * Starting point: bright electric filaments (an ADD boost of the glow) over a broken, dimmed glow, with a flicker.
     * Returns a builder to adjust.
     */
    public static Builder electric() {
        return builder()
            .layer(layer(Pattern.FILAMENTS).scale(3, 1.4f).speed(-3, 0).evolve(4).sharpness(.55f).target(Target.GLOW)
                .op(Op.ADD).amount(3).build())
            .layer(layer(Pattern.NOISE).scale(4, 2).speed(-5, 0).evolve(3).sharpness(.4f).target(Target.GLOW)
                .amount(.6f).build())
            .flicker(.25f, 9);
    }

    /**
     * Starting point for a radial body: rays turning slowly around a center with traveling rings (a stellar corona on a
     * disc or billboard). Returns a builder to adjust.
     */
    public static Builder corona() {
        return builder()
            .layer(layer(Pattern.RAYS).scale(14, 1).speed(.03f, 0).evolve(.5f).sharpness(.45f).target(Target.HALO)
                .amount(.85f).build())
            .layer(layer(Pattern.RINGS).scale(1, 2.5f).speed(0, -.6f).sharpness(.5f).target(Target.HALO).op(Op.ADD)
                .amount(.6f).build())
            .warp(.15f);
    }

    /** Starting point: breathing runes on a glowing surface (a magic circle, a seal). Returns a builder to adjust. */
    public static Builder runic() {
        return builder()
            .layer(layer(Pattern.RUNES).scale(18, 1).evolve(.8f).sharpness(.5f).target(Target.ALL).op(Op.ADD)
                .amount(3).space(Space.POLAR).build());
    }

    /** Layers, in order (a copy). */
    public Layer[] layers() { return layers.clone(); }
    /** Number of layers. */
    public int layerCount() { return layers.length; }
    /** Layer {@code i}. */
    public Layer layer(int i) { return layers[i]; }
    /** Coordinate warp, 0..2. */
    public float warp() { return warp; }
    /** Profile distortion, 0..1. */
    public float distort() { return distort; }
    /** Flicker amount, 0..1. */
    public float flicker() { return flicker; }
    /** Flicker changes per second. */
    public float flickerRate() { return flickerRate; }
    /** Hot color intensity (linear light). */
    public float hot() { return hot; }
    /** Hot color, ARGB (alpha ignored). */
    public int hotColor() { return hotColor; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** All track bindings (read-only). */
    public Map<Param, String> tracks() { return tracks; }

    /** Checks the tracks against the host effect's timeline (called through the host emission's validate). */
    public void validate(Timeline timeline) {
        if (tracks.isEmpty()) return;
        if (timeline == null)
            throw new IllegalArgumentException("EnergyMaterial reads tracks: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("EnergyMaterial " + param + " reads unknown track: " + track);
        });
        if (tracks.containsKey(Param.AMOUNT_2) && layers.length < 2)
            throw new IllegalArgumentException("EnergyMaterial AMOUNT_2 needs a second layer");
    }

    /** Samples the animated values (constants without tracks; a null sampler gives the constants). */
    public State sample(Timeline.Sampler timeline) {
        return new State(value(Param.AMOUNT, layers.length > 0 ? layers[0].amount : 0, timeline),
            value(Param.AMOUNT_2, layers.length > 1 ? layers[1].amount : 0, timeline), value(Param.SPEED, 1, timeline),
            value(Param.SCALE, 1, timeline), value(Param.WARP, warp, timeline), value(Param.DISTORT, distort, timeline),
            value(Param.FLICKER, flicker, timeline), value(Param.HOT, hot, timeline));
    }

    /**
     * Flicker multiplier of the whole emission at {@code seconds} for an instance {@code seed}: {@code 1 - amount ×
     * noise} with smooth deterministic noise at {@link #flickerRate()} changes per second (1 without flicker). The
     * engine evaluates it once per host and frame; an addon can call it to keep its own effects in step.
     */
    public float flickerAt(float amount, double seconds, float seed) {
        if (amount <= 0) return 1;
        double x = seconds * flickerRate + seed * 61.7;
        float n = .5f * (Timeline.Wave.NOISE.at(x) + 1);
        float n2 = .5f * (Timeline.Wave.NOISE.at(x * 2.37 + 13.1) + 1);
        return 1 - Math.clamp(amount, 0f, 1f) * (.65f * n + .35f * n2);
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null || timeline == null ? constant : param.clamp(timeline.value(track));
    }

    /** Readable form. */
    @Override public String toString() {
        return "EnergyMaterial" + java.util.Arrays.toString(layers) + (warp > 0 ? " warp " + warp : "")
            + (distort > 0 ? " distort " + distort : "") + (hot > 0 ? " hot " + hot : "");
    }

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private final java.util.List<Layer> layers = new java.util.ArrayList<>();
        private float warp, distort, flicker, flickerRate = 8, hot;
        private int hotColor = 0xffffffff;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);

        private Builder() {}

        /** Adds a layer (at most {@value EnergyMaterial#MAX_LAYERS}). */
        public Builder layer(Layer value) {
            Objects.requireNonNull(value, "layer");
            if (layers.size() >= MAX_LAYERS) throw new IllegalArgumentException("A material takes at most " + MAX_LAYERS + " layers");
            layers.add(value);
            return this;
        }
        /** Coordinate warp, 0..2 (default 0): noise bends the pattern coordinates (turbulent, organic flow). */
        public Builder warp(float amount) { warp = range("warp", amount, 0, 2); return this; }
        /**
         * Profile distortion, 0..1 (default 0): noise wobbles the transverse (or radial) coordinate of the emissive
         * profile, so the core and the halo edges ripple like plasma or fire. The host's geometry does not move.
         */
        public Builder distort(float amount) { distort = range("distort", amount, 0, 1); return this; }
        /** Smooth flicker of the whole emission: {@code amount} 0..1 (1 may go dark), {@code rate} 0.1..30 changes per second. */
        public Builder flicker(float amount, float rate) {
            flicker = range("flicker", amount, 0, 1);
            flickerRate = range("flicker rate", rate, .1f, 30);
            return this;
        }
        /**
         * Hot color added where the patterns peak (inside the core and the halo), ARGB, intensity 0..{@value
         * EnergyMaterial#MAX_HOT} in linear light (default none): white-hot veins inside colored plasma.
         */
        public Builder hot(int argb, float intensity) {
            hotColor = argb;
            hot = range("hot intensity", intensity, 0, MAX_HOT);
            return this;
        }
        /** Binds a parameter to a timeline track of the host effect. */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            if (track == null || !NAME.matcher(track).matches())
                throw new IllegalArgumentException("Invalid track name (expected [a-z0-9_], up to 64): " + track);
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }

        /** Builds the material; it needs at least one layer. */
        public EnergyMaterial build() {
            if (layers.isEmpty()) throw new IllegalArgumentException("A material needs at least one layer");
            return new EnergyMaterial(this);
        }
    }

    private static float range(String what, float value, float min, float max) {
        if (!(value >= min && value <= max))
            throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
        return value;
    }
}
