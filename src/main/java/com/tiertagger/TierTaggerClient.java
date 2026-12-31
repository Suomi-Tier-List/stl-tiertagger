package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.drawer.SettingsDrawerScreen;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.update.UpdateFinisher;
import com.tiertagger.update.UpdateStatusScreen;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.wheel.HoldKeyTracker;
import com.tiertagger.wheel.KitWheelOverlay;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.concurrent.TimeUnit;

public class TierTaggerClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("SuomiTierTagger");
    private static final DateTimeFormatter STATUS_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final MinecraftClient MC = MinecraftClient.getInstance();

    private static final int NAMETAG_CACHE_MAX = 500;
    public static final Map<String, Text> nametagCache =
            Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Text> eldest) {
                    return size() > NAMETAG_CACHE_MAX;
                }
            });

    public static void clearNametagCache() {
        nametagCache.clear();
    }

    public static void putNametagCache(String key, Text value) {
        nametagCache.put(key, value);
    }

    /** Presses shorter than this open the settings drawer, longer ones open the kit wheel. */
    private static final long WHEEL_HOLD_MILLIS = 180L;
    private static final HoldKeyTracker MENU_KEY_TRACKER = new HoldKeyTracker(WHEEL_HOLD_MILLIS);
    private static KeyBinding openMenuKey;
    private static Screen queuedScreen;
    private UpdateFinisher.PreviousUpdateStatus previousUpdateStatus;
    private long updaterStatusScreenshotAfterNanos = Long.MAX_VALUE;
    private int playerListSyncTicks;

    @Override
    public void onInitializeClient() {
        LOGGER.info("TierTaggerClient.onInitializeClient starting");
        Path modsDirectory = FabricLoader.getInstance().getGameDir().resolve("mods");
        previousUpdateStatus = UpdateFinisher.readPreviousStatus(modsDirectory);
        try {
            RankService.getInstance().start();
        } catch (Throwable t) {
            LOGGER.error("Failed to start RankService; mod will continue without tiers", t);
        }

        try {
            if (ConfigManager.isAutoUpdateEnabled()) {
                UpdateChecker.getInstance().checkAsync();
            }
        } catch (Throwable t) {
            LOGGER.error("Failed to schedule update check", t);
        }

        openMenuKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.suomitiertagger.open_menu",
                GLFW.GLFW_KEY_K,
                KeyBinding.Category.create(Identifier.of("suomitiertagger", "suomitiertagger"))
        ));

        HudElementRegistry.addLast(
                Identifier.of("suomitiertagger", "kit_wheel"),
                (context, tickCounter) -> KitWheelOverlay.getInstance().render(context));

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof TitleScreen
                    && previousUpdateStatus != null) {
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
                                    MC.getNetworkHandler().getPlayerList().stream()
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
                    .then(ClientCommandManager.literal("config")
                        .executes(ctx -> {
                            queuedScreen = new SettingsDrawerScreen();
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("settings")
                        .executes(ctx -> {
                            queuedScreen = new SettingsDrawerScreen();
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("refresh")
                        .executes(ctx -> {
                            sendMessage("tt.message.refreshing");
                            RankService.getInstance().refreshNow().thenAccept(success -> MC.execute(() ->
                                    sendMessage(success ? "tt.message.refreshed" : "tt.message.refresh_failed")));
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("status")
                        .executes(ctx -> {
                            showSyncStatus(RankService.getInstance().getSyncStatus());
                            if (MC != null && MC.player != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                MC.player.sendMessage(Text.translatable(
                                        "tt.status.settings",
                                        a.name(),
                                        Text.translatable(ConfigManager.isSeparatorAdaptive()
                                                ? "tt.separator.adaptive" : "tt.separator.static"),
                                        Text.translatable(ConfigManager.isShowPeakInNametag()
                                                ? "tt.state.on" : "tt.state.off")
                                ), false);
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.player != null) {
                            MC.player.sendMessage(Text.translatable("tt.command.usage"), false);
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
                client.setScreen(queuedScreen);
                queuedScreen = null;
            }
            dropAbandonedDraft(client.currentScreen);

            if (System.nanoTime() >= updaterStatusScreenshotAfterNanos
                    && client.currentScreen instanceof UpdateStatusScreen
                    && FabricLoader.getInstance().isDevelopmentEnvironment()
                    && Boolean.getBoolean("suomitiertagger.captureUpdaterStatus")) {
                updaterStatusScreenshotAfterNanos = Long.MAX_VALUE;
                ScreenshotRecorder.saveScreenshot(client.runDirectory, client.getFramebuffer(), message ->
                        LOGGER.info("Updater status screenshot: {}", message.getString()));
                LOGGER.info("Captured updater status test screenshot");
            }

            if (client != null
                    && client.currentScreen instanceof TitleScreen
                    && previousUpdateStatus != null) {
                showPreviousUpdateStatus(client);
            } else if (client != null
                    && client.currentScreen instanceof TitleScreen
                    && UpdateChecker.State.checked
                    && UpdateChecker.State.latest != null) {
                var info = UpdateChecker.State.latest;
                UpdateChecker.State.latest = null;
                client.setScreen(new UpdateAvailableScreen(client.currentScreen, info));
            }
        });
    }

    /** Called once per frame from the mouse handler. */
    public static void pollMenuKey() {
        if (openMenuKey == null) return;
        boolean clicked = false;
        while (openMenuKey.wasPressed()) clicked = true;
        boolean blocked = MC.currentScreen != null || MC.player == null;
        KitWheelOverlay wheel = KitWheelOverlay.getInstance();
        switch (MENU_KEY_TRACKER.update(openMenuKey.isPressed(), clicked, blocked, System.nanoTime() / 1_000_000L)) {
            case TAP -> queuedScreen = new SettingsDrawerScreen();
            case HOLD_START -> {
                if (!MC.options.hudHidden) wheel.open();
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

    public static boolean isMenuKey(KeyInput event) {
        return openMenuKey != null && openMenuKey.matchesKey(event);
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
        if (MC == null || MC.player == null) return;
        long now = System.currentTimeMillis();
        addStatusLine(Text.translatable("tt.status.title"));
        addStatusLine(Text.translatable("tt.status.last_success", status.lastSuccessfulUpdateMillis() == 0
                ? Text.translatable("tt.status.never")
                : STATUS_TIME.format(Instant.ofEpochMilli(status.lastSuccessfulUpdateMillis()))));
        addStatusLine(Text.translatable("tt.status.failed_endpoints", status.failedEndpoints().isEmpty()
                ? Text.translatable("tt.status.none")
                : String.join(", ", status.failedEndpoints())));
        addStatusLine(Text.translatable(
                "tt.status.player_count", status.loadedPlayerCount(), status.activePlayerCount()));
        addStatusLine(Text.translatable("tt.status.data_age", status.dataAgeMillis() < 0
                ? Text.translatable("tt.status.no_data")
                : formatDuration(status.dataAgeMillis())));
        addStatusLine(Text.translatable("tt.status.next_refresh", status.nextRefreshMillis() <= 0
                ? Text.translatable("tt.status.after_refresh")
                : Text.translatable("tt.status.at_in",
                        STATUS_TIME.format(Instant.ofEpochMilli(status.nextRefreshMillis())),
                        formatDuration(Math.max(0, status.nextRefreshMillis() - now)))));
        addStatusLine(Text.translatable("tt.status.in_progress",
                Text.translatable(status.refreshInProgress() ? "tt.state.yes" : "tt.state.no")));
    }

    private static void sendMessage(String key) {
        if (MC.player != null) MC.player.sendMessage(Text.translatable(key), false);
    }

    private static void addStatusLine(Text text) {
        MC.player.sendMessage(text, false);
    }

    public static String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1_000);
        long days = seconds / 86_400;
        long hours = (seconds % 86_400) / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long remainingSeconds = seconds % 60;
        if (days > 0) return I18n.translate("tt.duration.days_hours", days, hours);
        if (hours > 0) return I18n.translate("tt.duration.hours_minutes", hours, minutes);
        if (minutes > 0) return I18n.translate("tt.duration.minutes_seconds", minutes, remainingSeconds);
        return I18n.translate("tt.duration.seconds", remainingSeconds);
    }

    /**
     * Opens the lookup screen at once and lets it show the loading, so nothing pops up later on its own.
     *
     * @param parent screen to return to afterwards, or null to go back to the game
     */
    public static void displayPlayerTiers(String playerName, @Nullable Screen parent) {
        queuedScreen = new SttPlayerLookupScreen(resolveSttPlayerName(playerName), parent);
    }

    private void showPreviousUpdateStatus(MinecraftClient client) {
        if (client == null || previousUpdateStatus == null) return;
        var status = previousUpdateStatus;
        previousUpdateStatus = null;
        client.setScreen(new UpdateStatusScreen(
                client.currentScreen, FabricLoader.getInstance().getGameDir().resolve("mods"), status));
        LOGGER.info("Showing previous updater status screen: {}", status.state());
        if (FabricLoader.getInstance().isDevelopmentEnvironment()
                && Boolean.getBoolean("suomitiertagger.captureUpdaterStatus")) {
            updaterStatusScreenshotAfterNanos = System.nanoTime()
                    + TimeUnit.SECONDS.toNanos(5L);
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
