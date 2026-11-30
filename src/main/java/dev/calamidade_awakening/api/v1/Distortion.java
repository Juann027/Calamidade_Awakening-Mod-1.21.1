package dev.calamidade_awakening.api.v1;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Depth-aware native spatial distortion. Regions can follow Points or use normalized screen coordinates.
 * Registered with {@link Effects#distortions}; evaluated on the instance's client Timeline without new packets.
 */
public final class Distortion {
    /** Maximum registered distortions per effect. */
    public static final int MAX_PER_EFFECT=8;
    /** Analytic refraction/warping mode. */
    public enum Mode {
        /** Pulsed radial shock front. */ SHOCKWAVE,
        /** Animated heat-style refraction. */ HEAT,
        /** Signed radial compression or expansion. */ RADIAL,
        /** Oscillating rings. */ RIPPLE,
        /** Tangential swirl. */ VORTEX,
        /** Displacement along a defined angle. */ DIRECTIONAL,
        /** Inward gravitational warp. */ GRAVITY,
        /** Local color-channel displacement. */ CHROMATIC
    }
    /** Parameters that can be driven by Timeline tracks. */
    public enum Param {
        /** Signed displacement strength. */ STRENGTH,
        /** Region size. */ RADIUS,
        /** Edge falloff exponent. */ FALLOFF,
        /** Direction in degrees. */ DIRECTION,
        /** Spatial cycles. */ FREQUENCY,
        /** Animation cycles per second. */ SPEED,
        /** Phase offset in turns. */ PHASE,
        /** Turbulence weight. */ NOISE,
        /** Color separation weight. */ CHROMATIC
    }
    /**
     * Sampled parameters.
     * @param strength signed displacement, -1..1
     * @param radius blocks or screen heights
     * @param falloff edge power, .1..8
     * @param direction angle in degrees
     * @param frequency spatial cycles, 0..64
     * @param speed cycles per second
     * @param phase phase in turns
     * @param noise turbulence, 0..1
     * @param chromatic color separation, 0..1
     */
    public record State(float strength, float radius, float falloff, float direction, float frequency,
                        float speed, float phase, float noise, float chromatic) {}

    private final Mode mode;
    private final ScreenRegion region;
    private final float strength, falloff, direction, frequency, speed, phase, noise, chromatic;
    private final Map<Param,String> tracks;
    private final String weightPhase;

    private Distortion(Builder b) {
        mode=b.mode; region=b.region; strength=b.strength; falloff=b.falloff; direction=b.direction;
        frequency=b.frequency; speed=b.speed; phase=b.phase; noise=b.noise; chromatic=b.chromatic;
        tracks=Map.copyOf(b.tracks); weightPhase=b.weightPhase;
    }
    /** Creates a configurable distortion for a region. */
    public static Builder builder(Mode mode, ScreenRegion region) { return new Builder(mode,region); }
    /** Effect mode. */
    public Mode mode() { return mode; }
    /** Region, with world anchors resolved by the engine. */
    public ScreenRegion region() { return region; }
    /** Validates all Timeline references at registration. */
    public void validate(Timeline timeline) {
        if (weightPhase != null && (timeline == null || !timeline.hasPhase(weightPhase)))
            throw new IllegalArgumentException("Unknown distortion phase: " + weightPhase);
        for (String name:tracks.values())
            if (timeline == null || !timeline.hasTrack(name)) throw new IllegalArgumentException("Unknown distortion track: " + name);
    }
    /** Resolves the current effect parameters, with finite clamping to the documented bounds. */
    public State sample(Timeline.Sampler t) {
        float weight=weightPhase == null ? 1 : t.weight(weightPhase);
        return new State(get(t,Param.STRENGTH,strength,-1,1)*weight,
            get(t,Param.RADIUS,region.radius(),region.world()?.01f:.001f,region.world()?512:2),
            get(t,Param.FALLOFF,falloff,.1f,8),get(t,Param.DIRECTION,direction,-3600,3600),
            get(t,Param.FREQUENCY,frequency,0,64),get(t,Param.SPEED,speed,-32,32),
            get(t,Param.PHASE,phase,-3600,3600),get(t,Param.NOISE,noise,0,1),
            get(t,Param.CHROMATIC,chromatic,0,1));
    }
    private float get(Timeline.Sampler t, Param param, float fallback, float min, float max) {
        String name=tracks.get(param);
        float v=name == null ? fallback : t.value(name);
        return Float.isFinite(v) ? Math.clamp(v,min,max) : fallback;
    }

    /** Builder for native spatial distortion. */
    public static final class Builder {
        private final Mode mode;
        private final ScreenRegion region;
        private final EnumMap<Param,String> tracks=new EnumMap<>(Param.class);
        private String weightPhase;
        private float strength=.5f, falloff=1, direction, frequency=3, speed=1, phase, noise, chromatic;
        private Builder(Mode mode,ScreenRegion region) {
            this.mode=Objects.requireNonNull(mode); this.region=Objects.requireNonNull(region);
        }
        /** Signed displacement strength, -1..1. */
        public Builder strength(float value) { strength=ScreenRegion.bounded(value,-1,1); return this; }
        /** Edge falloff exponent, .1..8. */
        public Builder falloff(float value) { falloff=ScreenRegion.bounded(value,.1f,8); return this; }
        /** Direction in screen-plane degrees, -3600..3600. */
        public Builder direction(float value) { direction=ScreenRegion.bounded(value,-3600,3600); return this; }
        /** Spatial frequency across the region, 0..64 cycles. */
        public Builder frequency(float value) { frequency=ScreenRegion.bounded(value,0,64); return this; }
        /** Animation speed in cycles per second, -32..32. */
        public Builder speed(float value) { speed=ScreenRegion.bounded(value,-32,32); return this; }
        /** Phase offset in turns, -3600..3600. */
        public Builder phase(float value) { phase=ScreenRegion.bounded(value,-3600,3600); return this; }
        /** Turbulence strength, 0..1. */
        public Builder noise(float value) { noise=ScreenRegion.bounded(value,0,1); return this; }
        /** Local chromatic displacement, 0..1. */
        public Builder chromatic(float value) { chromatic=ScreenRegion.bounded(value,0,1); return this; }
        /** Timeline parameter track (same units as the parameter). */
        public Builder track(Param param,String name) { tracks.put(Objects.requireNonNull(param),Objects.requireNonNull(name)); return this; }
        /** Timeline phase multiplying strength. */
        public Builder weightPhase(String name) { weightPhase=Objects.requireNonNull(name); return this; }
        /** Builds the immutable distortion. */
        public Distortion build() { return new Distortion(this); }
    }
}
