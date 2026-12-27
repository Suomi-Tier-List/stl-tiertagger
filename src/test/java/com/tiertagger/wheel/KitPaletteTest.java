package com.tiertagger.wheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class KitPaletteTest {
    /** Expected values are the computed tile colours of a player profile on suomitierlist.com. */
    @Test
    void tilesMatchTheSitesPlayerProfile() {
        assertEquals(0xFF7D35A8, KitPalette.tile("NethPot", "HT1"));
        assertEquals(0xFF5C5259, KitPalette.tile("Spear", "LT1"));
        assertEquals(0xFF223B8F, KitPalette.tile("Axe", "HT2"));
        assertEquals(0xFF264397, KitPalette.tile("Sword", "LT2"));
        assertEquals(0xFF481D48, KitPalette.tile("Crystal", "LT3"));
    }

    @Test
    void untestedKitKeepsThePlainTile() {
        assertEquals(KitPalette.TILE, KitPalette.tile("Sword", null));
    }

    @Test
    void everyKitHasItsOwnColour() {
        for (String kit : KitWheelModel.KITS) {
            assertNotEquals(KitPalette.TILE, KitPalette.tile(kit, "HT1"), kit);
            assertNotEquals(KitPalette.tile(kit, "HT1"), KitPalette.aimedTile(kit), kit);
        }
    }

    @Test
    void retiredTierIsPalerAndOutlined() {
        assertNotEquals(KitPalette.tile("UHC", "HT1"), KitPalette.tile("UHC", "RHT1"));
        KitPalette.Chip chip = KitPalette.chip("RHT1");
        assertEquals(KitPalette.chip("HT1").fill(), chip.border());
        assertNotEquals(chip.border(), chip.fill());
    }
}
