package dev.calamidade_awakening.api.v1;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Persistent sky of a dimension (0.12.0): named {@link State states} (for example {@code calmo}, {@code ameaca},
 * {@code caos}), each with its {@link Sky} layers, an optional {@link Atmosphere} and whether the vanilla sun, moon and
 * sky stay visible, plus the state the dimension starts in. Pure Java, no Minecraft types. Register it for a dimension
 * with {@link SkyProfiles#define} during mod construction, on both sides; change the state on the server with
 * {@link SkyProfiles#setState} (a smooth crossfade over N ticks, synced to every player of the dimension, including
 * those who arrive later, and saved with the world).
 *
 * <pre>{@code
 * static final SkyProfile CEU = SkyProfile.builder()
 *     .state("calmo", SkyProfile.State.builder().layers(Sky.aurora().progress(.4f).build()).build())
 *     .state("ameaca", SkyProfile.State.builder().layers(Sky.body().direction(40, 25).size(36).build())
 *         .atmosphere(Atmosphere.builder().sky(0xff200818, 0xff803040, .7f).build()).build())
 *     .state("caos", SkyProfile.State.builder().layers(Sky.blackHole().direction(0, 30).size(50).build())
 *         .vanillaSun(false).vanillaMoon(false).build())
 *     .initial("calmo")
 *     .build();
 * SkyProfiles.define(ResourceLocation.fromNamespaceAndPath("meumod", "arena"), CEU);
 * }</pre>
 *
 * Layers of a profile have no timeline: they must not read tracks or phases (their spin runs on the world clock).
 * Invalid input throws {@link IllegalArgumentException}.
 */
public final class SkyProfile {
    /** Most states per profile. */
    public static final int MAX_STATES = 16;
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /**
     * One state of a dimension's sky. Immutable.
     */
    public static final class State {
        private final List<Sky> layers;
        private final Atmosphere atmosphere;
        private final boolean vanillaSun, vanillaMoon, vanillaSky;
        private final Backdrop backdrop;
        private final List<StarField> stars;
        private final List<Nebula> nebulae;
        private final List<SkyImage> images;
        private final List<SkyImpostor> impostors;
        private final List<Celestial> celestial;
        private final List<SkyModel> models;
        private final Timeline timeline;
        private final int period;

        private State(StateBuilder b) {
            timeline = b.timeline;
            period = b.period;
            models = List.copyOf(b.models);
            celestial = List.copyOf(b.celestial);
            images = List.copyOf(b.images);
            impostors = List.copyOf(b.impostors);
            backdrop = b.backdrop;
            stars = List.copyOf(b.stars);
            nebulae = List.copyOf(b.nebulae);
            layers = List.copyOf(b.layers);
            atmosphere = b.atmosphere;
            vanillaSun = b.vanillaSun;
            vanillaMoon = b.vanillaMoon;
            vanillaSky = b.vanillaSky;
        }

        /** (0.17.1) The state's looping timeline on the world clock, or null (constant state). */
        public Timeline timeline() { return timeline; }
        /** (0.17.1) Period of the state's timeline, ticks (0 without one). */
        public int period() { return period; }

        /** New state builder: no layers, no atmosphere, vanilla sun, moon and sky visible. */
        public static StateBuilder builder() { return new StateBuilder(); }

        /** Sky layers of this state (at most {@link Sky#MAX_PER_EFFECT}). */
        public List<Sky> layers() { return layers; }
        /** Atmosphere of this state, or null. */
        public Atmosphere atmosphere() { return atmosphere; }
        /** True when the vanilla sun stays visible (false: the sky pass hides it, in any dimension). */
        public boolean vanillaSun() { return vanillaSun; }
        /** True when the vanilla moon stays visible. */
        public boolean vanillaMoon() { return vanillaMoon; }
        /**
         * True when the vanilla sky stays (false: in a dimension whose effects are
         * {@code ProfileSkyEffects}, the game does not draw its sky at all — gradient, sunrise, sun, moon, stars — and the
         * engine paints the gradient of the state's atmosphere, or the vanilla colors, instead).
         */
        public boolean vanillaSky() { return vanillaSky; }
        /** Custom background of this state (0.14.0), or null. */
        public Backdrop backdrop() { return backdrop; }
        /** Star fields of this state (0.14.0; at most {@link StarField#MAX_PER_EFFECT}). */
        public List<StarField> stars() { return stars; }
        /** Nebulae of this state (0.14.0; at most {@link Nebula#MAX_PER_EFFECT}). */
        public List<Nebula> nebulae() { return nebulae; }
        /** Images of this state (0.14.0; at most {@link SkyImage#MAX_PER_EFFECT}). */
        public List<SkyImage> images() { return images; }
        /** Impostors of this state (0.14.0; at most {@link SkyImpostor#MAX_PER_EFFECT}). */
        public List<SkyImpostor> impostors() { return impostors; }
        /** Celestial overrides of this state (0.16.1; at most {@link Celestial#MAX_PER_EFFECT}). */
        public List<Celestial> celestial() { return celestial; }
        /** Sky models of this state (0.17.0; at most {@link SkyModel#MAX_PER_EFFECT}). */
        public List<SkyModel> models() { return models; }
    }

    /** Builder of a {@link State}. */
    public static final class StateBuilder {
        private final java.util.ArrayList<Sky> layers = new java.util.ArrayList<>();
        private Atmosphere atmosphere;
        private boolean vanillaSun = true, vanillaMoon = true, vanillaSky = true;
        private Backdrop backdrop;
        private final java.util.ArrayList<StarField> stars = new java.util.ArrayList<>();
        private final java.util.ArrayList<Nebula> nebulae = new java.util.ArrayList<>();
        private final java.util.ArrayList<SkyImage> images = new java.util.ArrayList<>();
        private final java.util.ArrayList<SkyImpostor> impostors = new java.util.ArrayList<>();
        private final java.util.ArrayList<Celestial> celestial = new java.util.ArrayList<>();
        private final java.util.ArrayList<SkyModel> models = new java.util.ArrayList<>();

        private Timeline timeline;
        private int period;

        private StateBuilder() {}

        /**
         * (0.17.1) Gives the state a looping {@link Timeline} on the world clock (game time modulo {@code periodTicks},
         * 20..2 400 000 ticks), so its objects, layers, backdrop and atmosphere may read that timeline's tracks and
         * phases like an effect's (a pulsing nebula, a model that turns on a schedule). Call it before adding animated
         * objects; their tracks are checked against it.
         */
        public StateBuilder timeline(Timeline value, int periodTicks) {
            if (periodTicks < 20 || periodTicks > 2_400_000) throw new IllegalArgumentException("Period must be within 20..2400000 ticks");
            timeline = Objects.requireNonNull(value, "timeline");
            period = periodTicks;
            return this;
        }

        /**
         * Adds sky models (0.17.0; constant: no tracks nor phases; animations and spin run on the world clock), up to
         * {@link SkyModel#MAX_PER_EFFECT} in total. States crossfade their models like their images.
         */
        public StateBuilder models(SkyModel... values) {
            for (SkyModel model : values) {
                if (Objects.requireNonNull(model).animated() && timeline == null)
                    throw new IllegalArgumentException("The models of a profile cannot read tracks or phases without a state timeline (call timeline first)");
                if (models.size() >= SkyModel.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + SkyModel.MAX_PER_EFFECT + " models per state");
                models.add(model);
            }
            return this;
        }

        /**
         * Adds overrides of the vanilla sun and moon (0.16.1; constant: no tracks nor phase; animated sheets and spin run
         * on the world clock), up to {@link Celestial#MAX_PER_EFFECT} in total. States crossfade their overrides like
         * their layers, so a transition between a vanilla state and a replacing one fades the bodies into each other.
         * Unlike {@link #vanillaSun(boolean)}, which only hides, an override can replace the body; both work in any
         * dimension whose effects draw the vanilla sun and moon, and with {@link #vanillaSky(boolean) vanillaSky(false)}
         * a replacement is still drawn by the engine.
         */
        public StateBuilder celestial(Celestial... values) {
            for (Celestial override : values) {
                if (Objects.requireNonNull(override).animated() && timeline == null)
                    throw new IllegalArgumentException("The celestial overrides of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
                if (celestial.size() >= Celestial.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + Celestial.MAX_PER_EFFECT + " celestial overrides per state");
                celestial.add(override);
            }
            return this;
        }

        /**
         * Adds images (0.14.0; constant: no tracks nor phase; flipbooks play on the world clock), up to
         * {@link SkyImage#MAX_PER_EFFECT} in total. States crossfade their images like their layers.
         */
        public StateBuilder images(SkyImage... values) {
            for (SkyImage image : values) {
                if (Objects.requireNonNull(image).animated() && timeline == null)
                    throw new IllegalArgumentException("The images of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
                if (images.size() >= SkyImage.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + SkyImage.MAX_PER_EFFECT + " images per state");
                images.add(image);
            }
            return this;
        }

        /**
         * Adds impostors (0.14.0; constant: no tracks nor phase; animations play on the world clock), up to
         * {@link SkyImpostor#MAX_PER_EFFECT} in total. States crossfade their impostors like their layers.
         */
        public StateBuilder impostors(SkyImpostor... values) {
            for (SkyImpostor impostor : values) {
                if (Objects.requireNonNull(impostor).animated() && timeline == null)
                    throw new IllegalArgumentException("The impostors of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
                if (impostors.size() >= SkyImpostor.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + SkyImpostor.MAX_PER_EFFECT + " impostors per state");
                impostors.add(impostor);
            }
            return this;
        }

        /**
         * Adds star fields (0.14.0; constant: no tracks nor phase; spin and twinkle run on the world clock), up to
         * {@link StarField#MAX_PER_EFFECT} in total. States crossfade their fields like their layers.
         */
        public StateBuilder stars(StarField... values) {
            for (StarField field : values) {
                if (Objects.requireNonNull(field).animated() && timeline == null)
                    throw new IllegalArgumentException("The star fields of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
                if (stars.size() >= StarField.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + StarField.MAX_PER_EFFECT + " star fields per state");
                stars.add(field);
            }
            return this;
        }

        /**
         * Adds nebulae (0.14.0; constant: no tracks nor phase), up to {@link Nebula#MAX_PER_EFFECT} in total. States
         * crossfade their nebulae like their layers.
         */
        public StateBuilder nebulae(Nebula... values) {
            for (Nebula nebula : values) {
                if (Objects.requireNonNull(nebula).animated() && timeline == null)
                    throw new IllegalArgumentException("The nebulae of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
                if (nebulae.size() >= Nebula.MAX_PER_EFFECT)
                    throw new IllegalArgumentException("At most " + Nebula.MAX_PER_EFFECT + " nebulae per state");
                nebulae.add(nebula);
            }
            return this;
        }

        /**
         * Custom background of the state (0.14.0; constant: no tracks nor phase; its spin runs on the world clock).
         * States crossfade their backgrounds like their layers.
         */
        public StateBuilder backdrop(Backdrop value) {
            if (Objects.requireNonNull(value).animated() && timeline == null)
                throw new IllegalArgumentException("The backdrop of a profile cannot read tracks or a phase without a state timeline (call timeline first)");
            backdrop = value;
            return this;
        }

        /** Adds sky layers (constant: no tracks nor phase), up to {@link Sky#MAX_PER_EFFECT} in total. */
        public StateBuilder layers(Sky... values) {
            for (Sky layer : values) {
                Objects.requireNonNull(layer, "layer");
                if (layer.animated() && timeline == null)
                    throw new IllegalArgumentException("Sky layers of a profile cannot read tracks or phases without a state timeline (call timeline first)");
                layers.add(layer);
            }
            if (layers.size() > Sky.MAX_PER_EFFECT)
                throw new IllegalArgumentException("Expected at most " + Sky.MAX_PER_EFFECT + " layers per state");
            return this;
        }

        /** Atmosphere of the state (constant: no tracks nor phase). */
        public StateBuilder atmosphere(Atmosphere value) {
            if (Objects.requireNonNull(value).animated() && timeline == null)
                throw new IllegalArgumentException("The atmosphere of a profile cannot read tracks or phases without a state timeline (call timeline first)");
            atmosphere = value;
            return this;
        }

        /** Whether the vanilla sun stays visible (true by default). */
        public StateBuilder vanillaSun(boolean visible) { vanillaSun = visible; return this; }
        /** Whether the vanilla moon stays visible (true by default). */
        public StateBuilder vanillaMoon(boolean visible) { vanillaMoon = visible; return this; }
        /** Whether the whole vanilla sky stays (true by default); see {@link State#vanillaSky()}. */
        public StateBuilder vanillaSky(boolean visible) { vanillaSky = visible; return this; }

        /** Immutable state (animated objects checked against the state's timeline). */
        public State build() {
            if (timeline != null) {
                for (Sky l : layers) l.validate(timeline);
                if (atmosphere != null) atmosphere.validate(timeline);
                if (backdrop != null) backdrop.validate(timeline);
                for (StarField f : stars) f.validate(timeline);
                for (Nebula n : nebulae) n.validate(timeline);
                for (SkyImage i : images) i.validate(timeline);
                for (SkyImpostor i : impostors) i.validate(timeline);
                for (Celestial c : celestial) c.validate(timeline);
                for (SkyModel m : models) m.validate(timeline);
            }
            return new State(this);
        }
    }

    private final Map<String, State> states;
    private final String initial;

    private SkyProfile(Builder b) {
        if (b.states.isEmpty()) throw new IllegalArgumentException("A sky profile needs at least one state");
        states = Collections.unmodifiableMap(new LinkedHashMap<>(b.states));
        initial = b.initial != null ? b.initial : b.states.keySet().iterator().next();
        if (!states.containsKey(initial)) throw new IllegalArgumentException("Unknown initial state: " + initial);
    }

    /** New profile builder. */
    public static Builder builder() { return new Builder(); }

    /** States by name, in declaration order. */
    public Map<String, State> states() { return states; }
    /** State the dimension starts in (the first one unless {@link Builder#initial} says otherwise). */
    public String initial() { return initial; }
    /** True when the profile has this state. */
    public boolean has(String state) { return states.containsKey(state); }
    /** A state by name; throws {@link IllegalArgumentException} when unknown. */
    public State state(String name) {
        State s = states.get(name);
        if (s == null) throw new IllegalArgumentException("Unknown sky state: " + name);
        return s;
    }

    /** Builder of a {@link SkyProfile}. */
    public static final class Builder {
        private final Map<String, State> states = new LinkedHashMap<>();
        private String initial;

        private Builder() {}

        /** Adds a named state ({@code [a-z0-9_]}, up to 64 characters), at most {@value #MAX_STATES}. */
        public Builder state(String name, State state) {
            if (name == null || !NAME.matcher(name).matches())
                throw new IllegalArgumentException("Invalid state name (expected [a-z0-9_], up to 64): " + name);
            if (states.putIfAbsent(name, Objects.requireNonNull(state)) != null)
                throw new IllegalArgumentException("Duplicate state: " + name);
            if (states.size() > MAX_STATES) throw new IllegalArgumentException("Expected at most " + MAX_STATES + " states");
            return this;
        }

        /** State the dimension starts in. */
        public Builder initial(String name) {
            initial = Objects.requireNonNull(name);
            return this;
        }

        /** Immutable profile; the initial state must exist. */
        public SkyProfile build() { return new SkyProfile(this); }
    }
}
