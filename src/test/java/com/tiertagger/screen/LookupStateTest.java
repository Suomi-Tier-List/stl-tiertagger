package com.tiertagger.screen;

import com.tiertagger.net.RankService.LookupOutcome;
import com.tiertagger.screen.SttPlayerLookupScreen.State;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LookupStateTest {
    @Test
    void everyOutcomeHasItsOwnState() {
        assertEquals(State.RANKED, SttPlayerLookupScreen.stateFor(LookupOutcome.OK, true, false));
        assertEquals(State.UNRANKED, SttPlayerLookupScreen.stateFor(LookupOutcome.OK, false, true));
        assertEquals(State.NOT_FOUND, SttPlayerLookupScreen.stateFor(LookupOutcome.OK, false, false));
        assertEquals(State.FAILED, SttPlayerLookupScreen.stateFor(LookupOutcome.FAILED, false, true));
        assertEquals(State.RANKED, SttPlayerLookupScreen.stateFor(LookupOutcome.FAILED, true, false));
        assertEquals(State.INVALID_NAME, SttPlayerLookupScreen.stateFor(LookupOutcome.INVALID_NAME, false, false));
    }
}
