package dev.calamidade_awakening.api.v1;

import java.util.Objects;

/**
 * (0.22.0) Framing of a camera shot around the two actors of an instance: its caster (the player who started it) and
 * its anchor entity (the entity it follows, {@link Placement#on}). Used by {@link CinematicCamera.Shot#actors}.
 *
 * <p>The camera position and focus are computed every frame from where the actors really are, so a face-off keeps both
 * in frame however far apart they stand, an over-the-shoulder shot stays behind the right shoulder while the actors move,
 * and a hero shot of a boss backs off with the boss's height. The side ({@link #side}) is kept across shots, which is the
 * 180-degree rule of film editing: the two actors never swap sides of the screen between cuts.
 *
 * <ul>
 * <li>{@link #twoShot()}: both actors in profile, camera on the line perpendicular to them, slightly below the eyes.</li>
 * <li>{@link #overShoulder(Actor)}: behind one actor's shoulder, looking at the other one's face.</li>
 * <li>{@link #hero(Actor)}: low angle in front of one actor, three quarters, looking up at them.</li>
 * <li>{@link #closeUp(Actor)}: tight on one actor's eyes.</li>
 * <li>{@link #reveal(Actor)}: wide and low in front of one actor (a boss entrance), slowly pushing in.</li>
 * </ul>
 *
 * <p>Distances are blocks, scaled by the subject's height over 1.8 blocks (1..20). When the other actor is missing (no
 * anchor, not loaded, or the same entity), the subject's facing replaces the line between them.
 *
 * <pre>{@code
 * CinematicCamera.Shot.actors(ActorFraming.overShoulder(ActorFraming.Actor.CASTER).push(.85)).ticks(0, 40).fov(50).build();
 * CinematicCamera.Shot.actors(ActorFraming.twoShot().arc(20)).ticks(40, 90).blend(8).build();
 * }</pre>
 */
public final class ActorFraming {
    /** Which actor of the instance a framing is about. */
    public enum Actor {
        /** The player who started the instance. */
        CASTER,
        /** The entity the instance follows. */
        ANCHOR;

        /** The other actor. */
        public Actor other() { return this == CASTER ? ANCHOR : CASTER; }
    }

    /** The kind of shot. */
    public enum Kind {
        /** Both actors in profile. */
        TWO_SHOT,
        /** Behind the subject's shoulder, looking at the other actor. */
        OVER_SHOULDER,
        /** Low angle in front of the subject. */
        HERO,
        /** Tight on the subject's eyes. */
        CLOSE_UP,
        /** Wide and low in front of the subject. */
        REVEAL
    }

    /** Smallest push and distance factor. */
    public static final double MIN_FACTOR = .2;
    /** Largest push and distance factor. */
    public static final double MAX_FACTOR = 4;
    /** Largest arc, degrees either way. */
    public static final double MAX_ARC = 180;
    /** Largest lift, blocks either way. */
    public static final double MAX_LIFT = 16;

    private final Kind kind;
    private final Actor subject;
    private final int side;
    private final double push, arc, lift, distance;

    private ActorFraming(Kind kind, Actor subject, int side, double push, double arc, double lift, double distance) {
        this.kind = kind; this.subject = subject; this.side = side;
        this.push = push; this.arc = arc; this.lift = lift; this.distance = distance;
    }

    private static ActorFraming of(Kind kind, Actor subject, double push) {
        return new ActorFraming(kind, Objects.requireNonNull(subject, "subject"), 1, push, 0, 0, 1);
    }

    /** Both actors in profile; the caster is the reference for the side. */
    public static ActorFraming twoShot() { return of(Kind.TWO_SHOT, Actor.CASTER, 1); }

    /** Behind {@code subject}'s shoulder, looking at the other actor's face; pushes in slightly (0.9). */
    public static ActorFraming overShoulder(Actor subject) { return of(Kind.OVER_SHOULDER, subject, .9); }

    /** Low angle in front of {@code subject}, three quarters; pushes in (0.8). */
    public static ActorFraming hero(Actor subject) { return of(Kind.HERO, subject, .8); }

    /** Tight on {@code subject}'s eyes; holds (push 1). */
    public static ActorFraming closeUp(Actor subject) { return of(Kind.CLOSE_UP, subject, 1); }

    /** Wide and low in front of {@code subject}; slow push in (0.85). */
    public static ActorFraming reveal(Actor subject) { return of(Kind.REVEAL, subject, .85); }

    /** Copy on the other side of the line between the actors (-1) or the default side (1). Keep it for a whole scene. */
    public ActorFraming side(int value) {
        if (value != 1 && value != -1) throw new IllegalArgumentException("Side must be 1 or -1");
        return new ActorFraming(kind, subject, value, push, arc, lift, distance);
    }

    /**
     * Copy whose distance to the focus ends the shot at {@code factor} times its start ({@value #MIN_FACTOR}..{@value
     * #MAX_FACTOR}; below 1 pushes in, above 1 pulls out, 1 holds), eased over the shot.
     */
    public ActorFraming push(double factor) {
        return new ActorFraming(kind, subject, side, factor(factor, "push"), arc, lift, distance);
    }

    /** Copy that travels {@code degrees} around the focus over the shot (±{@value #MAX_ARC}; positive counterclockwise seen from above). */
    public ActorFraming arc(double degrees) {
        if (!(Math.abs(degrees) <= MAX_ARC)) throw new IllegalArgumentException("Arc must be within ±" + MAX_ARC + " degrees");
        return new ActorFraming(kind, subject, side, push, degrees, lift, distance);
    }

    /** Copy raised by {@code blocks} (±{@value #MAX_LIFT}, scaled by the subject's size like the distances). */
    public ActorFraming lift(double blocks) {
        if (!(Math.abs(blocks) <= MAX_LIFT)) throw new IllegalArgumentException("Lift must be within ±" + MAX_LIFT + " blocks");
        return new ActorFraming(kind, subject, side, push, arc, blocks, distance);
    }

    /** Copy whose base distance to the focus is multiplied by {@code factor} ({@value #MIN_FACTOR}..{@value #MAX_FACTOR}). */
    public ActorFraming distance(double factor) {
        return new ActorFraming(kind, subject, side, push, arc, lift, factor(factor, "distance"));
    }

    private static double factor(double value, String name) {
        if (!(value >= MIN_FACTOR && value <= MAX_FACTOR))
            throw new IllegalArgumentException("The " + name + " factor must be within " + MIN_FACTOR + ".." + MAX_FACTOR);
        return value;
    }

    /** The kind of shot. */
    public Kind kind() { return kind; }
    /** The actor the shot is about (the side reference of a two-shot). */
    public Actor subject() { return subject; }
    /** 1 (default side) or -1 (the other side of the line between the actors). */
    public int side() { return side; }
    /** Distance at the end of the shot over its start, {@value #MIN_FACTOR}..{@value #MAX_FACTOR}. */
    public double push() { return push; }
    /** Travel around the focus over the shot, degrees. */
    public double arc() { return arc; }
    /** Extra height, blocks before size scaling. */
    public double lift() { return lift; }
    /** Base distance factor, {@value #MIN_FACTOR}..{@value #MAX_FACTOR}. */
    public double distance() { return distance; }

    /** Readable summary (diagnostics). */
    @Override public String toString() { return "ActorFraming[" + kind + " " + subject + " side " + side + "]"; }
}
