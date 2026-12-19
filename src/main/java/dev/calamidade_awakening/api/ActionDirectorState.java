package dev.calamidade_awakening.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * (0.22.0) Pure state behind {@code ActionDirector}: who owns the camera, the shake trauma, the zoom pulse and the
 * letterbox ramp. One instance per client ({@link #SHARED}); render thread only. No Minecraft types; tested by
 * {@code CinematicCheck}.
 */
public final class ActionDirectorState {
    /** The client's director (render thread). */
    public static final ActionDirectorState SHARED = new ActionDirectorState();
    /** Largest shake trauma; the visible shake grows with its square. */
    public static final double MAX_TRAUMA = 1.5;
    /** Smallest and largest zoom pulse multiplier. */
    public static final double MIN_ZOOM = .5, MAX_ZOOM = 1.5;
    /** Letterbox gained and lost per tick (0..1). */
    public static final double BARS_IN = .15, BARS_OUT = .2;

    /** One request for the camera. */
    public static final class Claim {
        private final ActionDirectorState state;
        private final String owner;
        private final int priority;
        private final long order;
        private final Object source;
        private boolean live = true;

        private Claim(ActionDirectorState state, String owner, int priority, long order, Object source) {
            this.state = state;
            this.owner = owner;
            this.priority = priority;
            this.order = order;
            this.source = source;
        }

        /** Owner id given at claim time. */
        public String owner() { return owner; }
        /** Priority given at claim time. */
        public int priority() { return priority; }
        /** The source given at claim time. */
        public Object source() { return source; }
        /** False once released or cleared. */
        public boolean live() { return live; }
        /** True while this claim drives the camera. */
        public boolean winning() { return live && state.winner() == this; }
        /** Gives the camera back; repeated calls do nothing. */
        public void release() {
            if (!live) return;
            live = false;
            state.claims.remove(this);
        }
    }

    private final List<Claim> claims = new ArrayList<>();
    private long next;
    private double trauma, decay;
    private long seed;
    private double zoomTarget = 1, zoom = 1;
    private int zoomTicks, zoomLength;
    private double bars, prevBars;

    /** Adds a claim. The highest priority wins; on a tie the newest claim wins. */
    public Claim claim(String owner, int priority, Object source) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(source, "source");
        if (owner.isBlank()) throw new IllegalArgumentException("Blank owner");
        var claim = new Claim(this, owner, priority, next++, source);
        claims.add(claim);
        return claim;
    }

    /** The claim that drives the camera now, or null. */
    public Claim winner() {
        Claim best = null;
        for (var c : claims)
            if (best == null || c.priority > best.priority || c.priority == best.priority && c.order > best.order) best = c;
        return best;
    }

    /** Releases every claim and stops shake, zoom and bars at once (logout, world change). */
    public void clear() {
        for (var c : List.copyOf(claims)) c.release();
        trauma = decay = 0;
        zoom = zoomTarget = 1;
        zoomTicks = zoomLength = 0;
        bars = prevBars = 0;
    }

    /** Starts a shake: the strongest of the current and new trauma, fading to zero over {@code ticks}. */
    public void shake(double intensity, int ticks) {
        if (!Double.isFinite(intensity) || intensity <= 0 || ticks <= 0) return;
        trauma = Math.min(MAX_TRAUMA, Math.max(trauma, intensity));
        decay = trauma / ticks;
        seed++;
    }

    /** Starts a zoom pulse: reaches {@code multiplier} in the first fifth of {@code ticks}, then eases back to 1. */
    public void zoom(double multiplier, int ticks) {
        if (!Double.isFinite(multiplier) || ticks <= 0) return;
        zoomTarget = Math.clamp(multiplier, MIN_ZOOM, MAX_ZOOM);
        zoomLength = zoomTicks = Math.max(2, ticks);
    }

    /** Advances one client tick; {@code owned} says whether a claim drove the camera this tick. */
    public void tick(boolean owned) {
        prevBars = bars;
        bars = Math.clamp(bars + (owned ? BARS_IN : -BARS_OUT), 0, 1);
        trauma = Math.max(0, trauma - decay);
        if (zoomTicks > 0) {
            zoomTicks--;
            double t = 1 - zoomTicks / (double) zoomLength;
            zoom = t < .2 ? lerp(t / .2, 1, zoomTarget) : lerp((t - .2) / .8, zoomTarget, 1);
        } else {
            zoom = 1;
        }
    }

    /** Current shake trauma (0..{@link #MAX_TRAUMA}). */
    public double trauma() { return trauma; }
    /** Current zoom pulse multiplier of the field of view (1 at rest). */
    public double zoom() { return zoom; }
    /** Letterbox amount between the last two ticks (0..1). */
    public double bars(float partial) { return lerp(partial, prevBars, bars); }

    /**
     * Yaw, pitch and roll offsets in degrees: smooth sine noise scaled by the square of the trauma and by {@code scale}
     * (the player's screen effect setting, 0..1). {@code time} is game time plus the partial tick.
     */
    public double[] shakeAngles(double time, double scale) {
        double amount = trauma * trauma * Math.clamp(scale, 0, 1);
        if (amount <= 1e-6) return new double[3];
        double t = time + seed * 13.7;
        return new double[] {
            amount * 4 * (Math.sin(t * 2.1) + .5 * Math.sin(t * 5.3)),
            amount * 3 * (Math.sin(t * 2.7 + 1.3) + .5 * Math.sin(t * 6.1)),
            amount * 2.5 * Math.sin(t * 3.3 + 2.1)};
    }

    private static double lerp(double t, double a, double b) { return a + (b - a) * t; }
}
