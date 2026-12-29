package com.tiertagger.update;

import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Tells about a new version and can download it into the mods directory. */
public final class UpdateAvailableScreen extends Screen {
    private enum Stage { OFFER, DOWNLOADING, READY }

    private static final int HEIGHT = 156;
    private static final int PAD = 10;

    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private Stage stage = Stage.OFFER;
    private Component error;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Component.translatable("tt.update.title"));
        this.parent = parent;
        this.info = info;
    }

    private int panelWidth() { return Math.min(width - 16, 340); }
    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - HEIGHT) / 2; }

    @Override
    protected void init() {
        if (stage == Stage.DOWNLOADING) return;
        boolean offer = stage == Stage.OFFER;
        int buttonWidth = Math.min(130, (panelWidth() - PAD * 3) / 2);
        int y = panelY() + HEIGHT - 26;
        addRenderableWidget(new HudButton(panelX() + PAD, y, buttonWidth, 20,
                Component.translatable(offer ? "tt.update.skip" : "tt.update.continue"), null,
                HudPaint::secondary, this::onClose));
        addRenderableWidget(new HudButton(panelX() + panelWidth() - PAD - buttonWidth, y, buttonWidth, 20,
                Component.translatable(offer ? "tt.update.now" : "tt.update.exit"), null,
                HudPaint::primary, offer ? this::startVerifiedDownload : () -> minecraft.stop()));
    }

    private void startVerifiedDownload() {
        if (!UpdateInstaller.hasValidHash(info.hashAlgorithm, info.hash)) {
            error = Component.translatable("tt.update.missing_checksum");
            return;
        }
        show(Stage.DOWNLOADING, null);

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        Path currentJar = findCurrentJar().orElse(null);
        String minecraftVersion = UpdateChecker.resolveMinecraftVersion();
        CompletableFuture.runAsync(() -> {
            try {
                UpdateInstaller.downloadAndInstall(http, info, modsDir, minecraftVersion, currentJar);
                Minecraft.getInstance().execute(() -> show(Stage.READY, null));
            } catch (Exception e) {
                Minecraft.getInstance().execute(() ->
                        show(Stage.OFFER, Component.translatable("tt.update.failed", safeErrorMessage(e))));
            }
        });
    }

    private void show(Stage next, Component nextError) {
        stage = next;
        error = nextError;
        rebuildWidgets();
    }

    private static Optional<Path> findCurrentJar() {
        return FabricLoader.getInstance().getModContainer("suomitiertagger")
                .stream()
                .flatMap(container -> container.getOrigin().getPaths().stream())
                .filter(path -> path.getFileName() != null && path.getFileName().toString().endsWith(".jar"))
                .findFirst();
    }

    private static String safeErrorMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // In a world the scrim below is enough, on the title screen the panorama belongs behind it.
        if (minecraft.level == null) super.extractBackground(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        HudPaint.scrim(ctx, width, height);
        HudPaint.dialog(ctx, font, panelX(), panelY(), panelWidth(), HEIGHT, title);
        int footer = panelY() + HEIGHT - HudPaint.FOOTER_HEIGHT;
        ctx.fill(panelX(), footer, panelX() + panelWidth(), footer + 1, HudTheme.LINE);
        int x = panelX() + PAD;
        int y = panelY() + HudPaint.HEADER_HEIGHT + PAD;
        int bodyWidth = panelWidth() - PAD * 2;
        switch (stage) {
            case OFFER -> paintOffer(ctx, x, y, bodyWidth);
            case DOWNLOADING -> {
                y = HudPaint.paragraph(ctx, font, Component.translatable("tt.update.downloading"), x, y + 16, bodyWidth,
                        HudTheme.ICE, true);
                HudPaint.progress(ctx, x + 30, y + 6, bodyWidth - 60);
            }
            case READY -> HudPaint.banner(ctx, font, x, y, bodyWidth, Component.translatable("tt.update.ready"),
                    HudTheme.ON, true);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void paintOffer(GuiGraphicsExtractor ctx, int x, int y, int bodyWidth) {
        y = HudPaint.paragraph(ctx, font, Component.translatable("tt.update.available"), x, y, bodyWidth, HudTheme.ICE, true) + 5;
        String current = versionTag(info.currentVersion);
        String latest = versionTag(info.latestVersion);
        int currentWidth = font.width(current) + 14;
        int latestWidth = font.width(latest) + 14;
        int left = x + (bodyWidth - currentWidth - latestWidth - 22) / 2;
        paintVersion(ctx, current, left, y, currentWidth, HudTheme.LINE, HudTheme.MUTED);
        ctx.text(font, "→", left + currentWidth + 11 - font.width("→") / 2, y + 5, HudTheme.OFF, false);
        paintVersion(ctx, latest, left + currentWidth + 22, y, latestWidth, HudTheme.ON, HudTheme.ON);
        if (error != null) HudPaint.banner(ctx, font, x, y + 24, bodyWidth, error, HudTheme.DANGER, false);
    }

    private void paintVersion(GuiGraphicsExtractor ctx, String text, int x, int y, int w, int border, int ink) {
        ctx.fill(x, y, x + w, y + 18, HudTheme.FIELD);
        ctx.outline(x, y, w, 18, border);
        ctx.text(font, text, x + 7, y + 5, ink, false);
    }

    /** "6.9.0+mc26.3" is shown as "v6.9.0". */
    private static String versionTag(String version) {
        if (version == null || version.isBlank()) return "v?";
        int suffix = version.indexOf("+mc");
        String number = suffix >= 0 ? version.substring(0, suffix) : version;
        return number.startsWith("v") || number.startsWith("V") ? number : "v" + number;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
