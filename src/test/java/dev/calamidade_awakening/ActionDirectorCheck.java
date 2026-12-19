package dev.calamidade_awakening;

import dev.calamidade_awakening.api.ActionDirectorState;
import dev.calamidade_awakening.api.v1.client.ActionDirector;

/**
 * 0.22.0 action director: the highest priority claim owns the camera (newest on a tie), release and clear give it back,
 * shake fades and scales with the screen effect setting, the zoom pulse peaks early and returns to 1, the bars ramp in
 * and out, and invalid frames are refused. Pure; run by {@code CinematicCheck} (checkBudget).
 */
final class ActionDirectorCheck {
    private ActionDirectorCheck() {}
    private static int passed;

    static int run() {
        passed = 0;
        owners();
        shake();
        zoom();
        bars();
        frames();
        return passed;
    }

    public static void main(String[] args) {
        System.out.println("action director: " + run() + " checks passed");
    }

    private static void owners() {
        var s = new ActionDirectorState();
        check(s.winner() == null, "no owner at rest");
        var effect = s.claim("test:effect", ActionDirector.EFFECT, "e");
        var finisher = s.claim("test:finisher", ActionDirector.FINISHER, "f");
        var event = s.claim("test:event", ActionDirector.EVENT, "v");
        check(s.winner() == finisher, "finisher wins over event and effect");
        check(finisher.winning() && !event.winning() && event.live(), "only the winner drives");
        var newer = s.claim("test:finisher2", ActionDirector.FINISHER, "g");
        check(s.winner() == newer, "newest wins a tie");
        newer.release();
        newer.release();
        check(s.winner() == finisher && !newer.live(), "release returns to the previous owner");
        finisher.release();
        check(s.winner() == event, "event after the finisher");
        s.clear();
        check(s.winner() == null && !event.live() && !effect.live(), "clear releases everything");
        fails(() -> s.claim(" ", 1, "x"), "blank owner refused");
        fails(() -> s.claim("a:b", 1, null), "null source refused");
    }

    private static void shake() {
        var s = new ActionDirectorState();
        s.shake(.6, 6);
        check(Math.abs(s.trauma() - .6) < 1e-9, "shake sets trauma");
        s.shake(.3, 4);
        check(Math.abs(s.trauma() - .6) < 1e-9, "a weaker shake keeps the stronger trauma");
        s.shake(9, 10);
        check(s.trauma() == ActionDirectorState.MAX_TRAUMA, "trauma capped");
        double[] full = s.shakeAngles(12.3, 1), half = s.shakeAngles(12.3, .5), none = s.shakeAngles(12.3, 0);
        check(Math.abs(full[0]) > 1e-3 && Math.abs(half[0] - full[0] * .5) < 1e-9, "screen effect scale scales shake");
        check(none[0] == 0 && none[1] == 0 && none[2] == 0, "zero screen effects: no shake");
        for (int i = 0; i < 10; i++) s.tick(false);
        check(s.trauma() < 1e-9, "shake fades over its ticks");
        s.shake(Double.NaN, 5);
        s.shake(.5, 0);
        check(s.trauma() < 1e-9, "invalid shakes ignored");
    }

    private static void zoom() {
        var s = new ActionDirectorState();
        s.zoom(.8, 10);
        double low = 1;
        for (int i = 0; i < 10; i++) {
            s.tick(false);
            low = Math.min(low, s.zoom());
            if (i == 1) check(Math.abs(s.zoom() - .8) < 1e-9, "zoom peaks at a fifth");
        }
        check(Math.abs(low - .8) < 1e-9, "zoom reaches its target");
        s.tick(false);
        check(s.zoom() == 1, "zoom back to rest");
        s.zoom(9, 4);
        s.tick(false);
        check(s.zoom() <= ActionDirectorState.MAX_ZOOM, "zoom clamped");
    }

    private static void bars() {
        var s = new ActionDirectorState();
        for (int i = 0; i < 7; i++) s.tick(true);
        check(Math.abs(s.bars(1) - 1) < 1e-9, "bars fully in");
        s.tick(false);
        check(s.bars(0) == 1 && Math.abs(s.bars(1) - .8) < 1e-9, "bars interpolate out");
        s.clear();
        check(s.bars(1) == 0, "clear hides the bars");
    }

    private static void frames() {
        new ActionDirector.Frame(0, 70, -4, 0, 65, 0, 0, 1);
        passed++;
        fails(() -> new ActionDirector.Frame(1, 2, 3, 1, 2, 3, 0, 1), "camera on its focus refused");
        fails(() -> new ActionDirector.Frame(Double.NaN, 2, 3, 0, 0, 0, 0, 1), "non-finite frame refused");
        fails(() -> new ActionDirector.Frame(0, 2, 3, 0, 0, 0, 0, 9), "field of view multiplier refused");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        passed++;
    }

    private static void fails(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException expected) {
            passed++;
            return;
        }
        throw new AssertionError(what);
    }
}
