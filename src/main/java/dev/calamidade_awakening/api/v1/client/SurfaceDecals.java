package dev.calamidade_awakening.api.v1.client;

import net.minecraft.resources.ResourceLocation;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntSupplier;

/**
 * Client-side control of the surface decals (0.16.7 Experimental): explicit removal of the aftermath an addon's
 * {@link dev.calamidade_awakening.api.v1.Decal decals} left on this client, and their count. Decals are client-only
 * visuals (no packet), so these calls affect only the calling client; stopping an instance on the server
 * ({@link dev.calamidade_awakening.api.v1.Effects.Handle#stop()}) already removes its decals on every client unless
 * they were built with {@link dev.calamidade_awakening.api.v1.Decal.Builder#keepOnCancel()}. Render thread (or the
 * client main thread) only; before the engine's client starts, the calls do nothing and return 0.
 *
 * <pre>{@code
 * // A cleansing spell on the client wipes the residue of a corruption effect.
 * SurfaceDecals.clear(ResourceLocation.fromNamespaceAndPath("mymod", "corruption"));
 * }</pre>
 */
public final class SurfaceDecals {
    private SurfaceDecals() {}

    private static volatile Runnable clearAll = () -> {};
    private static volatile Function<ResourceLocation, Integer> clearEffect = id -> 0;
    private static volatile IntSupplier resident = () -> 0;
    private static volatile IntSupplier detached = () -> 0;

    /** Removes every decal on this client (attached and aftermath); returns how many there were. */
    public static int clear() {
        int n = resident.getAsInt();
        clearAll.run();
        return n;
    }

    /** Removes every decal of one effect on this client (attached and aftermath); returns how many went. */
    public static int clear(ResourceLocation effect) {
        return clearEffect.apply(Objects.requireNonNull(effect, "effect"));
    }

    /** Decals alive on this client (attached to resident instances and detached aftermath). */
    public static int count() { return resident.getAsInt(); }

    /** Detached aftermath decals on this client (bounded by {@link dev.calamidade_awakening.api.v1.Decal#MAX_DETACHED}). */
    public static int aftermath() { return detached.getAsInt(); }

    /** Engine hook (not for addons): binds the client's decal store. */
    public static void engine(Runnable all, Function<ResourceLocation, Integer> effect, IntSupplier count, IntSupplier aftermath) {
        clearAll = Objects.requireNonNull(all);
        clearEffect = Objects.requireNonNull(effect);
        resident = Objects.requireNonNull(count);
        detached = Objects.requireNonNull(aftermath);
    }
}
