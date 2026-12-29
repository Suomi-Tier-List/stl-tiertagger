package com.tiertagger.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigManagerTest {
    private static final Gson GSON = new Gson();

    @TempDir
    Path tempDir;

    @Test
    void preservesExistingColorsUntilExplicitPresetChoice() {
        ConfigManager.ConfigData existing = GSON.fromJson("""
                {"configVersion":10,"tierColors":{"HT1":"#123456","LT1":"#654321",
                "SEPARATOR_STATIC":"#111111","PEAK_INDICATOR":"#222222"}}
                """, ConfigManager.ConfigData.class);
        ConfigManager.ConfigData migrated = ConfigManager.withDefaults(existing);

        assertFalse(migrated.onboardingComplete);
        assertEquals("#123456", migrated.tierColors.get("HT1"));

        ConfigManager.ConfigData selected = ConfigManager.withPreset(migrated, TierColorPreset.MCTIERS);
        assertEquals("#123456", migrated.tierColors.get("HT1"));
        assertEquals("#E8BA3A", selected.tierColors.get("HT1"));
        assertEquals("#111111", selected.tierColors.get("SEPARATOR_STATIC"));
        assertTrue(selected.onboardingComplete);
    }

    @Test
    void draftAppliesAtOnceAndCanBeDiscarded() {
        ConfigManager.useInMemory(ConfigManager.withDefaults(null));
        try {
            ConfigManager.beginDraft();
            assertFalse(ConfigManager.isDraftChanged());

            ConfigManager.setSelectedKit("Axe");
            ConfigManager.setTierColor("HT1", "#123456");
            assertEquals("Axe", ConfigManager.get().selectedKit);
            assertTrue(ConfigManager.isDraftChanged());

            ConfigManager.setSelectedKit("All");
            ConfigManager.setTierColor("HT1", "#990000");
            assertFalse(ConfigManager.isDraftChanged());

            ConfigManager.setSelectedKit("Mace");
            ConfigManager.discardDraft();
            assertEquals("All", ConfigManager.get().selectedKit);
            assertEquals("#990000", ConfigManager.get().tierColors.get("HT1"));
        } finally {
            ConfigManager.clearCache();
        }
    }

    @Test
    void presetsContainExactTierColors() {
        assertEquals(Map.of("HT1", "#990000", "LT1", "#990000", "HT2", "#FF0000", "LT2", "#FF0000",
                "HT3", "#FF9900", "LT3", "#FF9900", "HT4", "#FFCC00", "LT4", "#FFCC00",
                "HT5", "#FFFF00", "LT5", "#FFFF00"), TierColorPreset.DEFAULT.colors());
        assertEquals(Map.of("HT1", "#E8BA3A", "LT1", "#D5B355", "HT2", "#C4D3E7", "LT2", "#A0A7B2",
                "HT3", "#F89F5A", "LT3", "#C67B42", "HT4", "#81749A", "LT4", "#655B79",
                "HT5", "#8F82A8", "LT5", "#655B79"), TierColorPreset.MCTIERS.colors());
        assertEquals(Map.of("HT1", "#F5CE4D", "LT1", "#F5CE4D", "HT2", "#BFCDD6", "LT2", "#BFCDD6",
                "HT3", "#B06453", "LT3", "#B06453", "HT4", "#A0323D", "LT4", "#A0323D",
                "HT5", "#BCBBC1", "LT5", "#BCBBC1"), TierColorPreset.PVPTIERS.colors());
    }

    @Test
    void completionSurvivesDiskReloadAndSettingsReset() throws Exception {
        ConfigManager.ConfigData initial = ConfigManager.withDefaults(null);
        ConfigManager.ConfigData selected = ConfigManager.withPreset(initial, TierColorPreset.PVPTIERS);
        Path file = tempDir.resolve("tiertagger.json");
        assertTrue(ConfigManager.write(file, selected));

        ConfigManager.ConfigData reloaded = ConfigManager.withDefaults(
                GSON.fromJson(Files.readString(file), ConfigManager.ConfigData.class));
        assertTrue(reloaded.onboardingComplete);
        assertEquals("#A0323D", reloaded.tierColors.get("LT4"));
        assertTrue(ConfigManager.resetDataToDefaults(reloaded).onboardingComplete);
    }

    @Test
    void preservesDisabledTabTiersAcrossJsonRoundTrip() {
        ConfigManager.ConfigData loaded = GSON.fromJson(
                "{\"configVersion\":7,\"showTabTiers\":false}",
                ConfigManager.ConfigData.class
        );

        ConfigManager.ConfigData normalized = ConfigManager.withDefaults(loaded);
        ConfigManager.ConfigData reloaded = GSON.fromJson(
                GSON.toJson(normalized),
                ConfigManager.ConfigData.class
        );

        assertFalse(ConfigManager.withDefaults(reloaded).showTabTiers);
    }

    @Test
    void addsEnabledTabTiersDefaultToOldConfig() {
        ConfigManager.ConfigData loaded = GSON.fromJson(
                "{\"configVersion\":7}",
                ConfigManager.ConfigData.class
        );

        ConfigManager.ConfigData normalized = ConfigManager.withDefaults(loaded);

        assertTrue(normalized.showTabTiers);
        assertTrue(ConfigManager.needsWriteBack(loaded, normalized));
        assertTrue(GSON.toJson(normalized).contains("\"showTabTiers\":true"));
    }

    @Test
    void addsEnabledIndependentDisplayDefaultsToOldConfig() {
        ConfigManager.ConfigData loaded = GSON.fromJson(
                "{\"configVersion\":7}",
                ConfigManager.ConfigData.class
        );

        ConfigManager.ConfigData normalized = ConfigManager.withDefaults(loaded);

        assertTrue(normalized.showWorldNametags);
        assertTrue(normalized.showTabTiers);
        assertTrue(normalized.showChatTiers);
        assertTrue(normalized.showSelf);
        assertFalse(normalized.showPeakInNametag);
        assertTrue(ConfigManager.needsWriteBack(loaded, normalized));
    }

    @Test
    void preservesDisabledIndependentDisplaySettings() {
        ConfigManager.ConfigData loaded = GSON.fromJson("""
                {
                  "configVersion": 8,
                  "showWorldNametags": false,
                  "showTabTiers": false,
                  "showChatTiers": false,
                  "showSelf": false,
                  "showPeakInNametag": true
                }
                """, ConfigManager.ConfigData.class);

        ConfigManager.ConfigData normalized = ConfigManager.withDefaults(loaded);

        assertFalse(normalized.showWorldNametags);
        assertFalse(normalized.showTabTiers);
        assertFalse(normalized.showChatTiers);
        assertFalse(normalized.showSelf);
        assertTrue(normalized.showPeakInNametag);
    }

    @Test
    void removesLegacyUnusedRenderSettingsOnWriteBack() {
        ConfigManager.ConfigData loaded = GSON.fromJson(
                "{\"configVersion\":9,\"drawDistanceBlocks\":32,\"yOffset\":1.0,\"scale\":0.5}",
                ConfigManager.ConfigData.class
        );

        String normalizedJson = GSON.toJson(ConfigManager.withDefaults(loaded));

        assertFalse(normalizedJson.contains("drawDistanceBlocks"));
        assertFalse(normalizedJson.contains("yOffset"));
        assertFalse(normalizedJson.contains("scale"));
    }

    @Test
    void writeReplacesOldFileAndReportsFailure() throws Exception {
        Path file = tempDir.resolve("tiertagger.json");
        Files.writeString(file, "old");
        assertTrue(ConfigManager.write(file, ConfigManager.withDefaults(null)));
        assertTrue(Files.readString(file).contains("\"configVersion\""));

        // A directory in the way makes the target impossible to replace.
        Path blocked = Files.createDirectories(tempDir.resolve("blocked.json").resolve("child")).getParent();
        assertFalse(ConfigManager.write(blocked, ConfigManager.withDefaults(null)));
        assertFalse(Files.exists(tempDir.resolve("blocked.json.tmp")));
    }

    @Test
    void dropsRemovedRefreshIntervalFromOldConfig() {
        ConfigManager.ConfigData old = GSON.fromJson(
                "{\"configVersion\":10,\"refreshMinutes\":30,\"showTabTiers\":false}", ConfigManager.ConfigData.class);
        ConfigManager.ConfigData migrated = ConfigManager.withDefaults(old);

        assertTrue(ConfigManager.needsWriteBack(old, migrated));
        assertFalse(GSON.toJson(migrated).contains("refreshMinutes"));
        assertFalse(migrated.showTabTiers);
    }
}
