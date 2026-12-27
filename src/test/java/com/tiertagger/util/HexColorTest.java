package com.tiertagger.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class HexColorTest {
    @Test
    void acceptsCommonSpellings() {
        assertEquals("#FF9900", HexColor.normalize("ff9900"));
        assertEquals("#FF9900", HexColor.normalize(" #FF9900 "));
        assertEquals("#FF9900", HexColor.normalize("#f90"));
    }

    @Test
    void rejectsAnythingElse() {
        assertNull(HexColor.normalize(null));
        assertNull(HexColor.normalize("#"));
        assertNull(HexColor.normalize("#FF99"));
        assertNull(HexColor.normalize("#GG9900"));
    }

    @Test
    void picksReadableInk() {
        assertEquals(0xFFFFFFFF, HexColor.inkOn(0x990000));
        assertEquals(0xFF000000, HexColor.inkOn(0xFFCC00));
    }
}
