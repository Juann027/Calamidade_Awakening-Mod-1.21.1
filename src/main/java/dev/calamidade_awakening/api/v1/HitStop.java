package dev.calamidade_awakening.api.v1;

/**
 * Hit-stop (0.22.x): for a short window of an effect's Timeline, each viewer in range sees the world held still and
 * stepping at a low frame rate, drained of colour, while the interface and the hand stay live. It is the beat after a
 * big hit in anime and fighting games. Cosmetic and client side: the game keeps running, nothing is sent over the
 * network and the server never waits. Players who turn off motion effects never see it.
 *
 * <pre>{@code
 * Effects.hitStop(ID, HitStop.at(40, 8).fps(12).desaturate(.8f).range(400).build());
 * }</pre>
 */
public final class HitStop {
    private final int tick, duration;
    private final float fps, desaturate;
    private final double range;

    private HitStop(Builder b) {
        tick = b.tick; duration = b.duration; fps = b.fps; desaturate = b.desaturate; range = b.range;
    }

    /** Starts at {@code tick} of the effect's Timeline and lasts {@code duration} ticks (1..40). */
    public static Builder at(int tick, int duration) { return new Builder(tick, duration); }

    /** First tick. */
    public int tick() { return tick; }
    /** Length in ticks. */
    public int duration() { return duration; }
    /** Frames shown per second while held, 1..30. */
    public float fps() { return fps; }
    /** Colour drained while held, 0..1. */
    public float desaturate() { return desaturate; }
    /** Viewers farther than this from the effect, in blocks, do not see it. */
    public double range() { return range; }

    /** Whether the hold covers this local age (ticks since the effect started, partial ticks included). */
    public boolean covers(double age) { return age >= tick && age < tick + duration; }

    /** Checks the window against the effect's Timeline. */
    public void validate(Timeline timeline) {
        if (timeline != null && tick + duration > timeline.duration())
            throw new IllegalArgumentException("Hit-stop exceeds the Timeline duration");
    }

/** Builder of a {@link HitStop}. */
    public static final class Builder {
        private final int tick, duration;
        private float fps = 12, desaturate = .75f;
        private double range = 256;

        private Builder(int tick, int duration) {
            if (tick < 0 || duration < 1 || duration > 40) throw new IllegalArgumentException("Hit-stop needs tick >= 0 and 1..40 ticks");
            this.tick = tick;
            this.duration = duration;
        }

        /** Frames per second while held, 1..30. Lower reads as a harder stop. */
        public Builder fps(float value) {
            if (!(value >= 1 && value <= 30)) throw new IllegalArgumentException("Hit-stop fps must be 1..30");
            fps = value;
            return this;
        }

        /** Colour drained while held, 0..1. */
        public Builder desaturate(float value) {
            if (!(value >= 0 && value <= 1)) throw new IllegalArgumentException("Hit-stop desaturate must be 0..1");
            desaturate = value;
            return this;
        }

        /** Range in blocks, 1..4096. */
        public Builder range(double value) {
            if (!(value >= 1 && value <= 4096)) throw new IllegalArgumentException("Hit-stop range must be 1..4096");
            range = value;
            return this;
        }

/** The hit-stop. */
        public HitStop build() { return new HitStop(this); }
    }
}
