package dev.calamidade_awakening.api.v1;

import java.util.Arrays;

/**
 * Film panels (0.22.x): the screen freezes into comic panels. At up to four ticks of an effect's Timeline each viewer
 * in range keeps a picture of their own screen; later the pictures come back as slanted panels side by side across
 * the screen, each showing its moment where it happened, slide in one after another, hold, and break into shards. It
 * is the "every strike landing at once" beat of the Shooting Star family's convergence scenes. Cosmetic and client
 * side: nothing is sent over the network and the server never waits. Players who turn off motion effects see the
 * panels fade instead of shattering.
 *
 * <pre>{@code
 * Effects.filmPanels(ID, FilmPanels.capture(60, 72, 84).show(90, 50).slant(.12f).shatter(14).range(600).build());
 * }</pre>
 */
public final class FilmPanels {
    /** Most pictures one effect keeps. */
    public static final int MAX_CAPTURES = 4;

    private final int[] captures;
    private final int show, duration, shatter, border, accent;
    private final float slant, gap;
    private final double range;

    private FilmPanels(Builder b) {
        captures = b.captures.clone();
        show = b.show; duration = b.duration; shatter = b.shatter; border = b.border; accent = b.accent;
        slant = b.slant; gap = b.gap; range = b.range;
    }

    /** Pictures taken at these ticks of the effect's Timeline (1..{@value #MAX_CAPTURES}, increasing), one panel each. */
    public static Builder capture(int... ticks) { return new Builder(ticks); }

    /** Ticks at which the pictures are taken, in order. */
    public int[] captures() { return captures.clone(); }
    /** Number of panels. */
    public int count() { return captures.length; }
    /** Tick at which the panels start to come in. */
    public int show() { return show; }
    /** Ticks the panels stay, shattering included. */
    public int duration() { return duration; }
    /** Last ticks of the window during which the panels break apart. */
    public int shatter() { return shatter; }
    /** Colour of the frame around each panel (ARGB). */
    public int border() { return border; }
    /** Colour of the thin line inside the frame (ARGB). */
    public int accent() { return accent; }
    /** Horizontal lean of the panel edges, as a share of the screen width (0..0.3). */
    public float slant() { return slant; }
    /** Gap between panels, as a share of the screen width (0..0.05). */
    public float gap() { return gap; }
    /** Viewers farther than this from the effect, in blocks, take no pictures and see no panels. */
    public double range() { return range; }

    /** Whether the panels are on screen at this local age (ticks since the effect started, partial ticks included). */
    public boolean covers(double age) { return age >= show && age < show + duration; }

    /** Checks the ticks against the effect's Timeline. */
    public void validate(Timeline timeline) {
        if (timeline != null && show + duration > timeline.duration())
            throw new IllegalArgumentException("Film panels exceed the Timeline duration");
    }

    /** Builder of {@link FilmPanels}. */
    public static final class Builder {
        private final int[] captures;
        private int show = -1, duration = 40, shatter = 12, border = 0xff000000, accent = 0xffffffff;
        private float slant = .1f, gap = .012f;
        private double range = 512;

        private Builder(int[] ticks) {
            if (ticks == null || ticks.length < 1 || ticks.length > MAX_CAPTURES)
                throw new IllegalArgumentException("Film panels need 1.." + MAX_CAPTURES + " capture ticks");
            for (int i = 0; i < ticks.length; i++)
                if (ticks[i] < 0 || (i > 0 && ticks[i] <= ticks[i - 1]))
                    throw new IllegalArgumentException("Capture ticks must be >= 0 and increasing: " + Arrays.toString(ticks));
            captures = ticks.clone();
        }

        /** Panels come in at {@code tick} (after the last picture) and stay {@code duration} ticks (10..200). */
        public Builder show(int tick, int duration) {
            if (tick <= captures[captures.length - 1]) throw new IllegalArgumentException("Show the panels after the last picture");
            if (duration < 10 || duration > 200) throw new IllegalArgumentException("Film panels last 10..200 ticks");
            show = tick;
            this.duration = duration;
            return this;
        }

        /** Last ticks of the window spent breaking apart, 0..40 (0 fades them out). */
        public Builder shatter(int ticks) {
            if (ticks < 0 || ticks > 40) throw new IllegalArgumentException("Shatter must be 0..40 ticks");
            shatter = ticks;
            return this;
        }

        /** Frame colour and the thin inner line's colour (ARGB). */
        public Builder border(int frame, int line) {
            border = frame;
            accent = line;
            return this;
        }

        /** Lean of the panel edges, 0..0.3 of the screen width. */
        public Builder slant(float value) {
            if (!(value >= 0 && value <= .3f)) throw new IllegalArgumentException("Slant must be 0..0.3");
            slant = value;
            return this;
        }

        /** Gap between panels, 0..0.05 of the screen width. */
        public Builder gap(float value) {
            if (!(value >= 0 && value <= .05f)) throw new IllegalArgumentException("Gap must be 0..0.05");
            gap = value;
            return this;
        }

        /** Range in blocks, 1..4096. */
        public Builder range(double value) {
            if (!(value >= 1 && value <= 4096)) throw new IllegalArgumentException("Film panel range must be 1..4096");
            range = value;
            return this;
        }

        /** The panels. {@link #show} is required. */
        public FilmPanels build() {
            if (show < 0) throw new IllegalArgumentException("Call show(tick, duration) before build()");
            if (shatter >= duration) throw new IllegalArgumentException("Shatter must be shorter than the window");
            return new FilmPanels(this);
        }
    }
}
