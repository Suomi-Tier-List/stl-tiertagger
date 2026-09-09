package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.AdvancedConfigScreen;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.update.UpdateFinisher;
import com.tiertagger.update.UpdateStatusScreen;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.util.Identifier;
import com.tiertagger.util.ScreenMouseEventsCompat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.command.CommandSource;
import org.lwjgl.glfw.GLFW;

import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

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
    private UpdateFinisher.PreviousUpdateStatus previousUpdateStatus;
    private int playerListSyncTicks;

    @Override
    public void onInitializeClient() {
        System.out.println("[SuomiTierTagger] TierTaggerClient.onInitializeClient starting");
        Path modsDirectory = FabricLoader.getInstance().getGameDir().resolve("mods");
        previousUpdateStatus = UpdateFinisher.readPreviousStatus(modsDirectory);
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

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            ScreenMouseEventsCompat.attach(screen);
            if (screen instanceof net.minecraft.client.gui.screen.TitleScreen && previousUpdateStatus != null) {
                client.execute(() -> showPreviousUpdateStatus(client));
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            clearNametagCache();
            syncOnlinePlayers();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearNametagCache();
            RankService.getInstance().setActivePlayerNames(Set.of());
        });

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
                                        net.minecraft.text.Text.translatable("tt.message.refreshing"));
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("status")
                        .executes(ctx -> {
                            showSyncStatus(RankService.getInstance().getSyncStatus());
                            if (MC != null && MC.inGameHud != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.translatable(
                                        "tt.status.settings",
                                        a.name(),
                                        net.minecraft.text.Text.translatable(ConfigManager.isSeparatorAdaptive()
                                                ? "tt.separator.adaptive" : "tt.separator.static"),
                                        net.minecraft.text.Text.translatable(ConfigManager.isShowPeakInNametag()
                                                ? "tt.state.on" : "tt.state.off")
                                ));
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.inGameHud != null) {
                            MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.translatable("tt.command.usage"));
                        }
                        return 1;
                    })
            );

        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++playerListSyncTicks >= 20) {
                playerListSyncTicks = 0;
                syncOnlinePlayers();
            }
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
                    && previousUpdateStatus != null) {
                showPreviousUpdateStatus(client);
            } else if (client != null
                    && client.currentScreen instanceof net.minecraft.client.gui.screen.TitleScreen
                    && UpdateChecker.State.checked
                    && UpdateChecker.State.latest != null) {
                var info = UpdateChecker.State.latest;
                UpdateChecker.State.latest = null;
                client.setScreen(new UpdateAvailableScreen(client.currentScreen, info));
            }
        });
    }

    private static void syncOnlinePlayers() {
        if (MC == null || MC.getNetworkHandler() == null) {
            RankService.getInstance().setActivePlayerNames(Set.of());
            return;
        }
        Set<String> names = new LinkedHashSet<>();
        for (PlayerListEntry entry : MC.getNetworkHandler().getPlayerList()) {
            String name = GameProfileCompat.getName(entry.getProfile());
            if (name != null && !name.isBlank()) names.add(name);
        }
        if (MC.world != null) {
            for (PlayerEntity player : MC.world.getPlayers()) {
                String name = GameProfileCompat.getName(player.getGameProfile());
                if (name != null && !name.isBlank()) names.add(name);
            }
        }
        RankService.getInstance().setActivePlayerNames(names);
    }

    private static void showSyncStatus(RankService.SyncStatus status) {
        if (MC == null || MC.inGameHud == null) return;
        long now = System.currentTimeMillis();
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.title"));
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.last_success", status.lastSuccessfulUpdateMillis() == 0
                ? net.minecraft.text.Text.translatable("tt.status.never")
                : STATUS_TIME.format(Instant.ofEpochMilli(status.lastSuccessfulUpdateMillis()))));
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.failed_endpoints", status.failedEndpoints().isEmpty()
                ? net.minecraft.text.Text.translatable("tt.status.none")
                : String.join(", ", status.failedEndpoints())));
        addStatusLine(net.minecraft.text.Text.translatable(
                "tt.status.player_count", status.loadedPlayerCount(), status.activePlayerCount()));
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.data_age", status.dataAgeMillis() < 0
                ? net.minecraft.text.Text.translatable("tt.status.no_data")
                : formatDuration(status.dataAgeMillis())));
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.next_refresh", status.nextRefreshMillis() <= 0
                ? net.minecraft.text.Text.translatable("tt.status.after_refresh")
                : net.minecraft.text.Text.translatable("tt.status.at_in",
                        STATUS_TIME.format(Instant.ofEpochMilli(status.nextRefreshMillis())),
                        formatDuration(Math.max(0, status.nextRefreshMillis() - now)))));
        addStatusLine(net.minecraft.text.Text.translatable("tt.status.in_progress",
                net.minecraft.text.Text.translatable(status.refreshInProgress() ? "tt.state.yes" : "tt.state.no")));
    }

    private static void addStatusLine(net.minecraft.text.Text text) {
        MC.inGameHud.getChatHud().addMessage(text);
    }

    private static String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1_000);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long remainingSeconds = seconds % 60;
        if (days > 0) return net.minecraft.client.resource.language.I18n.translate("tt.duration.days_hours", days, hours);
        if (hours > 0) return net.minecraft.client.resource.language.I18n.translate("tt.duration.hours_minutes", hours, minutes);
        if (minutes > 0) return net.minecraft.client.resource.language.I18n.translate("tt.duration.minutes_seconds", minutes, remainingSeconds);
        return net.minecraft.client.resource.language.I18n.translate("tt.duration.seconds", remainingSeconds);
    }

    private void displayPlayerTiers(String playerName) {
        if (MC == null) return;
        String resolvedName = resolveSttPlayerName(playerName);
        RankService.getInstance().refreshPlayerNow(resolvedName).whenComplete((success, error) -> {
            if (MC != null) {
                MC.execute(() -> {
                    SttPlayerLookupScreen.ResultData result = SttPlayerLookupScreen.buildResult(MC, resolvedName);
                    queuedScreen = new SttPlayerLookupScreen(result);
                });
            }
        });
    }

    private void showPreviousUpdateStatus(MinecraftClient client) {
        if (client == null || previousUpdateStatus == null) return;
        var status = previousUpdateStatus;
        previousUpdateStatus = null;
        client.setScreen(new UpdateStatusScreen(
                client.currentScreen, FabricLoader.getInstance().getGameDir().resolve("mods"), status));
        System.out.println("[SuomiTierTagger] Showing previous updater status screen: " + status.state());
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
