package com.tiertagger.update;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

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
    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private boolean downloading = false;
    private String statusMessage = "";
    private boolean statusIsError = false;

    private ButtonWidget ignoreButton;
    private ButtonWidget updateButton;
    private ButtonWidget restartButton;
    private ButtonWidget continueButton;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Text.translatable("tt.update.title"));
        this.parent = parent;
        this.info = info;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int centerY = this.height / 2;

        ignoreButton = ButtonWidget.builder(
                        Text.translatable("tt.update.skip"),
                        button -> close()
                )
                .dimensions(centerX - 100, centerY + 40, 90, 20)
                .build();
        this.addDrawableChild(ignoreButton);

        updateButton = ButtonWidget.builder(
                        Text.translatable("tt.update.now"),
                        button -> startVerifiedDownload()
                )
                .dimensions(centerX + 10, centerY + 40, 90, 20)
                .build();
        this.addDrawableChild(updateButton);
    }

    private void startVerifiedDownload() {
        if (downloading) return;
        if (info.sha256 == null || !info.sha256.trim().matches("(?i)[0-9a-f]{64}")) {
            statusMessage = I18n.translate("tt.update.missing_checksum");
            statusIsError = true;
            return;
        }

        downloading = true;
        statusMessage = I18n.translate("tt.update.downloading");
        statusIsError = false;
        setInitialButtonsVisible(false);

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        Path currentJar = findCurrentJar().orElse(null);
        String minecraftVersion = UpdateChecker.resolveMinecraftVersion();
        CompletableFuture.runAsync(() -> {
            try {
                UpdateInstaller.InstallResult result = UpdateInstaller.downloadAndInstall(
                        http, info, modsDir, minecraftVersion, currentJar);
                MinecraftClient.getInstance().execute(() -> {
                    statusMessage = result.deferred()
                            ? I18n.translate("tt.update.staged")
                            : I18n.translate("tt.update.installed");
                    statusIsError = false;
                    downloading = false;
                    showPostDownloadButtons();
                });
            } catch (Exception e) {
                MinecraftClient.getInstance().execute(() -> {
                    statusMessage = I18n.translate("tt.update.failed", safeErrorMessage(e));
                    statusIsError = true;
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
            drawWrappedStatus(context, centerX, y);
            return;
        }

        // After a successful download (restart/continue buttons visible),
        // just show the completion text.
        if (restartButton != null && restartButton.visible) {
            drawWrappedStatus(context, centerX, y);
            return;
        }

        // Normal pre-download / error state: show full info.
        // Title in Finnish
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("tt.update.available"),
                centerX, y, 0xFF55FFFF); // light blue
        y += 14;

        // Version info (strip +mc suffix for display)
        String currentDisplay = stripMinecraftSuffix(info.currentVersion);
        String latestDisplay = stripMinecraftSuffix(info.latestVersion);

        // Old version in red
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("tt.update.current", currentDisplay),
                centerX, y, 0xFFFF5555);
        y += 12;

        // New version in green
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable("tt.update.latest", latestDisplay),
                centerX, y, 0xFF55FF55);
        y += 12;

        // Status message (e.g. errors)
        if (!statusMessage.isEmpty()) {
            drawWrappedStatus(context, centerX, y);
        }
    }

    private void drawWrappedStatus(DrawContext context, int centerX, int y) {
        if (statusMessage.isEmpty()) return;
        int maxWidth = Math.max(120, this.width - 40);
        int color = statusIsError ? 0xFFFF5555 : 0xFF55FF55;
        for (var line : this.textRenderer.wrapLines(Text.literal(statusMessage), maxWidth)) {
            context.drawCenteredTextWithShadow(this.textRenderer, line, centerX, y, color);
            y += this.textRenderer.fontHeight + 2;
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
                    Text.translatable("tt.update.restart"),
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
                    Text.translatable("tt.update.continue"),
                    button -> close()
            )
            .dimensions(centerX + 10, centerY + 40, 130, 20)
            .build();
        }

        this.addDrawableChild(restartButton);
        this.addDrawableChild(continueButton);
    }
}
