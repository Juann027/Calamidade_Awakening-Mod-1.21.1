package dev.calamidade_awakening.api.v1.client;

import dev.calamidade_awakening.api.ActionDirectorState;
import java.util.Objects;

/**
 * Third-person cameras of other mods (0.22.0): a finisher, a boss entrance or any scene whose clock lives in that mod.
 * The mod claims the camera and gives a {@link Source} that places it each frame; the engine does the rest: third
 * person while the claim drives the camera, wall collision, shake, zoom pulses, letterbox bars, and restoring the
 * player's view on release, logout or world change. Render thread only.
 *
 * <p><b>One owner.</b> The highest priority claim drives the camera; on a tie the newest. While any claim is
 * live the engine starts no effect film, and a film already playing is stopped. Use {@link #FINISHER} for a finisher.
 *
 * <pre>{@code
 * handle = ActionDirector.claim("respectcraft:finisher", ActionDirector.FINISHER, partial -> {
 *     Vec3 eye = anchor.add(0, 1.1, 0), camera = anchor.add(offset[0], offset[1], offset[2]);
 *     return new ActionDirector.Frame(camera.x, camera.y, camera.z, eye.x, eye.y, eye.z, roll, fov);
 * });
 * ActionDirector.shake(.6, 8);   // on the animation's hit keyframe
 * handle.release();              // when the scene ends, is cancelled, or the player dies
 * }</pre>
 *
 * <p>Sample the scene clock with the partial tick so the camera moves every frame. Only claim on clients that take
 * part in the scene; spectators keep their own view.
 */
public final class ActionDirector {
    private ActionDirector() {}

    /** Priority of an effect's own scene. */
    public static final int EFFECT = 100;
    /** Priority of a boss entrance or another event seen by everyone nearby. */
    public static final int EVENT = 200;
    /** Priority of a finisher; it wins over events and effects. */
    public static final int FINISHER = 300;

    /**
     * Where the camera stands and what it looks at this frame, world coordinates in blocks.
     * @param cameraX camera x
     * @param cameraY camera y
     * @param cameraZ camera z
     * @param focusX looked-at x; walls between the focus and the camera pull the camera in
     * @param focusY looked-at y
     * @param focusZ looked-at z
     * @param roll roll, degrees
     * @param fov multiplier of the player's field of view (.1 to 4)
     */
    public record Frame(double cameraX, double cameraY, double cameraZ, double focusX, double focusY, double focusZ,
                        double roll, double fov) {
        /** Rejects non-finite values, a camera on its focus and a field of view multiplier outside .1 to 4. */
        public Frame {
            for (double v : new double[] {cameraX, cameraY, cameraZ, focusX, focusY, focusZ, roll, fov})
                if (!Double.isFinite(v)) throw new IllegalArgumentException("Non-finite camera frame");
            if (fov < .1 || fov > 4) throw new IllegalArgumentException("Field of view multiplier outside .1..4: " + fov);
            double dx = focusX - cameraX, dy = focusY - cameraY, dz = focusZ - cameraZ;
            if (dx * dx + dy * dy + dz * dz < 1e-8) throw new IllegalArgumentException("Camera on its focus");
        }
    }

    /** Places the camera for one frame; null keeps the vanilla third-person view for that frame. */
    @FunctionalInterface
    public interface Source {
        /**
         * Camera of this frame.
         * @param partial partial tick (0..1)
         * @return the frame, or null
         */
        Frame sample(float partial);
    }

    /** A live claim. */
    public static final class Handle {
        private final ActionDirectorState.Claim claim;

        private Handle(ActionDirectorState.Claim claim) { this.claim = claim; }

        /** False once released, or after logout or a world change. */
        public boolean live() { return claim.live(); }
        /** True while this claim drives the camera. */
        public boolean winning() { return claim.winning(); }
        /** Gives the camera back; repeated calls do nothing. */
        public void release() { claim.release(); }
    }

    /**
     * Claims the camera.
     * @param owner a namespaced id of the claimant, for logs
     * @param priority {@link #FINISHER}, {@link #EVENT}, {@link #EFFECT} or any other value
     * @param source places the camera each frame
     * @return the handle to release
     */
    public static Handle claim(String owner, int priority, Source source) {
        return new Handle(ActionDirectorState.SHARED.claim(owner, priority, Objects.requireNonNull(source, "source")));
    }

    /** True while a claim drives the camera. */
    public static boolean active() { return ActionDirectorState.SHARED.winner() != null; }

    /**
     * Shakes the local camera, with or without a claim. The strongest shake wins and fades out over {@code ticks}.
     * Scaled by the player's screen effect setting.
     * @param intensity trauma, 0 to 1.5 (.3 light, .6 a hit, 1 a blow)
     * @param ticks fade time
     */
    public static void shake(double intensity, int ticks) { ActionDirectorState.SHARED.shake(intensity, ticks); }

    /**
     * Pulses the field of view, with or without a claim: reaches {@code multiplier} quickly and eases back.
     * @param multiplier .5 (punch in) to 1.5 (pull out)
     * @param ticks length
     */
    public static void zoom(double multiplier, int ticks) { ActionDirectorState.SHARED.zoom(multiplier, ticks); }
}
