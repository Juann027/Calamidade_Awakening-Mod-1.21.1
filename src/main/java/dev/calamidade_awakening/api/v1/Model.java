package dev.calamidade_awakening.api.v1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A reusable three-dimensional model asset (0.17.0): Blockbench-authored geometry, its textures as material groups and
 * its animation clips, independent of where it is shown. Pure Java, immutable. The sky shows it with {@link SkyModel};
 * the same asset is meant to be shown later in synthetic cinematic and near-world spaces, so nothing here is sky-specific.
 *
 * <p><b>Resources.</b> A Bedrock / GeckoLib style geometry ({@code assets/<ns>/<path>.geo.json}, format 1.12.0 or later,
 * or the legacy 1.8.0 / 1.10.0 shape) and optionally an animation file ({@code .animation.json}, format 1.8.0), both
 * exported by Blockbench ("Bedrock Entity" or "GeckoLib Animated Model" projects: File → Export → Bedrock Geometry /
 * Animations). Resource packs can replace them; they are read on a worker the first time a model is shown, re-read
 * after a resource reload, and a missing or invalid file is logged once (the model then shows its fallback, if any).
 * The supported subset is documented in {@code docs/MODELS-0.17.0.md}.
 *
 * <p><b>Materials.</b> Every bone uses the first {@link Material} whose {@link Material.Builder#bones bones} name it
 * (exact, or a prefix ending in {@code *}), else its parent's, else the base material
 * ({@link Builder#texture texture}, {@link Builder#filter filter}). One draw call per material group and visible
 * instance; keep groups few.
 *
 * <pre>{@code
 * static final Model STATION = Model.of("mymod:geo/station.geo.json")
 *     .texture("mymod:textures/sky/station.png")
 *     .animations("mymod:animations/station.animation.json")
 *     .material(Model.Material.builder().bones("lights", "beacon_*").emissive("mymod:textures/sky/station_glow.png")
 *         .emission(0xFFFFE0A0, 2).build())
 *     .build();
 * }</pre>
 *
 * <p>Declare models once ({@code static final}): the client caches one loaded asset per {@code Model} instance.
 *
 * Invalid input throws {@link IllegalArgumentException}.
 */
public final class Model {
    /** Most material groups per model (the base material included). */
    public static final int MAX_MATERIALS = 8;
    /** Largest emission intensity (linear light). */
    public static final float MAX_EMISSION = 16;
    static final Pattern RESOURCE = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern BONE = Pattern.compile("[A-Za-z0-9_.\\-]{1,64}\\*?");

    /** How a material's surface covers what is behind it. */
    public enum Surface {
        /** Fully opaque (texture alpha ignored). */
        OPAQUE,
        /** Opaque where the texture alpha is at least 0.5, see-through elsewhere (leaves, grids, antennas). */
        CUTOUT,
        /**
         * Blended by the texture alpha times {@link Material.Builder#opacity opacity}; drawn after the opaque groups of
         * the same model, depth-tested but not written, without per-face sorting (keep translucent parts simple).
         */
        TRANSLUCENT
    }

    /** One material group: textures, filtering, surface, lighting response and emission. */
    public static final class Material {
        private final String texture, emissive;
        private final SkyImage.Filter filter;
        private final Surface surface;
        private final boolean lit;
        private final int tint, emissionColor;
        private final float emission, opacity;
        private final List<String> bones;

        private Material(Builder b) {
            texture = b.texture; emissive = b.emissive; filter = b.filter; surface = b.surface; lit = b.lit; tint = b.tint;
            emissionColor = b.emissionColor; emission = b.emission; opacity = b.opacity; bones = List.copyOf(b.bones);
        }

        /** A new material; without {@link Builder#texture} it uses the model's base texture. */
        public static Builder builder() { return new Builder(); }

        /** Albedo texture resource, or null for the model's base texture. */
        public String texture() { return texture; }
        /** Emissive map resource (its color is added unlit), or null. */
        public String emissive() { return emissive; }
        /** Texture filtering (null: the model's). */
        public SkyImage.Filter filter() { return filter; }
        /** Surface mode. */
        public Surface surface() { return surface; }
        /** True when directional and ambient light shade the albedo; false shows the texture at full brightness. */
        public boolean lit() { return lit; }
        /** Tint multiplied with the albedo, ARGB (alpha unused). */
        public int tint() { return tint; }
        /** Emission color, ARGB (alpha unused). */
        public int emissionColor() { return emissionColor; }
        /**
         * Emission intensity, 0..{@value Model#MAX_EMISSION}: multiplies the {@link #emissive() emissive map}, or the
         * albedo itself when there is no map (the whole group glows).
         */
        public float emission() { return emission; }
        /** Opacity multiplier of {@link Surface#TRANSLUCENT} groups, 0..1. */
        public float opacity() { return opacity; }
        /** Bone names (or prefixes ending in {@code *}) this material applies to; empty for the base material. */
        public List<String> bones() { return bones; }

        /** True when {@code bone} is named by this material. */
        public boolean appliesTo(String bone) {
            for (String b : bones) {
                if (b.endsWith("*") ? bone.startsWith(b.substring(0, b.length() - 1)) : bone.equals(b)) return true;
            }
            return false;
        }

        /** Builder of a {@link Material}. */
        public static final class Builder {
            private String texture, emissive;
            private SkyImage.Filter filter;
            private Surface surface = Surface.OPAQUE;
            private boolean lit = true;
            private int tint = 0xFFFFFFFF, emissionColor = 0xFFFFFFFF;
            private float emission, opacity = 1;
            private final List<String> bones = new ArrayList<>();

            private Builder() {}

            /** Albedo texture, {@code "namespace:path.png"} (default: the model's base texture). */
            public Builder texture(String value) { texture = resource("texture", value); return this; }

            /** Emissive map, {@code "namespace:path.png"}, added unlit times {@link #emission}. */
            public Builder emissive(String value) { emissive = resource("emissive texture", value); return this; }

            /** Texture filtering of this group (default: the model's). */
            public Builder filter(SkyImage.Filter value) { filter = Objects.requireNonNull(value, "filter"); return this; }

            /** Surface mode (default {@link Surface#OPAQUE}). */
            public Builder surface(Surface value) { surface = Objects.requireNonNull(value, "surface"); return this; }

            /** Whether light shades this group (default true; false = full brightness, as an unlit sign or a screen). */
            public Builder lit(boolean value) { lit = value; return this; }

            /** Tint multiplied with the albedo, ARGB (default white). */
            public Builder tint(int argb) { tint = argb; return this; }

            /** Emission color and intensity 0..{@value Model#MAX_EMISSION} (default white, 0 = none). */
            public Builder emission(int argb, float intensity) {
                if (!Float.isFinite(intensity) || intensity < 0 || intensity > MAX_EMISSION)
                    throw new IllegalArgumentException("Expected emission intensity in [0, " + MAX_EMISSION + "]");
                emissionColor = argb;
                emission = intensity;
                return this;
            }

            /** Opacity of a {@link Surface#TRANSLUCENT} group, 0..1 (default 1). */
            public Builder opacity(float value) { opacity = SkyImage.unit("opacity", value); return this; }

            /** Bones this material applies to: exact names or prefixes ending in {@code *} (children inherit). */
            public Builder bones(String... names) {
                for (String n : Objects.requireNonNull(names, "bones")) {
                    if (n == null || !BONE.matcher(n).matches())
                        throw new IllegalArgumentException("Bad bone name (letters, digits, _ . -, up to 64, optional trailing *): " + n);
                    bones.add(n);
                }
                return this;
            }

            /** Immutable material. */
            public Material build() { return new Material(this); }
        }
    }

    private final String geometry, identifier, texture, animations;
    private final SkyImage.Filter filter;
    private final List<Material> materials;

    private Model(Builder b) {
        geometry = b.geometry; identifier = b.identifier; texture = b.texture; animations = b.animations; filter = b.filter;
        materials = Collections.unmodifiableList(new ArrayList<>(b.materials));
    }

    /**
     * A model from a geometry resource {@code "namespace:path/name.geo.json"} (under {@code assets/<namespace>/}).
     */
    public static Builder of(String geometry) { return new Builder(resource("geometry", geometry)); }

    /** Geometry resource, {@code "namespace:path"}. */
    public String geometry() { return geometry; }
    /** Geometry identifier inside a multi-geometry file ({@code geometry.name} or {@code name}), or null for the first. */
    public String identifier() { return identifier; }
    /** Base texture resource. */
    public String texture() { return texture; }
    /** Animation resource, or null. */
    public String animations() { return animations; }
    /** Base texture filtering. */
    public SkyImage.Filter filter() { return filter; }
    /** Extra material groups, in priority order (the base material is implicit). */
    public List<Material> materials() { return materials; }
    /** Material groups including the base one (index 0 is the base). */
    public int groups() { return materials.size() + 1; }

    /** Material group of a bone name, ignoring parents: 1 + the first material naming it, else 0 (inherit). */
    public int groupOf(String bone) {
        for (int i = 0; i < materials.size(); i++) if (materials.get(i).appliesTo(bone)) return i + 1;
        return 0;
    }

    /** Resolved albedo texture of a group (0 = base). */
    public String textureOf(int group) {
        if (group <= 0 || group > materials.size()) return texture;
        String t = materials.get(group - 1).texture();
        return t != null ? t : texture;
    }

    /** Resolved filter of a group (0 = base). */
    public SkyImage.Filter filterOf(int group) {
        if (group <= 0 || group > materials.size()) return filter;
        SkyImage.Filter f = materials.get(group - 1).filter();
        return f != null ? f : filter;
    }

    /** Short description for logs. */
    @Override public String toString() { return "Model[" + geometry + (identifier == null ? "" : "#" + identifier) + "]"; }

    static String resource(String what, String value) {
        Objects.requireNonNull(value, what);
        if (!RESOURCE.matcher(value).matches())
            throw new IllegalArgumentException("Expected a " + what + " resource like \"namespace:path/file\": " + value);
        return value;
    }

    /** Builder of a {@link Model}. */
    public static final class Builder {
        private final String geometry;
        private String identifier, texture, animations;
        private SkyImage.Filter filter = SkyImage.Filter.PIXEL;
        private final List<Material> materials = new ArrayList<>();

        private Builder(String geometry) { this.geometry = geometry; }

        /** Picks one geometry of a multi-geometry file by identifier ({@code geometry.name} or {@code name}). */
        public Builder identifier(String value) {
            Objects.requireNonNull(value, "identifier");
            if (!value.matches("[a-z0-9_.:-]{1,128}")) throw new IllegalArgumentException("Bad geometry identifier: " + value);
            identifier = value;
            return this;
        }

        /** Base texture, {@code "namespace:path.png"} (required). */
        public Builder texture(String value) { texture = resource("texture", value); return this; }

        /** Animation file, {@code "namespace:path.animation.json"} (optional). */
        public Builder animations(String value) { animations = resource("animations", value); return this; }

        /**
         * Base texture filtering (default {@link SkyImage.Filter#PIXEL}: crisp Minecraft-style texels; SMOOTH for
         * painted textures, with mipmaps).
         */
        public Builder filter(SkyImage.Filter value) { filter = Objects.requireNonNull(value, "filter"); return this; }

        /** Adds a material group (up to {@value #MAX_MATERIALS} including the base material). */
        public Builder material(Material value) {
            if (materials.size() + 1 >= MAX_MATERIALS) throw new IllegalArgumentException("At most " + MAX_MATERIALS + " material groups");
            Objects.requireNonNull(value, "material");
            if (value.bones().isEmpty()) throw new IllegalArgumentException("An extra material must name its bones");
            materials.add(value);
            return this;
        }

        /** Immutable model. Throws when no base texture was set. */
        public Model build() {
            if (texture == null) throw new IllegalArgumentException("A model needs a base texture");
            return new Model(this);
        }
    }

    /**
     * Playback of one animation clip on a model instance (0.17.0): clip name, mode, speed, time offset, and optionally a
     * timeline track that drives the clip time or a phase that fades its contribution. Pure and placement-independent.
     * Up to {@link SkyModel#MAX_ANIMATIONS} play at once; rotations and positions add, scales multiply.
     *
     * <pre>{@code
     * Model.Animation.loop("spin").speed(.5f)        // loops at half speed
     * Model.Animation.once("deploy").offset(-2)      // starts 2 s after the instance
     * Model.Animation.hold("open").timeTrack("open_t") // the timeline's "open_t" track (seconds) is the clip time
     * }</pre>
     */
    public static final class Animation {
        /** Largest playback speed magnitude. */
        public static final float MAX_SPEED = 16;

        /** How the clip plays past its end. */
        public enum Mode {
            /** As the file says ({@code loop}: true, false or hold_on_last_frame). */
            FILE,
            /** Wraps around. */
            LOOP,
            /** Plays once, then the clip no longer contributes. */
            ONCE,
            /** Plays once and holds the last frame. */
            HOLD
        }

        private final String clip;
        private final Mode mode;
        private final float speed, offset, weight;
        private final String timeTrack, weightPhase;

        private Animation(Builder b) {
            clip = b.clip; mode = b.mode; speed = b.speed; offset = b.offset; weight = b.weight; timeTrack = b.timeTrack;
            weightPhase = b.weightPhase;
        }

        /** Plays {@code clip} with the file's loop mode. */
        public static Builder play(String clip) { return new Builder(clip, Mode.FILE); }
        /** Loops {@code clip}. */
        public static Builder loop(String clip) { return new Builder(clip, Mode.LOOP); }
        /** Plays {@code clip} once. */
        public static Builder once(String clip) { return new Builder(clip, Mode.ONCE); }
        /** Plays {@code clip} once and holds its last frame. */
        public static Builder hold(String clip) { return new Builder(clip, Mode.HOLD); }

        /** Clip name: the full name ({@code animation.station.spin}) or its last dotted part ({@code spin}). */
        public String clip() { return clip; }
        /** Mode. */
        public Mode mode() { return mode; }
        /** Speed multiplier (negative plays backward), −16..16. */
        public float speed() { return speed; }
        /** Seconds added to the clock before the speed (negative delays the start). */
        public float offset() { return offset; }
        /** Constant weight 0..1. */
        public float weight() { return weight; }
        /** Timeline track whose value (seconds) is the clip time, or null for the clock. */
        public String timeTrack() { return timeTrack; }
        /** Timeline phase whose weight multiplies {@link #weight()}, or null. */
        public String weightPhase() { return weightPhase; }

        /** Clip time in seconds for a clock in seconds (before the loop mode), from the clock or the time track. */
        public double time(double clockSeconds, Timeline.Sampler timeline) {
            if (timeTrack != null && timeline != null) return timeline.value(timeTrack);
            return (clockSeconds + offset) * speed;
        }

        /** Effective weight with the phase, 0..1. */
        public float weight(Timeline.Sampler timeline) {
            float w = weight;
            if (weightPhase != null && timeline != null) w *= timeline.weight(weightPhase);
            return Math.clamp(w, 0f, 1f);
        }

        /** Readable form. */
        @Override public String toString() { return mode.name().toLowerCase(java.util.Locale.ROOT) + "(" + clip + ")"; }

        /** Builder of an {@link Animation}. */
        public static final class Builder {
            private final String clip;
            private final Mode mode;
            private float speed = 1, offset, weight = 1;
            private String timeTrack, weightPhase;

            private Builder(String clip, Mode mode) {
                Objects.requireNonNull(clip, "clip");
                if (!clip.matches("[A-Za-z0-9_.\\-]{1,128}")) throw new IllegalArgumentException("Bad clip name: " + clip);
                this.clip = clip;
                this.mode = mode;
            }

            /** Speed multiplier, −{@value Animation#MAX_SPEED}..{@value Animation#MAX_SPEED} (default 1). */
            public Builder speed(float value) {
                if (!Float.isFinite(value) || Math.abs(value) > MAX_SPEED) throw new IllegalArgumentException("Expected speed within ±" + MAX_SPEED);
                speed = value;
                return this;
            }

            /** Seconds added to the clock, ±3600 (default 0; negative delays, positive starts mid-clip). */
            public Builder offset(float seconds) {
                if (!Float.isFinite(seconds) || Math.abs(seconds) > 3600) throw new IllegalArgumentException("Expected offset within ±3600 s");
                offset = seconds;
                return this;
            }

            /** Constant weight 0..1 (default 1). */
            public Builder weight(float value) { weight = SkyImage.unit("weight", value); return this; }

            /** The clip time comes from this timeline track, in seconds (effects only). */
            public Builder timeTrack(String track) { timeTrack = SkyImage.name("track", track); return this; }

            /** Multiplies the weight by a timeline phase's weight (effects only). */
            public Builder weightPhase(String phase) { weightPhase = SkyImage.name("phase", phase); return this; }

            /** Immutable playback. */
            public Animation build() { return new Animation(this); }
        }
    }
}
