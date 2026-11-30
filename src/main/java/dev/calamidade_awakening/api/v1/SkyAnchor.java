package dev.calamidade_awakening.api.v1;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * What a {@link SkyMotion#follow following} or {@link SkyMotion#satellite satellite} sky object is attached to (0.16.2
 * hotfix B): the sun, the moon, or another sky object by its {@link SkyImage.Builder#id id}. The sun and the moon are
 * the bodies the player sees: the vanilla body, or the dominant {@link Celestial} replacement on its own orbit or fixed
 * spot. Pure Java, immutable.
 *
 * <pre>{@code
 * SkyMotion.follow(SkyAnchor.moon());                 // a constellation that travels with the moon
 * SkyMotion.follow(SkyAnchor.object("ring_planet"));  // the rings of a moving planet
 * }</pre>
 */
public final class SkyAnchor {
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    /** Kind of parent. */
    public enum Kind {
        /** The sun as drawn (vanilla or the dominant replacement). */
        SUN,
        /** The moon as drawn (vanilla or the dominant replacement). */
        MOON,
        /** Another sky object, by its id. */
        OBJECT
    }

    private static final SkyAnchor SUN = new SkyAnchor(Kind.SUN, null), MOON = new SkyAnchor(Kind.MOON, null);

    private final Kind kind;
    private final String id;

    private SkyAnchor(Kind kind, String id) { this.kind = kind; this.id = id; }

    /** The sun as the player sees it (vanilla or replacement, including a custom orbit or a fixed spot). */
    public static SkyAnchor sun() { return SUN; }

    /** The moon as the player sees it (vanilla or replacement, including a custom orbit or a fixed spot). */
    public static SkyAnchor moon() { return MOON; }

    /**
     * Another sky object by its id ({@code [a-z0-9_]}, up to 64): a {@link SkyImage}, {@link SkyImpostor},
     * {@link StarField} or {@link Nebula} that called {@code id(...)}. Looked up first among the objects of the same
     * effect instance, global event or profile state, then among every active source.
     */
    public static SkyAnchor object(String id) {
        Objects.requireNonNull(id, "id");
        if (!NAME.matcher(id).matches()) throw new IllegalArgumentException("Invalid sky object id (expected [a-z0-9_], up to 64): " + id);
        return new SkyAnchor(Kind.OBJECT, id);
    }

    /** Kind of parent. */
    public Kind kind() { return kind; }

    /** Id of an {@link Kind#OBJECT} parent, or null. */
    public String id() { return id; }

    /** Checks an object id ({@code [a-z0-9_]}, up to 64); returns it. Used by the builders' {@code id(...)}. */
    static String checkId(String id) {
        return object(id).id;
    }

    /** Same kind and the same id. */
    @Override public boolean equals(Object o) {
        return o instanceof SkyAnchor a && a.kind == kind && Objects.equals(a.id, id);
    }

    /** Hash of the kind and the id. */
    @Override public int hashCode() { return kind.hashCode() * 31 + Objects.hashCode(id); }

    /** Readable form: {@code sun}, {@code moon} or the object id. */
    @Override public String toString() { return kind == Kind.OBJECT ? id : kind.name().toLowerCase(java.util.Locale.ROOT); }
}
