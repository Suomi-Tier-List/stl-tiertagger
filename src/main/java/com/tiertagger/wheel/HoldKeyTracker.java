package com.tiertagger.wheel;

/** Turns the raw state of one key into a tap or a hold. */
public final class HoldKeyTracker {
    public enum Action { NONE, TAP, HOLD_START, HOLD_END, HOLD_CANCEL }

    private enum State { IDLE, PRESSED, HOLDING, SUPPRESSED }

    private final long holdMillis;
    private State state = State.IDLE;
    private long pressedAt;

    public HoldKeyTracker(long holdMillis) {
        this.holdMillis = holdMillis;
    }

    /**
     * @param down    whether the key is held right now
     * @param clicked whether the key was pressed since the last update, even if it is already up again
     * @param blocked whether a screen owns the keyboard; the key must be released before it counts again
     */
    public Action update(boolean down, boolean clicked, boolean blocked, long nowMillis) {
        if (blocked) {
            boolean wasHolding = state == State.HOLDING;
            state = State.SUPPRESSED;
            return wasHolding ? Action.HOLD_CANCEL : Action.NONE;
        }
        switch (state) {
            case SUPPRESSED -> {
                if (!down) state = State.IDLE;
                return Action.NONE;
            }
            case IDLE -> {
                if (down) {
                    state = State.PRESSED;
                    pressedAt = nowMillis;
                    return Action.NONE;
                }
                return clicked ? Action.TAP : Action.NONE;
            }
            case PRESSED -> {
                if (!down) {
                    state = State.IDLE;
                    return Action.TAP;
                }
                if (nowMillis - pressedAt >= holdMillis) {
                    state = State.HOLDING;
                    return Action.HOLD_START;
                }
                return Action.NONE;
            }
            case HOLDING -> {
                if (down) return Action.NONE;
                state = State.IDLE;
                return Action.HOLD_END;
            }
        }
        return Action.NONE;
    }
}
