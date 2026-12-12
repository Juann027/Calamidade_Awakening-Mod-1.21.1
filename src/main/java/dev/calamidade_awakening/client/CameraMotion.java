package dev.calamidade_awakening.client;

/** Per-frame maximum, never integrated over time. A definition or a flash is not a motion request. */
final class CameraMotion {
    private float amount;
    private String source;
    private long order;
    private int contributors;

    void reset() {
        amount = 0;
        source = null;
        order = 0;
        contributors = 0;
    }

    void builtIn(boolean builtIn, float release, float intensity, boolean enabled, String key, long instance) {
        if (builtIn && enabled) request(release * .22f * intensity, key, instance);
    }

    void request(float value, String key, long instance) {
        if (!Float.isFinite(value) || value <= 0) return;
        contributors++;
        if (value <= amount) return;
        amount = value;
        order = instance;
        source = key;
    }

    float amount() { return amount; }

    String summary() {
        return source == null ? "-" : source + "#" + order + " (" + contributors + ", " + amount + ")";
    }
}
