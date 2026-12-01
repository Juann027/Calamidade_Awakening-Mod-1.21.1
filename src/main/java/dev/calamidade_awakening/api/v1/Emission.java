package dev.calamidade_awakening.api.v1;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable emissive composition of a luminous visual (0.16.1): how the effect itself glows, independently of how it
 * covers the scene and of the light it casts on the world. One {@code Emission} describes a <em>profile</em> across
 * the shape (core, colored body, halo) and its evolution along it, and is shared by {@link Trail} (across the ribbon
 * width, along the trail age), {@link Beam} (around the beam axis, from its start to its end) and {@link Light} (across
 * the projected spot or around the light, the light's own projection). Pure Java, no Minecraft types.
 *
 * <p><b>Three separate concepts.</b> The engine keeps apart (1) the <em>emissive appearance</em> of an effect, which this
 * class describes and which is drawn even when no light is cast; (2) <em>optical diffusion</em>: the analytic halo
 * ({@link Builder#halo}) is always available and, for trails, the opt-in {@link Builder#bloom selective bloom} spreads
 * light through a shared, downsampled glow buffer; (3) <em>illumination</em> of the surrounding surfaces, which only
 * {@link Light} does. An emissive trail never creates lights by itself.
 *
 * <p><b>Profile.</b> The transverse coordinate {@code d} is 0 on the center line (moved by {@link Builder#offset}) and 1
 * at the visible edge of the shape (the ribbon edge, the beam halo width, the spot edge); for trails the outer halo
 * continues past the edge up to {@code 1 + spread}. Every term is computed in <em>linear light</em>:
 * <ul>
 * <li><b>core</b>: {@code coreColor × coreIntensity × falloff(d / coreWidth)};</li>
 * <li><b>body</b>: the host's own color (the trail gradient, the beam halo color, the light color) ×
 * {@link Builder#body body intensity}, inside the shape;</li>
 * <li><b>halo</b>: from the core edge outward, its color moving from {@code inner} to {@code outer} (linear-light
 * interpolation), {@code haloIntensity × falloff((d - coreWidth) / (1 + spread - coreWidth))}.</li>
 * </ul>
 * The sum is multiplied by the transverse distribution ({@link Builder#across}), the longitudinal intensity
 * ({@link Builder#along}) and the longitudinal tint ({@link Builder#gradient}), then turned into a displayable color by
 * the <b>tone</b>: values below 0.6 pass unchanged, brighter values are compressed by their largest channel, so the hue
 * and the saturation the creator chose are kept at any intensity (no per-channel clipping); {@link Builder#whiteHot}
 * (0..1) decides how much of the compressed-away energy turns into white. {@code whiteHot(0)} gives a saturated neon
 * that never washes out, {@code whiteHot(1)} an overexposed plasma; a white core is just {@code core(0xffffffff, ...)},
 * never imposed.
 *
 * <p><b>Intensities.</b> Core, halo and body intensities are linear light: 1 is the color itself, 2 twice the
 * energy. The host's own brightness multiplier (the trail's {@code intensity}, the beam's and the light's intensity
 * and weight) multiplies the core and the halo linearly; the trail body keeps the 0.16.0 meaning of the trail
 * intensity (a display-space brightness, applied as {@code intensity^2.2} in linear light).
 *
 * <p><b>0.16.4 refinements.</b> A <b>rim</b> ({@link Builder#rim}) lights the edge of the body independently of the
 * core and the halo (luminous outlines, dark energy with glowing borders); <b>heat</b> ({@link Builder#heat}) turns the
 * center of the core white-hot while its edge keeps the chosen color, a smooth colored-to-white transition that does not
 * depend on overexposure; <b>texture detail</b> ({@link Builder#textureDetail}) applies the host texture's mask after the
 * tone so its detail survives any luminosity; a procedural {@link EnergyMaterial} ({@link Builder#material}) animates
 * where the emission glows. Visible radiance (this class), surface opacity (the host's blend and backdrop), surface
 * illumination ({@link Light}) and optical glow (the analytic halo and the opt-in bloom) stay independent controls.
 *
 * <p><b>Opt-in and compatibility.</b> A trail, beam or light without an emission draws exactly as in 0.16.0, through
 * the same path. With {@link #none()} (or {@code body(1)} and nothing else) a trail keeps its look but gains the
 * linear-light gradient and the hue-preserving tone.
 *
 * <pre>{@code
 * // A saturated magenta blade with a soft violet glow, no white anywhere.
 * Emission NEON = Emission.builder()
 *     .core(0xffff40d0, 3f).coreWidth(.35f)
 *     .halo(0xffc040ff, 0xff4010a0, 1.2f, .8f)        // inner, outer, intensity, spread past the edge
 *     .along(Trail.Curve.smooth(1, 0))                 // emission fades head to tail, opacity independent
 *     .whiteHot(0)
 *     .bloom(.6f, .5f)                                 // optional selective bloom (trails)
 *     .build();
 * Effects.trails(ID, Trail.motion(Point.anchor(0, .2, 0)).width(.3f).emission(NEON).build());
 * }</pre>
 */
public final class Emission {
    /** Brightest core, halo or body intensity (linear light). */
    public static final float MAX_INTENSITY = 16f;
    /** Widest outer halo past the edge, in half-widths of the shape. */
    public static final float MAX_SPREAD = 4f;
    /** Strongest selective bloom contribution. */
    public static final float MAX_BLOOM = 4f;
    /** Most stops of the longitudinal gradient. */
    public static final int MAX_STOPS = 8;

    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /** Shape of a falloff from 1 (inside) to 0 (at the end of its region); every curve reaches exactly 0. */
    public enum Falloff {
        /** Flat, with a short antialiased edge in the last 15%: a crisp blade or a hard neon tube. */
        SHARP,
        /** Straight line. */
        LINEAR,
        /** Smoothstep: flat center, soft shoulder. */
        SMOOTH,
        /** Gaussian {@code e^(-4x²)}, renormalized to 0 at the end: the classic soft glow. Default for the halo. */
        GAUSSIAN,
        /** Exponential {@code e^(-4x)}, renormalized: bright near the core, long faint tail. */
        EXPONENTIAL,
        /** Windowed {@code h² / (x² + h²)} with {@code h = 0.25}: a very hot center and a wide skirt (lens-like). */
        INVERSE_SQUARE
    }

    /** What the host's texture controls (trails; beams and lights have their own masks). */
    public enum Mask {
        /** The texture does not touch the emission (it still shapes the body). */
        NONE,
        /** Texture alpha masks every emissive term (default): holes in the texture do not glow. */
        ALPHA,
        /** Texture luminance × alpha masks every emissive term: bright texels glow, dark ones stay dark. */
        LUMINANCE,
        /**
         * Separate masks: red drives the core, green the halo, blue the body; alpha is the coverage. One texture paints
         * where each luminous region sits (scrolling or animated sheets animate them).
         */
        CHANNELS
    }

    /** Parameters that can come from a timeline track ({@link Builder#track}), clamped to their range. */
    public enum Param {
        /** Core intensity, 0..{@value #MAX_INTENSITY}. */
        CORE_INTENSITY(0, MAX_INTENSITY),
        /** Core width, fraction of the half-width, 0..1. */
        CORE_WIDTH(0, 1),
        /** Halo intensity, 0..{@value #MAX_INTENSITY}. */
        HALO_INTENSITY(0, MAX_INTENSITY),
        /** Outer halo spread past the edge, half-widths, 0..{@value #MAX_SPREAD}. */
        HALO_SPREAD(0, MAX_SPREAD),
        /** Body intensity, 0..{@value #MAX_INTENSITY}. */
        BODY(0, MAX_INTENSITY),
        /** White-hot amount, 0..1. */
        WHITE_HOT(0, 1),
        /** Selective bloom strength, 0..{@value #MAX_BLOOM}. */
        BLOOM(0, MAX_BLOOM),
        /** Core offset across the shape, -1..1. */
        OFFSET(-1, 1),
        /** Multiplier of the whole emission (core, halo and body), 0..4. */
        GAIN(0, 4),
        /** Backdrop darkening behind the body, 0..1. */
        BACKDROP(0, 1),
        /** (0.16.4) Rim intensity, 0..{@value #MAX_INTENSITY}. */
        RIM_INTENSITY(0, MAX_INTENSITY),
        /** (0.16.4) Core heat (white-hot center), 0..1. */
        HEAT(0, 1);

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
     * @param coreIntensity core intensity, linear light
     * @param coreWidth     core width, fraction of the half-width
     * @param haloIntensity halo intensity, linear light
     * @param haloSpread    outer halo spread, half-widths past the edge
     * @param body          body intensity
     * @param whiteHot      white-hot amount, 0..1
     * @param bloom         selective bloom strength
     * @param offset        core offset, -1..1
     * @param gain          multiplier of the whole emission
     * @param backdrop      darkening of what lies behind the body, 0..1
     * @param rim           (0.16.4) rim intensity, linear light
     * @param heat          (0.16.4) core heat, 0..1
     */
    public record State(float coreIntensity, float coreWidth, float haloIntensity, float haloSpread, float body,
                        float whiteHot, float bloom, float offset, float gain, float backdrop, float rim, float heat) {
        /** 0.16.1 constructor, kept for compatibility: no rim, no heat. */
        public State(float coreIntensity, float coreWidth, float haloIntensity, float haloSpread, float body,
                     float whiteHot, float bloom, float offset, float gain, float backdrop) {
            this(coreIntensity, coreWidth, haloIntensity, haloSpread, body, whiteHot, bloom, offset, gain, backdrop, 0, 0);
        }
    }

    private final int core, haloInner, haloOuter;
    private final float coreIntensity, coreWidth, haloIntensity, haloSpread, body, whiteHot, bloom, bloomRadius, offset,
        backdrop;
    private final Falloff coreFalloff, haloFalloff;
    private final Trail.Curve along, across;
    private final int[] gradient;
    private final Mask mask;
    private final Map<Param, String> tracks;
    private final int rimColor;
    private final float rimIntensity, rimWidth, heat, detail;
    private final EnergyMaterial material;

    private Emission(Builder b) {
        rimColor = b.rimColor; rimIntensity = b.rimIntensity; rimWidth = b.rimWidth; heat = b.heat; detail = b.detail;
        material = b.material;
        core = b.core; haloInner = b.haloInner; haloOuter = b.haloOuter;
        coreIntensity = b.coreIntensity; coreWidth = b.coreWidth; haloIntensity = b.haloIntensity; haloSpread = b.haloSpread;
        body = b.body; whiteHot = b.whiteHot; bloom = b.bloom; bloomRadius = b.bloomRadius; offset = b.offset;
        backdrop = b.backdrop;
        coreFalloff = b.coreFalloff; haloFalloff = b.haloFalloff; along = b.along; across = b.across;
        gradient = b.gradient; mask = b.mask;
        tracks = Collections.unmodifiableMap(new EnumMap<>(b.tracks));
    }

    /**
     * New builder. Defaults: no core (intensity 0, white, width 0.3, SMOOTH), no halo (intensity 0, GAUSSIAN, spread
     * 0), body 1, no longitudinal curve (the emission follows the host's opacity), white gradient, uniform across, no
     * offset, white-hot 0 (hue preserving), no bloom, {@link Mask#ALPHA}.
     */
    public static Builder builder() { return new Builder(); }

    /**
     * The host's own colors, unchanged in shape, composed in linear light with the hue-preserving tone (body 1,
     * nothing else). The smallest step from a 0.16.0 trail to the new composition.
     */
    public static Emission none() { return new Builder().build(); }

    /**
     * Starting point for a saturated neon tube of {@code argb}: a core of the same hue at intensity 2.5 (no white),
     * an inner-to-outer halo of the same hue, spread 0.6, white-hot 0. Returns a builder to adjust.
     */
    public static Builder neon(int argb) {
        return new Builder().core(argb, 2.5f).coreWidth(.3f).coreFalloff(Falloff.SMOOTH)
            .halo(argb, argb, 1.1f, .6f).haloFalloff(Falloff.GAUSSIAN).whiteHot(0);
    }

    /**
     * Starting point for white-hot plasma: a white core at intensity 4 inside a halo of {@code argb}, spread 0.8,
     * white-hot 0.7. Returns a builder to adjust.
     */
    public static Builder plasma(int argb) {
        return new Builder().core(0xffffffff, 4f).coreWidth(.25f).coreFalloff(Falloff.GAUSSIAN)
            .halo(argb, argb, 1.4f, .8f).haloFalloff(Falloff.GAUSSIAN).whiteHot(.7f);
    }

    /** Core color (ARGB, alpha ignored). */
    public int coreColor() { return core; }
    /** Core intensity, linear light. */
    public float coreIntensity() { return coreIntensity; }
    /** Core width, fraction of the half-width. */
    public float coreWidth() { return coreWidth; }
    /** Core falloff. */
    public Falloff coreFalloff() { return coreFalloff; }
    /** Inner halo color (next to the core), ARGB. */
    public int haloInner() { return haloInner; }
    /** Outer halo color (at the halo's end), ARGB. */
    public int haloOuter() { return haloOuter; }
    /** Halo intensity, linear light. */
    public float haloIntensity() { return haloIntensity; }
    /** Outer halo spread past the edge, half-widths (trails widen their geometry by it). */
    public float haloSpread() { return haloSpread; }
    /** Halo falloff. */
    public Falloff haloFalloff() { return haloFalloff; }
    /** Body intensity (the host's own color). */
    public float body() { return body; }
    /** White-hot amount, 0 (hue preserving) .. 1 (overexposed). */
    public float whiteHot() { return whiteHot; }
    /** Selective bloom strength (0 = no bloom). */
    public float bloom() { return bloom; }
    /** Selective bloom radius, 0 (tight) .. 1 (wide). */
    public float bloomRadius() { return bloomRadius; }
    /** Core offset across the shape, -1..1. */
    public float offset() { return offset; }
    /** Darkening of what lies behind the body, 0 (pure light, default) .. 1 (the body fully covers the backdrop). */
    public float backdrop() { return backdrop; }
    /** Emission intensity along the shape (trail age, beam start to end), or null to follow the host's opacity. */
    public Trail.Curve along() { return along; }
    /** Emission multiplier across the shape, 0 (left edge, sweep base) .. 1 (right edge, sweep tip). */
    public Trail.Curve across() { return across; }
    /** Longitudinal tint, ARGB stops (a copy). */
    public int[] gradient() { return gradient.clone(); }
    /** Number of longitudinal tint stops. */
    public int gradientStops() { return gradient.length; }
    /** Longitudinal tint at {@code t} (0..1), interpolated in linear light, written as linear RGB into {@code out[0..2]}. */
    public void gradientLinear(float t, float[] out) { linearRamp(gradient, t, out); }
    /** What the host's texture controls. */
    public Mask mask() { return mask; }
    /** Track bound to a parameter, or null. */
    public String track(Param param) { return tracks.get(Objects.requireNonNull(param)); }
    /** All track bindings (read-only). */
    public Map<Param, String> tracks() { return tracks; }
    /** True when the outer halo can reach past the shape's edge (largest spread, tracks included). */
    public float maxSpread() { return tracks.containsKey(Param.HALO_SPREAD) ? MAX_SPREAD : haloSpread; }
    /** (0.16.4) Rim color, ARGB (alpha ignored). */
    public int rimColor() { return rimColor; }
    /** (0.16.4) Rim intensity, linear light (0 = no rim). */
    public float rimIntensity() { return rimIntensity; }
    /** (0.16.4) Rim width, fraction of the half-width measured inward from the edge. */
    public float rimWidth() { return rimWidth; }
    /** (0.16.4) Core heat, 0 (the core color) .. 1 (a white-hot center). */
    public float heat() { return heat; }
    /** (0.16.4) Texture detail kept after the tone, 0..1. */
    public float textureDetail() { return detail; }
    /** (0.16.4) Procedural material, or null. */
    public EnergyMaterial material() { return material; }
    /**
     * (0.16.4) True when this emission uses a 0.16.4 control (rim, heat, texture detail or a material): hosts then
     * read the extended data; otherwise they draw exactly the 0.16.1 composition.
     */
    public boolean extended() {
        return rimIntensity > 0 || heat > 0 || detail > 0 || material != null || tracks.containsKey(Param.RIM_INTENSITY)
            || tracks.containsKey(Param.HEAT);
    }

    /** True when this emission may contribute to the selective bloom (a strength or a bound track). */
    public boolean blooms() { return bloom > 0 || tracks.containsKey(Param.BLOOM); }

    /** Checks the tracks against the host effect's timeline (called through the host's validate). */
    public void validate(Timeline timeline) {
        if (material != null) material.validate(timeline);
        if (tracks.isEmpty()) return;
        if (timeline == null)
            throw new IllegalArgumentException("Emission reads tracks: register the effect's timeline first");
        tracks.forEach((param, track) -> {
            if (!timeline.hasTrack(track)) throw new IllegalArgumentException("Emission " + param + " reads unknown track: " + track);
        });
    }

    /** Samples the animated values (constants without tracks; a null sampler gives the constants). */
    public State sample(Timeline.Sampler timeline) {
        return new State(value(Param.CORE_INTENSITY, coreIntensity, timeline), value(Param.CORE_WIDTH, coreWidth, timeline),
            value(Param.HALO_INTENSITY, haloIntensity, timeline), value(Param.HALO_SPREAD, haloSpread, timeline),
            value(Param.BODY, body, timeline), value(Param.WHITE_HOT, whiteHot, timeline), value(Param.BLOOM, bloom, timeline),
            value(Param.OFFSET, offset, timeline), value(Param.GAIN, 1, timeline), value(Param.BACKDROP, backdrop, timeline),
            value(Param.RIM_INTENSITY, rimIntensity, timeline), value(Param.HEAT, heat, timeline));
    }

    private float value(Param param, float constant, Timeline.Sampler timeline) {
        String track = tracks.get(param);
        return track == null || timeline == null ? constant : param.clamp(timeline.value(track));
    }

    /** sRGB channel (0..255) to linear light (exact sRGB transfer). */
    public static float toLinear(int channel) {
        float c = Math.clamp(channel, 0, 255) / 255f;
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4f);
    }

    /** Linear light to an sRGB channel 0..1 (exact transfer; input clamped to 0..1). */
    public static float toDisplay(float linear) {
        float c = Float.isNaN(linear) ? 0 : Math.clamp(linear, 0f, 1f);
        return c <= 0.0031308f ? c * 12.92f : (float) (1.055 * Math.pow(c, 1 / 2.4) - 0.055);
    }

    /** Color of ARGB stops at {@code t} (0..1) interpolated in linear light, written as linear RGB into {@code out}. */
    public static void linearRamp(int[] stops, float t, float[] out) {
        if (stops.length == 1) { linear(stops[0], out); return; }
        float x = Float.isNaN(t) ? 0 : Math.clamp(t, 0f, 1f) * (stops.length - 1);
        int i = Math.min((int) x, stops.length - 2);
        float k = x - i;
        int a = stops[i], b = stops[i + 1];
        for (int c = 0; c < 3; c++) {
            int shift = 16 - 8 * c;
            float la = toLinear((a >>> shift) & 255), lb = toLinear((b >>> shift) & 255);
            out[c] = la + (lb - la) * k;
        }
    }

    /** Linear RGB of one ARGB color into {@code out[0..2]}. */
    public static void linear(int argb, float[] out) {
        out[0] = toLinear((argb >>> 16) & 255);
        out[1] = toLinear((argb >>> 8) & 255);
        out[2] = toLinear(argb & 255);
    }

    /** Readable form. */
    @Override public String toString() {
        return "Emission[core " + Integer.toHexString(core) + " x" + coreIntensity + ", halo " + Integer.toHexString(haloInner)
            + "->" + Integer.toHexString(haloOuter) + " x" + haloIntensity + " spread " + haloSpread + ", white-hot " + whiteHot
            + (bloom > 0 ? ", bloom " + bloom : "") + "]";
    }

    /** Builder; every setter validates its range and throws {@link IllegalArgumentException} with the reason. */
    public static final class Builder {
        private int core = 0xffffffff, haloInner = 0xffffffff, haloOuter = 0xffffffff;
        private float coreIntensity, coreWidth = .3f, haloIntensity, haloSpread, body = 1, whiteHot, bloom,
            bloomRadius = .5f, offset, backdrop;
        private Falloff coreFalloff = Falloff.SMOOTH, haloFalloff = Falloff.GAUSSIAN;
        private Trail.Curve along, across = Trail.Curve.constant(1);
        private int[] gradient = {0xffffffff};
        private Mask mask = Mask.ALPHA;
        private final Map<Param, String> tracks = new EnumMap<>(Param.class);
        private int rimColor = 0xffffffff;
        private float rimIntensity, rimWidth = .2f, heat, detail;
        private EnergyMaterial material;

        private Builder() {}

        /**
         * (0.16.4) Rim: light along the visible edge of the body, independent of the core and the halo. Color ARGB
         * (alpha ignored), intensity 0..{@value #MAX_INTENSITY} (linear light, 0 = no rim) and width 0.01..1, the
         * fraction of the half-width it covers inward from the edge (it fades just outside the edge too). A luminous
         * outline for a dark covering body, a bright border on a disc, the limb of a star.
         */
        public Builder rim(int argb, float intensity, float width) {
            rimColor = argb;
            rimIntensity = range("rim intensity", intensity, 0, MAX_INTENSITY);
            rimWidth = range("rim width", width, .01f, 1);
            return this;
        }
        /**
         * (0.16.4) Core heat 0..1 (default 0): the center of the core turns white (at the core's own peak energy) while
         * its edge keeps the core color, following the core falloff; a smooth colored-to-white transition that, unlike
         * {@link #whiteHot}, does not depend on overexposure and does not whiten the halo.
         */
        public Builder heat(float amount) { heat = range("heat", amount, 0, 1); return this; }
        /**
         * (0.16.4) Texture detail 0..1 (default 0): how much of the host texture's mask (ALPHA, LUMINANCE or CHANNELS)
         * is applied after the tone instead of before it. At 0 a very bright textured emission saturates evenly (the
         * 0.16.1 look); at 1 the texture's detail stays visible at any intensity.
         */
        public Builder textureDetail(float amount) { detail = range("texture detail", amount, 0, 1); return this; }
        /** (0.16.4) Procedural material that animates where this emission glows (trails, primitives, beams). */
        public Builder material(EnergyMaterial value) { material = Objects.requireNonNull(value, "material"); return this; }

        /** Core color (ARGB, alpha ignored) and intensity 0..{@value #MAX_INTENSITY} (linear light; 0 = no core). */
        public Builder core(int argb, float intensity) {
            core = argb;
            coreIntensity = range("core intensity", intensity, 0, MAX_INTENSITY);
            return this;
        }
        /** Core width, fraction 0..1 of the half-width (default 0.3; 1 = the core fills the shape). */
        public Builder coreWidth(float fraction) { coreWidth = range("core width", fraction, 0, 1); return this; }
        /** Core falloff (default SMOOTH). */
        public Builder coreFalloff(Falloff value) { coreFalloff = Objects.requireNonNull(value, "falloff"); return this; }
        /**
         * Halo from the core edge outward: color {@code inner} next to the core, {@code outer} at the halo's end
         * (ARGB, alpha ignored, interpolated in linear light), intensity 0..{@value #MAX_INTENSITY} and
         * {@code spread}, how far past the shape's edge it reaches, in half-widths 0..{@value #MAX_SPREAD} (0 = an
         * inner glow inside the shape; trails widen their geometry by it, beams use their own halo width).
         */
        public Builder halo(int inner, int outer, float intensity, float spread) {
            haloInner = inner; haloOuter = outer;
            haloIntensity = range("halo intensity", intensity, 0, MAX_INTENSITY);
            haloSpread = range("halo spread", spread, 0, MAX_SPREAD);
            return this;
        }
        /** Halo falloff (default GAUSSIAN). */
        public Builder haloFalloff(Falloff value) { haloFalloff = Objects.requireNonNull(value, "falloff"); return this; }
        /** Core and halo falloffs at once. */
        public Builder falloff(Falloff core, Falloff halo) { return coreFalloff(core).haloFalloff(halo); }
        /**
         * Emission of the host's own color (trail gradient, beam halo color, light color), 0..{@value #MAX_INTENSITY}
         * (default 1; 0 = only core and halo glow, the colored interior stays dark for an additive trail).
         */
        public Builder body(float intensity) { body = range("body intensity", intensity, 0, MAX_INTENSITY); return this; }
        /**
         * Emission intensity along the shape: trail age (0 head .. 1 tail) or beam position (0 start .. 1 end),
         * independent of the opacity curve. Without it, the emission follows the host's opacity.
         */
        public Builder along(Trail.Curve curve) { along = Objects.requireNonNull(curve, "curve"); return this; }
        /**
         * Emission multiplier across the shape, 0 = left edge (sweep: base) .. 1 = right edge (sweep: tip); default
         * constant 1. {@code Trail.Curve.linear(.2f, 1)}: a weapon sweep that glows toward the tip.
         */
        public Builder across(Trail.Curve curve) { across = Objects.requireNonNull(curve, "curve"); return this; }
        /** Core offset across the shape, -1 (left edge, sweep base) .. 1 (right edge, sweep tip); default 0. */
        public Builder offset(float value) { offset = range("offset", value, -1, 1); return this; }
        /**
         * Longitudinal tint of core and halo, 1..{@value #MAX_STOPS} ARGB stops evenly spaced along the shape (trail
         * age, beam start to end), interpolated in linear light. White by default.
         */
        public Builder gradient(int... argb) {
            Objects.requireNonNull(argb, "gradient");
            if (argb.length < 1 || argb.length > MAX_STOPS)
                throw new IllegalArgumentException("An emission gradient takes 1.." + MAX_STOPS + " stops");
            gradient = Arrays.copyOf(argb, argb.length);
            return this;
        }
        /**
         * How much of the energy above the displayable range turns into white, 0..1 (default 0): 0 keeps the chosen
         * hue and saturation at any intensity, 1 overexposes to white like a camera.
         */
        public Builder whiteHot(float amount) { whiteHot = range("white-hot", amount, 0, 1); return this; }
        /**
         * Opt-in selective bloom (trails): {@code strength} 0..{@value #MAX_BLOOM} of the emission goes into the
         * engine's shared glow buffer, spread with a {@code radius} 0 (tight) .. 1 (wide). Only effects that ask for it
         * contribute; nothing is allocated while none does. The quality profile scales it (LOW keeps only the analytic
         * halo).
         */
        public Builder bloom(float strength, float radius) {
            bloom = range("bloom strength", strength, 0, MAX_BLOOM);
            bloomRadius = range("bloom radius", radius, 0, 1);
            return this;
        }
        /**
         * Darkens what lies behind the body by {@code amount} (0..1, default 0) before the light is added, for trails
         * and beams: additive light can only brighten, so over a bright daytime sky a saturated neon washes toward
         * white; a little backdrop (0.2..0.5) keeps it saturated and readable without turning it into an opaque
         * ribbon. The halo past the edge never darkens. Ignored by lights and by covering trail blends (their body
         * already covers).
         */
        public Builder backdrop(float amount) { backdrop = range("backdrop", amount, 0, 1); return this; }
        /** What the host's texture controls (default ALPHA). */
        public Builder mask(Mask value) { mask = Objects.requireNonNull(value, "mask"); return this; }
        /** Binds a parameter to a timeline track of the host effect. */
        public Builder track(Param param, String track) {
            Objects.requireNonNull(param, "param");
            if (track == null || !NAME.matcher(track).matches())
                throw new IllegalArgumentException("Invalid track name (expected [a-z0-9_], up to 64): " + track);
            if (tracks.putIfAbsent(param, track) != null)
                throw new IllegalArgumentException("Parameter already bound to a track: " + param);
            return this;
        }

        /** Builds the emission. */
        public Emission build() { return new Emission(this); }

        private static float range(String what, float value, float min, float max) {
            if (!(value >= min && value <= max))
                throw new IllegalArgumentException(what + " must be within " + min + ".." + max);
            return value;
        }
    }
}
