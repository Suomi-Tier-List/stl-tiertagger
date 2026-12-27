package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.drawer.SettingsDrawerScreen;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.screen.FirstRunGuideScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.update.UpdateFinisher;
import com.tiertagger.update.UpdateStatusScreen;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.wheel.HoldKeyTracker;
import com.tiertagger.wheel.KitWheelOverlay;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.Instant;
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

    /** Presses shorter than this open the settings drawer, longer ones open the kit wheel. */
    private static final long WHEEL_HOLD_MILLIS = 180L;
    private static final HoldKeyTracker MENU_KEY_TRACKER = new HoldKeyTracker(WHEEL_HOLD_MILLIS);
    private static KeyMapping openMenuKey;
    private static Screen queuedScreen;
    private UpdateFinisher.PreviousUpdateStatus previousUpdateStatus;
    private long updaterStatusScreenshotAfterNanos = Long.MAX_VALUE;
    private int playerListSyncTicks;
    private boolean firstRunOfferedAtTitle;
    private boolean firstRunOfferedInWorld;
    private boolean firstRunPendingInWorld;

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

        openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.suomitiertagger.open_menu",
                GLFW.GLFW_KEY_K,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("suomitiertagger", "suomitiertagger"))
        ));

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("suomitiertagger", "kit_wheel"),
                (context, tickCounter) -> KitWheelOverlay.getInstance().render(context));

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    && previousUpdateStatus != null) {
                client.execute(() -> showPreviousUpdateStatus(client));
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            clearNametagCache();
            syncOnlinePlayers();
            if (!ConfigManager.isOnboardingComplete() && !firstRunOfferedInWorld) {
                firstRunPendingInWorld = true;
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearNametagCache();
            RankService.getInstance().setActivePlayerNames(Set.of());
            firstRunPendingInWorld = false;
        });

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
                                displayPlayerTiers(playerName, null);
                                return 1;
                            })
                    )
                    .then(ClientCommands.literal("config")
                        .executes(ctx -> {
                            queuedScreen = new SettingsDrawerScreen();
                            return 1;
                        })
                    )
                    .then(ClientCommands.literal("settings")
                        .executes(ctx -> {
                            queuedScreen = new SettingsDrawerScreen();
                            return 1;
                        })
                    )
                    .then(ClientCommands.literal("refresh")
                        .executes(ctx -> {
                            RankService.getInstance().refreshNow();
                            clearNametagCache();
                            if (MC != null && MC.player != null)
                                MC.player.sendSystemMessage(
                                        net.minecraft.network.chat.Component.translatable("tt.message.refreshing"));
                            return 1;
                        })
                    )
                    .then(ClientCommands.literal("status")
                        .executes(ctx -> {
                            showSyncStatus(RankService.getInstance().getSyncStatus());
                            if (MC != null && MC.player != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                MC.player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                                        "tt.status.settings",
                                        a.name(),
                                        net.minecraft.network.chat.Component.translatable(ConfigManager.isSeparatorAdaptive()
                                                ? "tt.separator.adaptive" : "tt.separator.static"),
                                        net.minecraft.network.chat.Component.translatable(ConfigManager.isShowPeakInNametag()
                                                ? "tt.state.on" : "tt.state.off")
                                ));
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.player != null) {
                            MC.player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("tt.command.usage"));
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
            if (queuedScreen != null) {
                client.gui.setScreen(queuedScreen);
                queuedScreen = null;
            }
            dropAbandonedDraft(client.gui.screen());

            if (System.nanoTime() >= updaterStatusScreenshotAfterNanos
                    && client.gui.screen() instanceof UpdateStatusScreen
                    && FabricLoader.getInstance().isDevelopmentEnvironment()
                    && Boolean.getBoolean("suomitiertagger.captureUpdaterStatus")) {
                updaterStatusScreenshotAfterNanos = Long.MAX_VALUE;
                Screenshot.grab(client, false);
                System.out.println("[SuomiTierTagger] Captured updater status test screenshot");
            }

            if (client != null
                    && client.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen
                    && previousUpdateStatus != null) {
                showPreviousUpdateStatus(client);
            } else if (client != null
                    && client.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen
                    && !firstRunOfferedAtTitle
                    && !ConfigManager.isOnboardingComplete()) {
                firstRunOfferedAtTitle = true;
                client.gui.setScreen(new FirstRunGuideScreen(client.gui.screen()));
            } else if (client != null
                    && client.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen
                    && UpdateChecker.State.checked
                    && UpdateChecker.State.latest != null) {
                var info = UpdateChecker.State.latest;
                UpdateChecker.State.latest = null;
                client.gui.setScreen(new UpdateAvailableScreen(client.gui.screen(), info));
            }

            if (client != null && firstRunPendingInWorld && !firstRunOfferedInWorld
                    && client.level != null && client.player != null && client.gui.screen() == null) {
                firstRunPendingInWorld = false;
                if (!ConfigManager.isOnboardingComplete()) {
                    firstRunOfferedInWorld = true;
                    client.gui.setScreen(new FirstRunGuideScreen(null));
                }
            }
        });
    }

    /** Called once per frame from the mouse handler. */
    public static void pollMenuKey() {
        if (openMenuKey == null) return;
        boolean clicked = false;
        while (openMenuKey.consumeClick()) clicked = true;
        boolean blocked = MC.gui.screen() != null || MC.player == null;
        KitWheelOverlay wheel = KitWheelOverlay.getInstance();
        switch (MENU_KEY_TRACKER.update(openMenuKey.isDown(), clicked, blocked, System.nanoTime() / 1_000_000L)) {
            case TAP -> queuedScreen = new SettingsDrawerScreen();
            case HOLD_START -> {
                if (!MC.gui.hud.isHidden()) wheel.open();
            }
            case HOLD_END -> wheel.release();
            case HOLD_CANCEL -> wheel.cancel();
            case NONE -> { }
        }
    }

    /** Unsaved settings must not outlive the screens that can still save them. */
    private static void dropAbandonedDraft(@Nullable Screen screen) {
        if (!ConfigManager.isDrafting() || KitWheelOverlay.getInstance().isOpen()
                || screen instanceof SettingsDrawerScreen || screen instanceof SttPlayerLookupScreen) return;
        ConfigManager.discardDraft();
        clearNametagCache();
    }

    public static boolean isMenuKey(KeyEvent event) {
        return openMenuKey != null && openMenuKey.matches(event);
    }

    private static void syncOnlinePlayers() {
        if (MC == null || MC.getConnection() == null) {
            RankService.getInstance().setActivePlayerNames(Set.of());
            return;
        }
        Set<String> names = new LinkedHashSet<>();
        // Some servers deliberately limit the tab-list, so it cannot be the
        // sole source of names for the visible-player rank lookup.
        for (PlayerInfo entry : MC.getConnection().getOnlinePlayers()) {
            String name = GameProfileCompat.getName(entry.getProfile());
            if (name != null && !name.isBlank()) names.add(name);
        }
        if (MC.level != null) {
            for (Player player : MC.level.players()) {
                String name = GameProfileCompat.getName(player.getGameProfile());
                if (name != null && !name.isBlank()) names.add(name);
            }
        }
        RankService.getInstance().setActivePlayerNames(names);
    }

    private static void showSyncStatus(RankService.SyncStatus status) {
        if (MC == null || MC.player == null) return;
        long now = System.currentTimeMillis();
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.title"));
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.last_success", status.lastSuccessfulUpdateMillis() == 0
                ? net.minecraft.network.chat.Component.translatable("tt.status.never")
                : STATUS_TIME.format(Instant.ofEpochMilli(status.lastSuccessfulUpdateMillis()))));
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.failed_endpoints", status.failedEndpoints().isEmpty()
                ? net.minecraft.network.chat.Component.translatable("tt.status.none")
                : String.join(", ", status.failedEndpoints())));
        addStatusLine(net.minecraft.network.chat.Component.translatable(
                "tt.status.player_count", status.loadedPlayerCount(), status.activePlayerCount()));
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.data_age", status.dataAgeMillis() < 0
                ? net.minecraft.network.chat.Component.translatable("tt.status.no_data")
                : formatDuration(status.dataAgeMillis())));
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.next_refresh", status.nextRefreshMillis() <= 0
                ? net.minecraft.network.chat.Component.translatable("tt.status.after_refresh")
                : net.minecraft.network.chat.Component.translatable("tt.status.at_in",
                        STATUS_TIME.format(Instant.ofEpochMilli(status.nextRefreshMillis())),
                        formatDuration(Math.max(0, status.nextRefreshMillis() - now)))));
        addStatusLine(net.minecraft.network.chat.Component.translatable("tt.status.in_progress",
                net.minecraft.network.chat.Component.translatable(status.refreshInProgress() ? "tt.state.yes" : "tt.state.no")));
    }

    private static void addStatusLine(net.minecraft.network.chat.Component text) {
        MC.player.sendSystemMessage(text);
    }

    public static String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1_000);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long remainingSeconds = seconds % 60;
        if (days > 0) return net.minecraft.client.resources.language.I18n.get("tt.duration.days_hours", days, hours);
        if (hours > 0) return net.minecraft.client.resources.language.I18n.get("tt.duration.hours_minutes", hours, minutes);
        if (minutes > 0) return net.minecraft.client.resources.language.I18n.get("tt.duration.minutes_seconds", minutes, remainingSeconds);
        return net.minecraft.client.resources.language.I18n.get("tt.duration.seconds", remainingSeconds);
    }

    /** @param parent screen to return to afterwards, or null to go back to the game */
    public static void displayPlayerTiers(String playerName, @Nullable Screen parent) {
        if (MC == null) return;
        String resolvedName = resolveSttPlayerName(playerName);
        // The service reuses a current cached profile and fetches only a missing
        // or stale one, including for players outside the current world.
        RankService.getInstance().refreshPlayerNow(resolvedName).whenComplete((success, error) -> {
            if (MC != null) {
                MC.execute(() -> {
                    // The player closed the drawer while the lookup was loading.
                    if (parent != null && MC.gui.screen() != parent) return;
                    SttPlayerLookupScreen.ResultData result = SttPlayerLookupScreen.buildResult(MC, resolvedName);
                    SttPlayerLookupScreen lookupScreen = new SttPlayerLookupScreen(result, parent);
                    queuedScreen = lookupScreen;
                });
            }
        });
    }

    private void showPreviousUpdateStatus(Minecraft client) {
        if (client == null || previousUpdateStatus == null) return;
        var status = previousUpdateStatus;
        previousUpdateStatus = null;
        client.gui.setScreen(new UpdateStatusScreen(
                client.gui.screen(), FabricLoader.getInstance().getGameDir().resolve("mods"), status));
        System.out.println("[SuomiTierTagger] Showing previous updater status screen: " + status.state());
        if (FabricLoader.getInstance().isDevelopmentEnvironment()
                && Boolean.getBoolean("suomitiertagger.captureUpdaterStatus")) {
            updaterStatusScreenshotAfterNanos = System.nanoTime()
                    + java.util.concurrent.TimeUnit.SECONDS.toNanos(5L);
        }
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
