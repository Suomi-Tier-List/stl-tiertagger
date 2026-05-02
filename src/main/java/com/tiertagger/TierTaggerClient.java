package com.tiertagger;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.tiertagger.config.AdvancedConfigScreen;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.screen.SttPlayerLookupScreen;
import com.tiertagger.update.UpdateAvailableScreen;
import com.tiertagger.update.UpdateChecker;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.KeyBindingCompat;
import com.tiertagger.util.ScreenMouseEventsCompat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.command.CommandSource;
import org.lwjgl.glfw.GLFW;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

public class TierTaggerClient implements ClientModInitializer {
    private static final MinecraftClient MC = MinecraftClient.getInstance();

    public static final Map<String, net.minecraft.text.Text> nametagCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void clearNametagCache() {
        nametagCache.clear();
    }

    private KeyBinding openMenuKey;
    private KeyBinding cycleSlotAKey;
    private KeyBinding cycleSlotBKey;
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

        openMenuKey = KeyBindingHelper.registerKeyBinding(KeyBindingCompat.createKeyBinding(
                "key.suomitiertagger.open_menu",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_K
        ));

        cycleSlotAKey = KeyBindingHelper.registerKeyBinding(KeyBindingCompat.createKeyBinding(
                "key.tiertagger.cycle_slot_a",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_LEFT_BRACKET   // [ = 91
        ));

        cycleSlotBKey = KeyBindingHelper.registerKeyBinding(KeyBindingCompat.createKeyBinding(
                "key.tiertagger.cycle_slot_b",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_BRACKET  // ] = 93
        ));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> ScreenMouseEventsCompat.attach(screen));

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
                            RankService.getInstance().start();
                            clearNametagCache();
                            if (MC != null && MC.inGameHud != null)
                                MC.inGameHud.getChatHud().addMessage(
                                        net.minecraft.text.Text.literal("TierTagger: päivitetään dataa..."));
                            return 1;
                        })
                    )
                    .then(ClientCommandManager.literal("status")
                        .executes(ctx -> {
                            if (MC != null && MC.inGameHud != null) {
                                ConfigManager.SlotPosition a = ConfigManager.getSlotAPosition();
                                ConfigManager.SlotPosition b = ConfigManager.getSlotBPosition();
                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal(
                                        "TierTagger | Slot A: " + a.name() +
                                        " | Slot B: " + b.name() +
                                        " | Erotin: " + (ConfigManager.isSeparatorAdaptive() ? "adaptiivinen" : "staattinen") +
                                        " | Huippu: " + (ConfigManager.isShowPeakInNametag() ? "päällä" : "pois")
                                ));
                            }
                            return 1;
                        })
                    )
                    .executes(ctx -> {
                        if (MC != null && MC.inGameHud != null) {
                            MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("Usage: /stt <playername>"));
                        }
                        return 1;
                    })
            );

            dispatcher.register(ClientCommandManager.literal("suomitiertagger")
                    .then(ClientCommandManager.literal("kit")
                            .then(ClientCommandManager.argument("name", StringArgumentType.greedyString())
                                    .suggests((ctx, builder) -> {
                                        var choices = java.util.List.of("Disabled", "All", "Beast", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace");
                                        return CommandSource.suggestMatching(choices, builder);
                                    })
                                    .executes(ctx -> {
                                        String raw = StringArgumentType.getString(ctx, "name");
                                        String canonical = canonicalizeKitInput(raw);
                                        if (canonical == null && !"Disabled".equalsIgnoreCase(raw)) {
                                            if (MC != null && MC.inGameHud != null) {
                                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("TierTagger: unknown kit '" + raw + "'. Use one of: Disabled, All, Beast, Axe, NethPot, UHC, DiaPot, Crystal, SMP, Mace"));
                                            }
                                            return 0;
                                        }
                                        if ("Disabled".equalsIgnoreCase(raw)) {
                                            ConfigManager.setDisabled(true);
                                            ConfigManager.setSelectedKit("All");
                                            if (MC != null && MC.inGameHud != null) {
                                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("TierTagger: mod disabled"));
                                            }
                                        } else {
                                            ConfigManager.setDisabled(false);
                                            ConfigManager.setSelectedKit(canonical);
                                            if (MC != null && MC.inGameHud != null) {
                                                MC.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("TierTagger: selected kit set to: " + canonical));
                                            }
                                        }
                                        return 1;
                                    })
                            )
                    )
            );
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openMenuKey != null && openMenuKey.wasPressed()) {
                if (MC.currentScreen == null) {
                    MC.setScreen(new AdvancedConfigScreen(null));
                }
            }

            while (cycleSlotAKey != null && cycleSlotAKey.wasPressed()) {
                ConfigManager.SlotPosition next = cyclePosition(ConfigManager.getSlotAPosition());
                ConfigManager.setSlotAPosition(next);
                clearNametagCache();
                if (MC != null && MC.inGameHud != null)
                    MC.inGameHud.getChatHud().addMessage(
                            net.minecraft.text.Text.literal("TierTagger: Slot A → " + next.name()));
            }

            while (cycleSlotBKey != null && cycleSlotBKey.wasPressed()) {
                ConfigManager.SlotPosition next = cyclePosition(ConfigManager.getSlotBPosition());
                ConfigManager.setSlotBPosition(next);
                clearNametagCache();
                if (MC != null && MC.inGameHud != null)
                    MC.inGameHud.getChatHud().addMessage(
                            net.minecraft.text.Text.literal("TierTagger: Slot B → " + next.name()));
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

    private void displayPlayerTiers(String playerName) {
        if (MC == null) return;
        SttPlayerLookupScreen.ResultData result = SttPlayerLookupScreen.buildResult(MC, resolveSttPlayerName(playerName));
        queuedScreen = new SttPlayerLookupScreen(result);
    }

    private static ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
        return switch (current) {
            case LEFT  -> ConfigManager.SlotPosition.RIGHT;
            case RIGHT -> ConfigManager.SlotPosition.OFF;
            case OFF   -> ConfigManager.SlotPosition.LEFT;
        };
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
