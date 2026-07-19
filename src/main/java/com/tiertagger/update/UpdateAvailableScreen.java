package com.tiertagger.update;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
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
            .followRedirects(HttpClient.Redirect.NORMAL)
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
                        button -> startVerifiedDownload()
                )
                .dimensions(centerX + 10, centerY + 40, 90, 20)
                .build();
        this.addDrawableChild(updateButton);
    }

    private void startVerifiedDownload() {
        if (downloading) return;
        if (info.sha256 == null || !info.sha256.trim().matches("(?i)[0-9a-f]{64}")) {
            statusMessage = "P\u00E4ivitys estetty: SHA-256-tarkistussumma puuttuu";
            return;
        }

        downloading = true;
        statusMessage = "Ladataan ja tarkistetaan p\u00E4ivityst\u00E4...";
        setInitialButtonsVisible(false);

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        Path currentJar = findCurrentJar().orElse(null);
        String minecraftVersion = UpdateChecker.resolveMinecraftVersion();
        CompletableFuture.runAsync(() -> {
            try {
                UpdateInstaller.InstallResult result = UpdateInstaller.downloadAndInstall(
                        http, info, modsDir, minecraftVersion, currentJar);
                MinecraftClient.getInstance().execute(() -> {
                    statusMessage = result.disabledOldJar() == null
                            ? "P\u00E4ivitys asennettu. K\u00E4ynnist\u00E4 Minecraft uudelleen."
                            : "P\u00E4ivitys asennettu; vanha JAR poistettu k\u00E4yt\u00F6st\u00E4. K\u00E4ynnist\u00E4 uudelleen.";
                    downloading = false;
                    showPostDownloadButtons();
                });
            } catch (Exception e) {
                MinecraftClient.getInstance().execute(() -> {
                    statusMessage = "P\u00E4ivitys ep\u00E4onnistui: " + safeErrorMessage(e);
                    downloading = false;
                    setInitialButtonsVisible(true);
                });
            }
        });
    }

    private Optional<Path> findCurrentJar() {
        return FabricLoader.getInstance().getModContainer("suomitiertagger")
                .stream()
                .flatMap(container -> container.getOrigin().getPaths().stream())
                .filter(path -> path.getFileName() != null && path.getFileName().toString().endsWith(".jar"))
                .findFirst();
    }

    private void setInitialButtonsVisible(boolean visible) {
        if (ignoreButton != null) {
            ignoreButton.visible = visible;
            ignoreButton.active = visible;
        }
        if (updateButton != null) {
            updateButton.visible = visible;
            updateButton.active = visible;
        }
    }

    private static String safeErrorMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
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
