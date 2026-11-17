package com.tiertagger.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TierUtilsTest {
    @Test
    void canonicalKitRecognizesSpear() {
        assertEquals(TierUtils.KIT_SPEAR, TierUtils.canonicalKit("spear"));
        assertEquals(TierUtils.KIT_SPEAR, TierUtils.canonicalKit("Spear"));
    }
}
