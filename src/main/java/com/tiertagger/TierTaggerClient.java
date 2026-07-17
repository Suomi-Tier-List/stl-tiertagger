package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.AdvancedConfigScreen;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.resources.Identifier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import org.jetbrains.annotations.Nullable;

import com.tiertagger.net.PlayerSkinCache;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class TierTaggerClient implements ClientModInitializer {
    private static final Minecraft MC = Minecraft.getInstance();

    private static final int NAMETAG_CACHE_MAX = 500;
    public static final Map<String, net.minecraft.network.chat.Component> nametagCache =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, net.minecraft.network.chat.Component> eldest) {
                    return size() > NAMETAG_CACHE_MAX;
                }
            });

    public static void clearNametagCache() {
        nametagCache.clear();
    }

    public static void putNametagCache(String key, net.minecraft.network.chat.Component value) {
        nametagCache.put(key, value);
    }

    private KeyMapping openMenuKey;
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

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.suomitiertagger.open_menu",
                GLFW.GLFW_KEY_K,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("suomitiertagger", "suomitiertagger"))
        ));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearNametagCache());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> clearNametagCache());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("stt")
                    .then(ClientCommands.argument("player", StringArgumentType.greedyString())
                            .suggests((ctx, builder) -> {
                                if (MC != null && MC.getConnection() != null) {
                                    MC.getConnection().getOnlinePlayers().stream()
                                            .map(info -> GameProfileCompat.getName(info.getProfile()))
                                            .filter(name -> name != null && !name.isBlank())
                                            .forEach(builder::suggest);
                                }
                                return builder.buildFuture();
                            })
                            .executes(ctx -> {
                                String playerName = StringArgumentType.getString(ctx, "player");
                                displayPlayerTiers(playerName);
                                return 1;
                            })
                    )
                    .then(ClientCommands.literal("refresh")
                        .executes(ctx -> {
                            RankService.getInstance().start();
                            clearNametagCache();
                            if (MC != null && MC.player != null)
                                MC.player.sendSystemMessage(
                                        net.minecraft.network.chat.Component.literal("SuomiTierTagger: päivitetään dataa..."));
                            return 1;
                        })
                    )
                    .then(ClientCommands.literal("status")
                        .executes(ctx -> {
                            if (MC != null && MC.player != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                MC.player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                                        "TierTagger | Slot A: " + a.name() +
                                        " | Erotin: " + (ConfigManager.isSeparatorAdaptive() ? "adaptiivinen" : "staattinen") +
                                        " | Huippu: " + (ConfigManager.isShowPeakInNametag() ? "päällä" : "pois")
                                ));
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.player != null) {
                            MC.player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Käyttöohje: /stt <pelaajannimi>"));
                        }
                        return 1;
                    })
            );

        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey != null && openMenuKey.consumeClick()) {
                if (MC.gui.screen() == null) {
                    MC.gui.setScreen(new AdvancedConfigScreen(null));
                }
            }


            if (queuedScreen != null) {
                client.gui.setScreen(queuedScreen);
                queuedScreen = null;
            }

            if (client != null
                    && client.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen
                    && UpdateChecker.State.checked
                    && UpdateChecker.State.latest != null) {
                var info = UpdateChecker.State.latest;
                UpdateChecker.State.latest = null;
                client.gui.setScreen(new UpdateAvailableScreen(client.gui.screen(), info));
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

    private void displayPlayerTiers(String playerName) {
        if (MC == null) return;
        String resolved = resolveSttPlayerName(playerName);

        // If player is online, UUID is already known — open screen immediately
        if (MC.getConnection() != null && resolved != null) {
            String lower = resolved.toLowerCase(Locale.ROOT);
            for (PlayerInfo entry : MC.getConnection().getOnlinePlayers()) {
                String profileName = GameProfileCompat.getName(entry.getProfile());
                if (profileName != null && profileName.toLowerCase(Locale.ROOT).equals(lower)) {
                    UUID uuid = GameProfileCompat.getUuid(entry.getProfile());
                    queuedScreen = new SttPlayerLookupScreen(SttPlayerLookupScreen.buildResult(MC, resolved, uuid));
                    return;
                }
            }
        }

        // Player offline — fetch UUID from Mojang, then open screen on game thread
        final String finalResolved = resolved;
        PlayerSkinCache.resolveUuidAsync(finalResolved).thenAccept(uuid ->
                MC.execute(() -> queuedScreen = new SttPlayerLookupScreen(
                        SttPlayerLookupScreen.buildResult(MC, finalResolved, uuid)))
        ).exceptionally(ex -> {
            System.err.println("[TierTagger] UUID resolve error for '" + finalResolved + "': " + ex);
            MC.execute(() -> queuedScreen = new SttPlayerLookupScreen(
                    SttPlayerLookupScreen.buildResult(MC, finalResolved, null)));
            return null;
        });
    }


    private static @Nullable String resolveSttPlayerName(String playerName) {
        if (playerName == null) {
            return null;
        }

        String trimmed = playerName.trim();
        if (trimmed.isBlank()) {
            return trimmed;
        }

        if (MC == null || MC.getConnection() == null) {
            return trimmed;
        }

        String lowerQuery = trimmed.toLowerCase(Locale.ROOT);
        for (PlayerInfo entry : MC.getConnection().getOnlinePlayers()) {
            String profileName = GameProfileCompat.getName(entry.getProfile());
            if (profileName != null && profileName.toLowerCase(Locale.ROOT).equals(lowerQuery)) {
                return profileName;
            }
        }

        return trimmed;
    }
}
