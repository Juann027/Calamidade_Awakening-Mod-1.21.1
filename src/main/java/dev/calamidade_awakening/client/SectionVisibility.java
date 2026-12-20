package dev.calamidade_awakening.client;

import net.minecraft.client.Minecraft;

/**
 * Keeps freshly opened holes visible (0.22.x). Vanilla decides which sections to draw with an occlusion graph that it
 * rebuilds in full only when the camera crosses a section; a section edited in place only updates its own entry. When
 * an edit opens a hole down to sections that used to be hidden behind solid rock, those sections stay out of the graph
 * while the camera stands still, and the hole shows the sky instead of its floor (seen on CI pictures with a fixed
 * camera, which is what a cinematic shot is too).
 *
 * <p>After the client handles block changes from the server (section updates or whole chunks), this asks the level
 * renderer for a full graph rebuild, which vanilla runs on a background thread: every 10 ticks while changes keep
 * arriving, then every 20 ticks for 10 seconds after the last one, because the sections themselves are rebuilt by the
 * compile workers after the packets, and a graph rebuilt before they finish still misses them (seen on CI with slow
 * software rendering: holes of later effects in a sequence still showed the sky with one rebuild after the packets).
 */
public final class SectionVisibility {
    private static final int EVERY = 10;
    private static final int AFTER_EVERY = 20;
    private static final int AFTER = 200;
    private static boolean pending;
    private static int quiet = AFTER;
    private static int sinceRefresh = EVERY;
    private static long refreshes;

    private SectionVisibility() {}

    /** Called on the render thread after a section update or chunk packet was applied. */
    public static void changed() {
        pending = true;
        quiet = 0;
    }

    /** Client tick. */
    static void tick(Minecraft mc) {
        if (sinceRefresh < AFTER_EVERY) sinceRefresh++;
        if (!pending) return;
        if (mc.level == null || mc.levelRenderer == null || quiet >= AFTER) {
            pending = false;
            return;
        }
        int every = quiet < 5 ? EVERY : AFTER_EVERY;
        if (sinceRefresh >= every) {
            mc.levelRenderer.needsUpdate();
            refreshes++;
            sinceRefresh = 0;
        }
        quiet++;
    }

    /** Full rebuilds asked for so far (bench lines). */
    public static long refreshes() { return refreshes; }
}
