package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * Immutable native impact grading, authored by the addon and sampled on its Timeline. Palette colors are ARGB
 * (RGB used), darkest to brightest. Use {@link Effects#impactFrames} for registered frames or the client post hook
 * to request a style at a dynamic weight. Existing Effects.Impact remains the simple timed accent.
 */
public final class ImpactFrame {
    /**
     * Maximum registered styles per effect (0.22.x: 32, was 8), enough for a strobe of one-tick frames on each of
     * several blows. The client still layers at most 4 at once, by weight.
     */
    public static final int MAX_PER_EFFECT = 32;
    private final ScreenRegion region;
    private final int[] palette;
    private final float paletteMix, threshold, softness, contour, invert, halftone, streaks, exposure, contrast, flash,
        intensity;
    private final int bands, flashColor, tick, duration;
    private final String phase, track;

    private ImpactFrame(Builder b) {
        region=b.region; palette=b.palette.clone(); paletteMix=b.paletteMix; threshold=b.threshold;
        softness=b.softness; contour=b.contour; invert=b.invert; halftone=b.halftone; streaks=b.streaks;
        exposure=b.exposure; contrast=b.contrast; flash=b.flash; intensity=b.intensity;
        bands=b.bands; flashColor=b.flashColor; tick=b.tick; duration=b.duration; phase=b.phase; track=b.track;
    }
    /** Start an effect style with a configurable two-color palette. */
    public static Builder builder() { return new Builder(); }
    /** Region to grade. */
    public ScreenRegion region() { return region; }
    /** Number of colors, 2..4. */
    public int colors() { return palette.length; }
    /** Palette color at index, darkest to brightest. */
    public int color(int index) { return palette[index]; }
    /** Palette blend, 0..1. */
    public float paletteMix() { return paletteMix; }
    /** Luminance split, 0..1. */
    public float threshold() { return threshold; }
    /** Palette threshold softness, 0..0.5. */
    public float softness() { return softness; }
    /** Contour strength, 0..1. */
    public float contour() { return contour; }
    /** Inversion weight, 0..1. */
    public float invert() { return invert; }
    /** Halftone strength, 0..1. */
    public float halftone() { return halftone; }
    /** Radial streak strength, 0..1. */
    public float streaks() { return streaks; }
    /** Exposure in stops, -4..4. */
    public float exposure() { return exposure; }
    /** Extra contrast, 0..2. */
    public float contrast() { return contrast; }
    /** Flash strength, 0..1. */
    public float flash() { return flash; }
    /** Flash color in ARGB. */
    public int flashColor() { return flashColor; }
    /** Posterization levels, 0 disables, 2..16 otherwise. */
    public int bands() { return bands; }

    /** Validates references when registered through Effects. */
    public void validate(Timeline timeline) {
        if (phase != null && (timeline == null || !timeline.hasPhase(phase)))
            throw new IllegalArgumentException("Unknown impact phase: " + phase);
        if (track != null && (timeline == null || !timeline.hasTrack(track)))
            throw new IllegalArgumentException("Unknown impact track: " + track);
        if (tick >= 0 && timeline != null && tick + duration > timeline.duration())
            throw new IllegalArgumentException("Impact timing exceeds Timeline duration");
    }

    /** Current strength from constant intensity, phase, track and optional linear timed pulse. */
    public float weight(Timeline.Sampler sampler, double age) {
        float weight = intensity;
        if (phase != null) weight *= sampler.weight(phase);
        if (track != null) weight *= sampler.value(track);
        if (tick >= 0) {
            double elapsed = age - tick;
            if (elapsed < 0 || elapsed >= duration) return 0;
            weight *= 1 - (float)(elapsed / duration);
        }
        return Math.clamp(weight, 0, 1);
    }

    /** Builder for native impact grades. */
    public static final class Builder {
        private ScreenRegion region=ScreenRegion.fullscreen();
        private int[] palette={0xff101021, 0xfff6f7ff};
        private float paletteMix=1, threshold=.5f, softness=.04f, contour, invert, halftone, streaks, exposure, contrast,
            flash, intensity=1;
        private int bands, flashColor=0xffffffff, tick=-1, duration=1;
        private String phase, track;
        private Builder() {}
        /** Fullscreen or localized grade region. */
        public Builder region(ScreenRegion region) { this.region=Objects.requireNonNull(region); return this; }
        /** 2..4 palette colors, darkest to brightest, ARGB. */
        public Builder palette(int... colors) {
            if (colors == null || colors.length < 2 || colors.length > 4)
                throw new IllegalArgumentException("Expected 2..4 impact colors");
            palette=colors.clone(); return this;
        }
        /** Palette blend, 0..1 (0 keeps ordinary colors). */
        public Builder paletteMix(float value) { paletteMix=unit(value); return this; }
        /** Luminance threshold and transition softness, 0..1 and 0..0.5. */
        public Builder threshold(float value, float softness) {
            threshold=unit(value); this.softness=ScreenRegion.bounded(softness,0,.5f); return this;
        }
        /** Posterization levels, 0 disables or 2..16 levels. */
        public Builder posterize(int levels) {
            if (levels != 0 && (levels < 2 || levels > 16)) throw new IllegalArgumentException("Posterization levels");
            bands=levels; return this;
        }
        /** Inversion, 0..1. */
        public Builder invert(float value) { invert=unit(value); return this; }
        /** Contour emphasis, 0..1. */
        public Builder contour(float value) { contour=unit(value); return this; }
        /** Halftone pattern strength, 0..1. */
        public Builder halftone(float value) { halftone=unit(value); return this; }
        /** Radial animated speed lines, 0..1. */
        public Builder streaks(float value) { streaks=unit(value); return this; }
        /** Exposure in stops, -4..4. */
        public Builder exposure(float value) { exposure=ScreenRegion.bounded(value,-4,4); return this; }
        /** Extra contrast, 0..2. */
        public Builder contrast(float value) { contrast=ScreenRegion.bounded(value,0,2); return this; }
        /** Colored flash, ARGB and strength 0..1. */
        public Builder flash(int color, float value) { flashColor=color; flash=unit(value); return this; }
        /** Overall strength, 0..1. */
        public Builder intensity(float value) { intensity=unit(value); return this; }
        /** Optional phase name to multiply by its Timeline envelope. */
        public Builder phase(String name) { phase=Objects.requireNonNull(name); return this; }
        /** Optional strength track name. */
        public Builder track(String name) { track=Objects.requireNonNull(name); return this; }
        /** Optional linear timed pulse, start in ticks, duration 1..1200 ticks. */
        public Builder timing(int tick, int duration) {
            if (tick < 0 || duration < 1 || duration > 1200 || tick > Effects.MAX_TICKS-duration)
                throw new IllegalArgumentException("Invalid impact frame timing");
            this.tick=tick; this.duration=duration; return this;
        }
        /** Builds the immutable style. */
        public ImpactFrame build() { return new ImpactFrame(this); }
        private static float unit(float value) { return ScreenRegion.bounded(value,0,1); }
    }
}
