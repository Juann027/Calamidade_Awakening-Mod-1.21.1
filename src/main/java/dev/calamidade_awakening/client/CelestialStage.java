package dev.calamidade_awakening.client;

import org.joml.Matrix4f;

/**
 * Entry points of the vanilla celestial stage for {@code LevelRendererCelestialMixin} (0.16.1). Internal: not API.
 * Every call runs on the render thread inside {@code LevelRenderer.renderSky}; a failure here is logged once and the
 * vanilla body is drawn unchanged, so a bug can never leave the sky without its sun or moon.
 */
public final class CelestialStage {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static boolean failed;

    private CelestialStage() {}

    /** {@code renderSky} HEAD: the frame's camera rotation and projection. */
    public static void begin(Matrix4f modelView, Matrix4f projection) {
        if (failed) return;
        try {
            ClientHooks.celestial().begin(modelView, projection);
        } catch (RuntimeException failure) {
            fail(failure);
        }
    }

    /** Alpha factor of the vanilla body about to be drawn: 0 = do not draw it, 1 = unchanged. {@code body}: 0 sun, 1 moon. */
    public static float vanilla(int body) {
        if (failed) return 1;
        try {
            return Math.clamp(ClientHooks.celestial().vanillaAlpha(body), 0f, 1f);
        } catch (RuntimeException failure) {
            fail(failure);
            return 1;
        }
    }

    /** Right after the vanilla body's draw: its replacements, in the same stage. */
    public static void replacements(int body) {
        if (failed) return;
        try {
            ClientHooks.celestial().stageReplacements(body);
        } catch (RuntimeException failure) {
            fail(failure);
        }
    }

    private static void fail(RuntimeException failure) {
        failed = true;
        LOGGER.error("Celestial overrides disabled for this session after a failure in the sky stage", failure);
    }
}
