package com.tiertagger.wheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class KitPaletteTest {
    @Test
    void slicesUseTheSitesKitColours() {
        assertEquals(0xFF2C52C4, KitPalette.tile("Sword"));
        assertEquals(0xFF8A2320, KitPalette.tile("DiaPot"));
        assertEquals(0xFF80500A, KitPalette.tile(KitWheelModel.ALL));
    }

    @Test
    void everySliceHasItsOwnColourAndABrighterAimedOne() {
        Set<Integer> colours = new HashSet<>();
        for (String kit : KitWheelModel.KITS) {
            colours.add(KitPalette.tile(kit));
            assertNotEquals(KitPalette.tile(kit), KitPalette.aimedTile(kit), kit);
        }
        assertEquals(KitWheelModel.KITS.size(), colours.size());
    }

    @Test
    void retiredTierIsOutlined() {
        KitPalette.Chip chip = KitPalette.chip("RHT1");
        assertEquals(KitPalette.chip("HT1").fill(), chip.border());
        assertNotEquals(chip.border(), chip.fill());
    }
}
