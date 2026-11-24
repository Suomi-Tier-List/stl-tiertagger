package com.tiertagger.util;

import com.tiertagger.config.ConfigManager;
import com.tiertagger.config.TierColorPreset;
import com.tiertagger.render.TierTextFormatter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class GuiAndUtilImprovementsTest {
    @Test
    void kitTypeCoversAllNineKitsAndMatchesFormatter() {
        assertEquals(9, KitType.values().length);
        assertEquals(9, KitType.canonicalNames().size());
        for (KitType kit : KitType.values()) {
            assertEquals(kit.glyphString(), TierTextFormatter.iconForKit(kit.canonicalName()));
            assertEquals(kit, KitType.fromCanonical(kit.canonicalName()));
        }
    }

    @Test
    void chatPlayerExtractorHandlesVanillaAndServerChatFormats() {
        List<String> online = List.of("Pikajuna", "Steve_123");

        assertEquals("Steve", ChatPlayerExtractor.extractSender("<Steve> gg", List.of()));
        assertEquals("Pikajuna", ChatPlayerExtractor.extractSender("[MVP+] Pikajuna: hello world", online));
        assertEquals("Steve_123", ChatPlayerExtractor.extractSender("§7[Clan] §aSteve_123 §8» §fgg", online));
        assertNull(ChatPlayerExtractor.extractSender("Server: Restarting in 5 minutes", online));
        assertNull(ChatPlayerExtractor.extractSender("", online));
    }

    @Test
    void defaultColorHexMatchesPresetsAndExtras() {
        for (TierColorPreset preset : TierColorPreset.values()) {
            assertEquals(10, preset.colors().size());
        }
        assertEquals("#990000", ConfigManager.defaultColorHex("HT1"));
        assertEquals("#555555", ConfigManager.defaultColorHex("SEPARATOR_STATIC"));
        assertEquals("#AAAAAA", ConfigManager.defaultColorHex("PEAK_INDICATOR"));
        assertNotNull(TierColorPreset.DEFAULT.colors().get("LT5"));
    }
}
