package com.tiertagger.wheel;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KitWheelLayoutTest {
    /** Widths in Minecraft's default font, with the Finnish name of the first slice. */
    private static final int[] LABEL_WIDTHS = {27, 31, 18, 38, 18, 32, 38, 18, 24, 30};
    private static final int CHIP_WIDTH = 31;

    @Test
    void tierLabelStaysInsideEverySlice() {
        for (int outer = 110; outer <= 131; outer++) {
            assertFits(outer, CHIP_WIDTH);
        }
    }

    @Test
    void iconAndNameStayInsideEverySlice() {
        for (int outer = 100; outer <= 131; outer++) {
            assertFits(outer, 0);
        }
    }

    private static void assertFits(int outer, int chipWidth) {
        int inner = Math.round(outer * 0.49f);
        int icon = KitWheelOverlay.iconSize(outer);
        for (int slice = 0; slice < KitWheelModel.KITS.size(); slice++) {
            KitWheelLayout.Spot spot =
                    KitWheelLayout.place(slice, inner, outer, icon, LABEL_WIDTHS[slice], chipWidth);
            double space = KitWheelLayout.space(spot, slice, inner, outer, icon, LABEL_WIDTHS[slice], chipWidth);
            assertTrue(space >= 1.0, KitWheelModel.KITS.get(slice) + " at radius " + outer + ": " + space);
        }
    }
}
