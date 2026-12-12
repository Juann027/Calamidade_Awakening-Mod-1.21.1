package dev.calamidade_awakening.net;

/** Authoritative end of an instance or its visibility to one recipient. Codes are stable on end_effect_v2. */
public enum EndReason {
    COMPLETE(0), STOP(1), ANCHOR_LOST(2), OUT_OF_RANGE(3),
    RECONCILED(-1), LEVEL_CHANGE(-1), DISCONNECT(-1);

    private final int code;

    EndReason(int code) { this.code = code; }

    public int code() {
        if (code < 0) throw new IllegalStateException("Local termination cannot be sent");
        return code;
    }

    public static EndReason decode(int code) {
        return switch (code) {
            case 0 -> COMPLETE;
            case 1 -> STOP;
            case 2 -> ANCHOR_LOST;
            case 3 -> OUT_OF_RANGE;
            default -> throw new IllegalArgumentException("Invalid termination reason " + code);
        };
    }

    public boolean cutTrails() { return this == STOP || this == RECONCILED; }
    public boolean cancelDecals() { return this != COMPLETE; }
}
