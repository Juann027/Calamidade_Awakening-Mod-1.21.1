package dev.calamidade_awakening.client;

import dev.calamidade_awakening.api.VisualKind;
import net.minecraft.world.phys.Vec3;

/** One client playback owner. active() includes other films for input arbitration. */
interface CameraBackend {
    record CameraPose(Vec3 position, Vec3 look, float fov, float roll) {}

    void enableKey();
    void start(Vec3 center, VisualKind selected, long instance);
    void end(long instance);
    void cancel();
    void tick();
    boolean active();
    boolean cinematic();
    float orbitalMix(float partial);
    float seconds(float partial);
    String owner();
}
