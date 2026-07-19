package com.tiertagger.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigManagerTest {
    private static final Gson GSON = new Gson();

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
        assertTrue(normalized.showIcons);
        assertTrue(normalized.showRetiredPrefix);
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
                  "showIcons": false,
                  "showRetiredPrefix": false,
                  "showPeakInNametag": true
                }
                """, ConfigManager.ConfigData.class);

        ConfigManager.ConfigData normalized = ConfigManager.withDefaults(loaded);

        assertFalse(normalized.showWorldNametags);
        assertFalse(normalized.showTabTiers);
        assertFalse(normalized.showChatTiers);
        assertFalse(normalized.showSelf);
        assertFalse(normalized.showIcons);
        assertFalse(normalized.showRetiredPrefix);
        assertTrue(normalized.showPeakInNametag);
    }
}
