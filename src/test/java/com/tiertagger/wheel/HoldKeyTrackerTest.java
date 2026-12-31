package com.tiertagger.wheel;

import static com.tiertagger.wheel.HoldKeyTracker.Action.HOLD_CANCEL;
import static com.tiertagger.wheel.HoldKeyTracker.Action.HOLD_END;
import static com.tiertagger.wheel.HoldKeyTracker.Action.HOLD_START;
import static com.tiertagger.wheel.HoldKeyTracker.Action.NONE;
import static com.tiertagger.wheel.HoldKeyTracker.Action.TAP;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class HoldKeyTrackerTest {
    private final HoldKeyTracker tracker = new HoldKeyTracker(180);

    @Test
    void shortPressIsATap() {
        assertEquals(NONE, tracker.update(true, true, false, 0));
        assertEquals(NONE, tracker.update(true, false, false, 100));
        assertEquals(TAP, tracker.update(false, false, false, 120));
        assertEquals(NONE, tracker.update(false, false, false, 140));
    }

    @Test
    void pressAndReleaseBetweenTwoFramesIsStillATap() {
        assertEquals(TAP, tracker.update(false, true, false, 0));
    }

    @Test
    void longPressStartsAndEndsAHold() {
        tracker.update(true, true, false, 0);
        assertEquals(NONE, tracker.update(true, false, false, 179));
        assertEquals(HOLD_START, tracker.update(true, false, false, 180));
        assertEquals(NONE, tracker.update(true, false, false, 900));
        assertEquals(HOLD_END, tracker.update(false, false, false, 901));
    }

    @Test
    void openingAScreenCancelsAHold() {
        tracker.update(true, true, false, 0);
        tracker.update(true, false, false, 200);
        assertEquals(HOLD_CANCEL, tracker.update(true, false, true, 210));
        assertEquals(NONE, tracker.update(true, false, true, 220));
    }

    @Test
    void keyThatClosedAScreenMustBeReleasedFirst() {
        tracker.update(false, false, true, 0);
        assertEquals(NONE, tracker.update(true, true, false, 10));
        assertEquals(NONE, tracker.update(true, false, false, 500));
        assertEquals(NONE, tracker.update(false, false, false, 510));
        tracker.update(true, true, false, 600);
        assertEquals(TAP, tracker.update(false, false, false, 650));
    }
}
