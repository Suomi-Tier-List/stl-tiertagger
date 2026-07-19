package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.AdvancedConfigScreen;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.util.Identifier;
import com.tiertagger.util.ScreenMouseEventsCompat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.command.CommandSource;
import org.lwjgl.glfw.GLFW;

import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

public class TierTaggerClient implements ClientModInitializer {
    private static final DateTimeFormatter STATUS_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final MinecraftClient MC = MinecraftClient.getInstance();

    private static final int NAMETAG_CACHE_MAX = 500;
    public static final Map<String, net.minecraft.text.Text> nametagCache =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, net.minecraft.text.Text> eldest) {
                    return size() > NAMETAG_CACHE_MAX;
                }
            });

    public static void clearNametagCache() {
        nametagCache.clear();
    }

    public static void putNametagCache(String key, net.minecraft.text.Text value) {
        nametagCache.put(key, value);
    }

    private KeyBinding openMenuKey;
    private Screen queuedScreen;

    @Override
    public void onInitializeClient() {
        System.out.println("[SuomiTierTagger] TierTaggerClient.onInitializeClient starting");
        try {
            RankService.getInstance().start();
        } catch (Throwable t) {
            System.err.println("[SuomiTierTagger] Failed to start RankService; mod will continue without tiers");
            t.printStackTrace();
        }

        try {
            if (ConfigManager.isAutoUpdateEnabled()) {
                UpdateChecker.getInstance().checkAsync();
            }
        } catch (Throwable t) {
            System.err.println("[SuomiTierTagger] Failed to schedule update check");
            t.printStackTrace();
        }

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.suomitiertagger.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                new KeyBinding.Category(Identifier.of("suomitiertagger", "suomitiertagger"))
        ));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> ScreenMouseEventsCompat.attach(screen));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> clearNametagCache());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearNametagCache());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("stt")
                    .then(ClientCommandManager.argument("player", StringArgumentType.greedyString())
                            .suggests((ctx, builder) -> {
                                if (MC != null && MC.getNetworkHandler() != null) {
                                            return CommandSource.suggestMatching(
                                                    MC.getNetworkHandler().getPlayerList().stream()
                                                            .map(info -> GameProfileCompat.getName(info.getProfile()))
                                                            .filter(name -> name != null && !name.isBlank()),
                                            builder
                                    );
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> {
                                String playerName = StringArgumentType.getString(ctx, "player");
                                displayPlayerTiers(playerName);
                                return 1;
                            })
                    )
                    .then(ClientCommandManager.literal("refresh")
                        .executes(ctx -> {
                            RankService.getInstance().refreshNow();
                            clearNametagCache();
                            if (MC != null && MC.inGameHud != null)
                                MC.inGameHud.getChatHud().addMessage(
                                        net.minecraft.text.Text.literal("SuomiTierTagger: päivitetään dataa..."));
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("status")
                        .executes(ctx -> {
                            showSyncStatus(RankService.getInstance().getSyncStatus());
                            if (MC != null && MC.inGameHud != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal(
                                        "TierTagger | Slot A: " + a.name() +
                                        " | Erotin: " + (ConfigManager.isSeparatorAdaptive() ? "adaptiivinen" : "staattinen") +
                                        " | Huippu: " + (ConfigManager.isShowPeakInNametag() ? "päällä" : "pois")
                                ));
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.inGameHud != null) {
                            MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("Käyttöohje: /stt <pelaajannimi>"));
                        }
                        return 1;
                    })
            );

        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey != null && openMenuKey.wasPressed()) {
                if (MC.currentScreen == null) {
                    MC.setScreen(new AdvancedConfigScreen(null));
                }
            }

            if (queuedScreen != null) {
                client.setScreen(queuedScreen);
                queuedScreen = null;
            }

            if (client != null
                    && client.currentScreen instanceof net.minecraft.client.gui.screen.TitleScreen
                    && UpdateChecker.State.checked
                    && UpdateChecker.State.latest != null) {
                var info = UpdateChecker.State.latest;
                UpdateChecker.State.latest = null;
                client.setScreen(new UpdateAvailableScreen(client.currentScreen, info));
            }
        });
    }

    private static String canonicalizeKitInput(String s) {
        if (s == null) return null;
        String t = s;
        int i = 0;
        while (i < t.length() && !Character.isLetterOrDigit(t.charAt(i))) i++;
        t = t.substring(i).trim();
        String[] choices = {"Disabled", "All", "Beast", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace"};
        for (String c : choices) {
            if (c.equalsIgnoreCase(t)) return c;
        }
        return null;
    }

    private static void showSyncStatus(RankService.SyncStatus status) {
        if (MC == null || MC.inGameHud == null) return;
        long now = System.currentTimeMillis();
        addStatusLine("TierTagger sync status");
        addStatusLine("Last successful update: " + (status.lastSuccessfulUpdateMillis() == 0
                ? "never"
                : STATUS_TIME.format(Instant.ofEpochMilli(status.lastSuccessfulUpdateMillis()))));
        addStatusLine("Failed endpoints: " + (status.failedEndpoints().isEmpty()
                ? "none"
                : String.join(", ", status.failedEndpoints())));
        addStatusLine("Loaded player count: " + status.loadedPlayerCount());
        addStatusLine("Current data age: " + (status.dataAgeMillis() < 0
                ? "no successful data"
                : formatDuration(status.dataAgeMillis())));
        addStatusLine("Next refresh: " + (status.nextRefreshMillis() <= 0
                ? "after current refresh"
                : STATUS_TIME.format(Instant.ofEpochMilli(status.nextRefreshMillis()))
                        + " (in " + formatDuration(Math.max(0, status.nextRefreshMillis() - now)) + ")"));
        addStatusLine("Refresh in progress: " + (status.refreshInProgress() ? "yes" : "no"));
    }

    private static void addStatusLine(String text) {
        MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal(text));
    }

    private static String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1_000);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long remainingSeconds = seconds % 60;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + remainingSeconds + "s";
        return remainingSeconds + "s";
    }

    private void displayPlayerTiers(String playerName) {
        if (MC == null) return;
        SttPlayerLookupScreen.ResultData result = SttPlayerLookupScreen.buildResult(MC, resolveSttPlayerName(playerName));
        queuedScreen = new SttPlayerLookupScreen(result);
    }


    private static @Nullable String resolveSttPlayerName(String playerName) {
        if (playerName == null) {
            return null;
        }

        String trimmed = playerName.trim();
        if (trimmed.isBlank()) {
            return trimmed;
        }

        if (MC == null || MC.getNetworkHandler() == null) {
            return trimmed;
        }

        String lowerQuery = trimmed.toLowerCase(Locale.ROOT);
        for (PlayerListEntry entry : MC.getNetworkHandler().getPlayerList()) {
            String profileName = GameProfileCompat.getName(entry.getProfile());
            if (profileName != null && profileName.toLowerCase(Locale.ROOT).equals(lowerQuery)) {
                return profileName;
            }
        }

        return trimmed;
    }
}
