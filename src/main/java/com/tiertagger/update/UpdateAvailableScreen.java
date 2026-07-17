package com.tiertagger.update;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Simple GUI popup that informs the player about a new version and
 * can download the updated JAR into the mods directory.
 */
public class UpdateAvailableScreen extends Screen {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");
    private static final int ICON_SIZE = 48;

    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    private boolean downloading = false;
    private String statusMessage = "";

    private Button ignoreButton;
    private Button updateButton;
    private Button restartButton;
    private Button continueButton;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Component.literal("Suomi Tier Tagger - päivitys"));
        this.parent = parent;
        this.info = info;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        ignoreButton = Button.builder(
                        Component.literal("Ohita"),
                        button -> onClose()
                )
                .bounds(centerX - 100, centerY + 40, 90, 20)
                .build();
        this.addRenderableWidget(ignoreButton);

        updateButton = Button.builder(
                        Component.literal("Päivitä nyt"),
                        button -> startDownload()
                )
                .bounds(centerX + 10, centerY + 40, 90, 20)
                .build();
        this.addRenderableWidget(updateButton);
    }

    private void startDownload() {
        if (downloading) return;
        downloading = true;
        statusMessage = "Ladataan päivitystä...";

        // Piilota alkuperäiset Ohita/Päivitä-napit latauksen ajaksi
        if (ignoreButton != null) {
            ignoreButton.visible = false;
            ignoreButton.active = false;
        }
        if (updateButton != null) {
            updateButton.visible = false;
            updateButton.active = false;
        }

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        String mcVer = UpdateChecker.resolveMinecraftVersion();
        String versionForFile = info.latestVersion;
        if (versionForFile != null && !versionForFile.contains("mc" + mcVer)) {
            versionForFile = versionForFile + "+mc" + mcVer;
        }
        String fileName = "suomitiertagger-" + versionForFile + ".jar";
        Path target = modsDir.resolve(fileName);

        CompletableFuture.runAsync(() -> {
            try {
                // Ensure mods directory exists before we stream to the file path.
                java.nio.file.Files.createDirectories(modsDir);
                HttpRequest req = HttpRequest.newBuilder(URI.create(info.downloadUrl))
                        .timeout(Duration.ofMinutes(5))
                        .GET()
                        .build();

                HttpResponse<Path> resp = http.send(req, HttpResponse.BodyHandlers.ofFile(target));
                int code = resp.statusCode();
                if (code / 100 == 2) {
                    java.util.OptionalLong contentLength = resp.headers().firstValueAsLong("content-length");
                    long written = java.nio.file.Files.size(target);
                    if (contentLength.isPresent() && contentLength.getAsLong() != written) {
                        try { java.nio.file.Files.deleteIfExists(target); } catch (Exception ignored) {}
                        Minecraft.getInstance().execute(() -> {
                            statusMessage = "Lataus epäonnistui: tiedosto epätäydellinen";
                            downloading = false;
                            if (ignoreButton != null) { ignoreButton.visible = true; ignoreButton.active = true; }
                            if (updateButton != null) { updateButton.visible = true; updateButton.active = true; }
                        });
                    } else {
                        Minecraft.getInstance().execute(() -> {
                            statusMessage = "Lataus valmis. Käynnistä Minecraft uudelleen ja poista vanha suomitiertagger-jar mods-kansiosta manuaalisesti.";
                            downloading = false;
                            showPostDownloadButtons();
                        });
                    }
                } else {
                    // Clean up the tiny/invalid file so it doesn't look like a broken mod.
                    try {
                        java.nio.file.Files.deleteIfExists(target);
                    } catch (Exception ignored) {}

                    Minecraft.getInstance().execute(() -> {
                        statusMessage = "Lataus epäonnistui: HTTP " + code;
                        downloading = false;
                        // Näytä alkuperäiset napit uudelleen, jotta käyttäjä voi yrittää uudestaan.
                        if (ignoreButton != null) {
                            ignoreButton.visible = true;
                            ignoreButton.active = true;
                        }
                        if (updateButton != null) {
                            updateButton.visible = true;
                            updateButton.active = true;
                        }
                    });
                }
            } catch (Exception e) {
                try {
                    java.nio.file.Files.deleteIfExists(target);
                } catch (Exception ignored) {}

                Minecraft.getInstance().execute(() -> {
                    statusMessage = "Latausvirhe: " + e.getClass().getSimpleName();
                    downloading = false;
                    if (ignoreButton != null) {
                        ignoreButton.visible = true;
                        ignoreButton.active = true;
                    }
                    if (updateButton != null) {
                        updateButton.visible = true;
                        updateButton.active = true;
                    }
                });
            }
        });
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Let the base Screen handle background + widgets (buttons) first.
        super.extractRenderState(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int y = this.height / 2 - 40;

        // While downloading, only show the progress text.
        if (downloading) {
            if (!statusMessage.isEmpty()) {
                context.centeredText(this.font,
                        Component.literal(statusMessage), centerX, y, 0xFF00FF00);
            }
            return;
        }

        // After a successful download (restart/continue buttons visible),
        // just show the completion text.
        if (restartButton != null && restartButton.visible) {
            if (!statusMessage.isEmpty()) {
                context.centeredText(this.font,
                        Component.literal(statusMessage), centerX, y, 0xFF00FF00);
            }
            return;
        }

        // Normal pre-download / error state: show full info.
        context.blit(RenderPipelines.GUI_TEXTURED, ICON_TEXTURE,
                centerX - ICON_SIZE / 2, y - ICON_SIZE - 10,
                0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);

        // Title in Finnish
        context.centeredText(this.font,
                Component.literal("Suomi Tier Taggeristä on uusi versio saatavilla!"),
                centerX, y, 0xFF55FFFF); // light blue
        y += 14;

        // Version info (strip +mc suffix for display)
        String currentDisplay = stripMinecraftSuffix(info.currentVersion);
        String latestDisplay = stripMinecraftSuffix(info.latestVersion);

        // Old version in red
        context.centeredText(this.font,
                Component.literal("Nykyinen: " + currentDisplay),
                centerX, y, 0xFFFF5555);
        y += 12;

        // New version in green
        context.centeredText(this.font,
                Component.literal("Uusin: " + latestDisplay),
                centerX, y, 0xFF55FF55);
        y += 12;

        // Status message (e.g. errors)
        if (!statusMessage.isEmpty()) {
            context.centeredText(this.font,
                    Component.literal(statusMessage), centerX, y, 0xFF00FF00);
        }
    }

    private static String stripMinecraftSuffix(String version) {
        if (version == null) return "";
        int idx = version.indexOf("+mc");
        if (idx >= 0) {
            return version.substring(0, idx);
        }
        return version;
    }

    private void showPostDownloadButtons() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        if (restartButton == null) {
            restartButton = Button.builder(
                    Component.literal("Käynnistä uudelleen nyt"),
                    button -> {
                        Minecraft client = Minecraft.getInstance();
                        if (client != null) {
                            client.stop();
                        }
                    }
            )
            .bounds(centerX - 140, centerY + 40, 130, 20)
            .build();
        }

        if (continueButton == null) {
            continueButton = Button.builder(
                    Component.literal("Jatka peliin"),
                    button -> onClose()
            )
            .bounds(centerX + 10, centerY + 40, 130, 20)
            .build();
        }

        this.addRenderableWidget(restartButton);
        this.addRenderableWidget(continueButton);
    }
}
