package com.tiertagger.update;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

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
    private static final Identifier ICON_TEXTURE = Identifier.of("suomitiertagger", "icon2.png");

    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    private boolean downloading = false;
    private String statusMessage = "";

    private ButtonWidget ignoreButton;
    private ButtonWidget updateButton;
    private ButtonWidget restartButton;
    private ButtonWidget continueButton;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Text.literal("Suomi Tier Tagger - päivitys"));
        this.parent = parent;
        this.info = info;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        ignoreButton = ButtonWidget.builder(
                        Text.literal("Ohita"),
                        button -> close()
                )
                .dimensions(centerX - 100, centerY + 40, 90, 20)
                .build();
        this.addDrawableChild(ignoreButton);

        updateButton = ButtonWidget.builder(
                        Text.literal("Päivitä nyt"),
                        button -> startDownload()
                )
                .dimensions(centerX + 10, centerY + 40, 90, 20)
                .build();
        this.addDrawableChild(updateButton);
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
                        MinecraftClient.getInstance().execute(() -> {
                            statusMessage = "Lataus epäonnistui: tiedosto epätäydellinen";
                            downloading = false;
                            if (ignoreButton != null) { ignoreButton.visible = true; ignoreButton.active = true; }
                            if (updateButton != null) { updateButton.visible = true; updateButton.active = true; }
                        });
                    } else {
                        MinecraftClient.getInstance().execute(() -> {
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

                    MinecraftClient.getInstance().execute(() -> {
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

                MinecraftClient.getInstance().execute(() -> {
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
    public void close() {
        this.client.setScreen(parent);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        // Let the base Screen handle background + widgets (buttons) first.
        super.render(context, mouseX, mouseY, delta);

        int centerX = this.width / 2;
        int y = this.height / 2 - 40;

        // While downloading, only show the progress text.
        if (downloading) {
            if (!statusMessage.isEmpty()) {
                context.drawCenteredTextWithShadow(this.textRenderer,
                        Text.literal(statusMessage), centerX, y, 0xFF00FF00);
            }
            return;
        }

        // After a successful download (restart/continue buttons visible),
        // just show the completion text.
        if (restartButton != null && restartButton.visible) {
            if (!statusMessage.isEmpty()) {
                context.drawCenteredTextWithShadow(this.textRenderer,
                        Text.literal(statusMessage), centerX, y, 0xFF00FF00);
            }
            return;
        }

        // Normal pre-download / error state: show full info.
        // Title in Finnish
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Suomi Tier Taggeristä on uusi versio saatavilla!"),
                centerX, y, 0xFF55FFFF); // light blue
        y += 14;

        // Version info (strip +mc suffix for display)
        String currentDisplay = stripMinecraftSuffix(info.currentVersion);
        String latestDisplay = stripMinecraftSuffix(info.latestVersion);

        // Old version in red
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Nykyinen: " + currentDisplay),
                centerX, y, 0xFFFF5555);
        y += 12;

        // New version in green
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Uusin: " + latestDisplay),
                centerX, y, 0xFF55FF55);
        y += 12;

        // Status message (e.g. errors)
        if (!statusMessage.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal(statusMessage), centerX, y, 0xFF00FF00);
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
            restartButton = ButtonWidget.builder(
                    Text.literal("Käynnistä uudelleen nyt"),
                    button -> {
                        MinecraftClient client = MinecraftClient.getInstance();
                        if (client != null) {
                            client.scheduleStop();
                        }
                    }
            )
            .dimensions(centerX - 140, centerY + 40, 130, 20)
            .build();
        }

        if (continueButton == null) {
            continueButton = ButtonWidget.builder(
                    Text.literal("Jatka peliin"),
                    button -> close()
            )
            .dimensions(centerX + 10, centerY + 40, 130, 20)
            .build();
        }

        this.addDrawableChild(restartButton);
        this.addDrawableChild(continueButton);
    }
}
