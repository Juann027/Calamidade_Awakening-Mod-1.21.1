package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * Title card (0.22.x): a line of on-screen text tied to an effect's Timeline, for naming a skill or a moment the way
 * films and anime do. Letters arrive one after another, rising into place, over a dark veil band, with an optional thin
 * rule, a subtitle and cinema bars; everything fades out at the end. Drawn over the world and under the chat, for each
 * viewer in range. Cosmetic and client side; no new network packet. Text is plain (translation keys are looked up).
 *
 * <pre>{@code
 * Effects.titleCards(ID, TitleCard.at(30, 50).text("vfxsample.title.starfall").subtitle("vfxsample.title.starfall.sub")
 *     .color(0xffffffff).accent(0xffffb040).bars(.12f).build());
 * }</pre>
 */
public final class TitleCard {
    /** Maximum cards per effect. */
    public static final int MAX_PER_EFFECT = 4;

    /** Letter face. DISPLAY is the game font, bold and large; LABEL is the thin Unicode font, spaced out. */
    public enum Face { DISPLAY, LABEL }

    /** Where the card sits on screen. */
    public enum Place { CENTER, LOWER_THIRD, TOP }

    private final int tick, duration, color, accent;
    private final String text, subtitle;
    private final Face face;
    private final Place place;
    private final float scale, tracking, veil, bars, reveal;
    private final boolean rule;
    private final double range;

    private TitleCard(Builder b) {
        tick = b.tick; duration = b.duration; color = b.color; accent = b.accent; text = b.text; subtitle = b.subtitle;
        face = b.face; place = b.place; scale = b.scale; tracking = b.tracking; veil = b.veil; bars = b.bars;
        reveal = b.reveal; rule = b.rule; range = b.range;
    }

    /** Shown from {@code tick} of the effect's Timeline for {@code duration} ticks (10..400). */
    public static Builder at(int tick, int duration) { return new Builder(tick, duration); }

    public int tick() { return tick; }
    public int duration() { return duration; }
    /** Text colour, ARGB. */
    public int color() { return color; }
    /** Colour of the rule and the subtitle, ARGB. */
    public int accent() { return accent; }
    /** Main line: plain text or a translation key. */
    public String text() { return text; }
    /** Second line, or null. */
    public String subtitle() { return subtitle; }
    public Face face() { return face; }
    public Place place() { return place; }
    /** Size of the main line, 1..8 times the interface scale. */
    public float scale() { return scale; }
    /** Extra space between letters, in letter widths, 0..2. */
    public float tracking() { return tracking; }
    /** Darkness of the band behind the text, 0..1. */
    public float veil() { return veil; }
    /** Height of each cinema bar, 0..0.2 of the screen. */
    public float bars() { return bars; }
    /** Seconds for the letters to arrive, 0..3. */
    public float reveal() { return reveal; }
    /** Whether a thin rule is drawn between the lines. */
    public boolean rule() { return rule; }
    public double range() { return range; }

    /** 0..1 visibility at this local age, with a short fade in and a longer fade out. */
    public float weight(double age) {
        double t = age - tick;
        if (t < 0 || t >= duration) return 0;
        double in = Math.min(1, t / 3), out = Math.min(1, (duration - t) / Math.min(12, duration * .3));
        return (float) Math.max(0, Math.min(in, out));
    }

    public void validate(Timeline timeline) {
        if (timeline != null && tick + duration > timeline.duration())
            throw new IllegalArgumentException("Title card exceeds the Timeline duration");
    }

    public static final class Builder {
        private final int tick, duration;
        private int color = 0xffffffff, accent = 0xffffc860;
        private String text = "", subtitle;
        private Face face = Face.DISPLAY;
        private Place place = Place.CENTER;
        private float scale = 4, tracking = .25f, veil = .55f, bars, reveal = .6f;
        private boolean rule = true;
        private double range = 256;

        private Builder(int tick, int duration) {
            if (tick < 0 || duration < 10 || duration > 400) throw new IllegalArgumentException("Title card needs tick >= 0 and 10..400 ticks");
            this.tick = tick;
            this.duration = duration;
        }

        public Builder text(String value) { text = Objects.requireNonNull(value); return this; }
        public Builder subtitle(String value) { subtitle = value; return this; }
        public Builder face(Face value) { face = Objects.requireNonNull(value); return this; }
        public Builder place(Place value) { place = Objects.requireNonNull(value); return this; }
        public Builder color(int argb) { color = argb; return this; }
        public Builder accent(int argb) { accent = argb; return this; }
        public Builder scale(float value) { scale = bound(value, 1, 8, "scale"); return this; }
        public Builder tracking(float value) { tracking = bound(value, 0, 2, "tracking"); return this; }
        public Builder veil(float value) { veil = bound(value, 0, 1, "veil"); return this; }
        public Builder bars(float value) { bars = bound(value, 0, .2f, "bars"); return this; }
        public Builder reveal(float seconds) { reveal = bound(seconds, 0, 3, "reveal"); return this; }
        public Builder rule(boolean value) { rule = value; return this; }
        public Builder range(double value) {
            if (!(value >= 1 && value <= 4096)) throw new IllegalArgumentException("Title card range must be 1..4096");
            range = value;
            return this;
        }

        public TitleCard build() {
            if (text.isBlank()) throw new IllegalArgumentException("Title card needs text");
            return new TitleCard(this);
        }

        private static float bound(float value, float min, float max, String name) {
            if (!(value >= min && value <= max)) throw new IllegalArgumentException("Title card " + name + " must be " + min + ".." + max);
            return value;
        }
    }
}
