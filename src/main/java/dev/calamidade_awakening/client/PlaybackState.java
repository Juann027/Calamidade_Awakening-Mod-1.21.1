package dev.calamidade_awakening.client;

/** A film can be queued but not active until the first render. Only a falling edge is a completion. */
final class PlaybackState {
    private boolean playing;

    void reset() { playing = false; }

    boolean finished(boolean active) {
        boolean ended = playing && !active;
        playing = active;
        return ended;
    }
}
