package com.tiertagger.update;

import com.tiertagger.ui.OverlayTheme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class UpdateAvailableScreen extends Screen {
    private static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");

    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private boolean downloading = false;
    private String statusMessage = "";
    private boolean statusIsError = false;
    private float downloadAnim;

    private Button ignoreButton;
    private Button updateButton;
    private Button exitButton;
    private Button continueButton;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Component.translatable("tt.update.title"));
        this.parent = parent;
        this.info = info;
    }

    private int panelWidth() { return Math.min(340, this.width - 16); }
    private int panelHeight() { return 188; }
    private int panelX() { return (this.width - panelWidth()) / 2; }
    private int panelY() { return (this.height - panelHeight()) / 2; }

    @Override
    protected void init() {
        int btnW = 112;
        int btnY = panelY() + panelHeight() - 30;
        int centerX = this.width / 2;

        ignoreButton = Button.builder(Component.translatable("tt.update.skip"), button -> onClose())
                .bounds(centerX - btnW - 5, btnY, btnW, 20)
                .build();
        ignoreButton.setAlpha(0.0F);
        this.addRenderableWidget(ignoreButton);

        updateButton = Button.builder(Component.translatable("tt.update.now"), button -> startVerifiedDownload())
                .bounds(centerX + 5, btnY, btnW, 20)
                .build();
        updateButton.setAlpha(0.0F);
        this.addRenderableWidget(updateButton);

        if (exitButton != null && exitButton.visible) {
            setInitialButtonsVisible(false);
            showPostDownloadButtons();
        }
    }

    private void startVerifiedDownload() {
        if (downloading) return;
        if (!UpdateInstaller.hasValidHash(info.hashAlgorithm, info.hash)) {
            statusMessage = I18n.get("tt.update.missing_checksum");
            statusIsError = true;
            return;
        }

        downloading = true;
        statusMessage = I18n.get("tt.update.downloading");
        statusIsError = false;
        setInitialButtonsVisible(false);

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        Path currentJar = findCurrentJar().orElse(null);
        String minecraftVersion = UpdateChecker.resolveMinecraftVersion();
        CompletableFuture.runAsync(() -> {
            try {
                UpdateInstaller.downloadAndInstall(
                        http, info, modsDir, minecraftVersion, currentJar);
                Minecraft.getInstance().execute(() -> {
                    statusMessage = I18n.get("tt.update.ready");
                    statusIsError = false;
                    downloading = false;
                    showPostDownloadButtons();
                });
            } catch (Exception e) {
                Minecraft.getInstance().execute(() -> {
                    statusMessage = I18n.get("tt.update.failed", safeErrorMessage(e));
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
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Custom OverlayTheme scrim replaces vanilla background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        OverlayTheme.drawScrim(context, this.width, this.height);
        int x = panelX();
        int y = panelY();
        int w = panelWidth();
        int h = panelHeight();

        OverlayTheme.drawShadowedPanel(context, x, y, w, h, OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);
        context.fill(x + 1, y + 1, x + w - 1, y + 44, OverlayTheme.HEADER_BG);
        context.fill(x + 1, y + 42, x + w - 1, y + 44, OverlayTheme.ACCENT_DARK);

        context.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEXTURE,
                x + 12, y + 6, 0f, 0f, 32, 32, 256, 256, 256, 256);
        context.text(this.font, this.title, x + 52, y + 17, OverlayTheme.TEXT_PRIMARY);

        int footerTop = y + h - 38;
        context.fill(x + 1, footerTop, x + w - 1, y + h - 1, OverlayTheme.HEADER_BG);
        OverlayTheme.drawDivider(context, x + 1, footerTop, w - 2);

        int centerX = this.width / 2;
        int contentTop = y + 58;

        if (downloading) {
            downloadAnim = (downloadAnim + delta * 0.06f) % 1.0f;
            drawWrappedStatus(context, centerX, contentTop + 10, w - 32);
            int barW = w - 64;
            int barX = centerX - barW / 2;
            int barY = contentTop + 42;
            OverlayTheme.drawInset(context, barX, barY, barW, 8);
            int segW = Math.max(24, barW / 3);
            int travel = barW - segW - 2;
            int segX = barX + 1 + Math.round(travel * (0.5f - 0.5f * (float) Math.cos(downloadAnim * Math.PI * 2)));
            context.fill(segX, barY + 1, segX + segW, barY + 7, OverlayTheme.ACCENT);
        } else if (exitButton != null && exitButton.visible) {
            OverlayTheme.drawStatusDot(context, centerX - 3, contentTop + 2, OverlayTheme.TEXT_SUCCESS);
            drawWrappedStatus(context, centerX, contentTop + 18, w - 32);
        } else {
            context.centeredText(this.font,
                    Component.translatable("tt.update.available"),
                    centerX, contentTop, OverlayTheme.TEXT_PRIMARY);

            String currentDisplay = "v" + stripMinecraftSuffix(info.currentVersion);
            String latestDisplay = "v" + stripMinecraftSuffix(info.latestVersion);
            int pillY = contentTop + 22;
            int curW = this.font.width(currentDisplay) + 14;
            int latW = this.font.width(latestDisplay) + 14;
            int arrowW = this.font.width(" → ");
            int rowX = centerX - (curW + arrowW + latW) / 2;

            OverlayTheme.drawPanel(context, rowX, pillY, curW, 18, OverlayTheme.CONTROL_BG, OverlayTheme.CARD_EDGE);
            context.centeredText(this.font, currentDisplay, rowX + curW / 2, pillY + 5, OverlayTheme.TEXT_SECONDARY);
            context.text(this.font, " → ", rowX + curW, pillY + 5, OverlayTheme.TEXT_MUTED);
            int latX = rowX + curW + arrowW;
            OverlayTheme.drawPanel(context, latX, pillY, latW, 18, OverlayTheme.SUCCESS_SURFACE, OverlayTheme.SUCCESS_DARK);
            context.centeredText(this.font, latestDisplay, latX + latW / 2, pillY + 5, OverlayTheme.TEXT_SUCCESS);

            if (!statusMessage.isEmpty()) {
                drawWrappedStatus(context, centerX, pillY + 28, w - 32);
            }
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        OverlayTheme.drawActionButton(context, this.font, ignoreButton, false, false);
        OverlayTheme.drawActionButton(context, this.font, updateButton, true, false);
        OverlayTheme.drawActionButton(context, this.font, exitButton, true, false);
        OverlayTheme.drawActionButton(context, this.font, continueButton, false, false);
    }

    private void drawWrappedStatus(GuiGraphicsExtractor context, int centerX, int y, int maxWidth) {
        if (statusMessage.isEmpty()) return;
        int color = statusIsError ? OverlayTheme.TEXT_DANGER : OverlayTheme.TEXT_SUCCESS;
        for (var line : this.font.split(Component.literal(statusMessage), Math.max(120, maxWidth))) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, y, color, true);
            y += this.font.lineHeight + 2;
        }
    }

    private static String stripMinecraftSuffix(String version) {
        if (version == null) return "";
        int idx = version.indexOf("+mc");
        return idx >= 0 ? version.substring(0, idx) : version;
    }

    private void showPostDownloadButtons() {
        int centerX = this.width / 2;
        int btnY = panelY() + panelHeight() - 30;
        int btnW = 126;

        exitButton = Button.builder(
                Component.translatable("tt.update.exit"),
                button -> {
                    Minecraft client = Minecraft.getInstance();
                    if (client != null) client.stop();
                }
        ).bounds(centerX - btnW - 5, btnY, btnW, 20).build();
        exitButton.setAlpha(0.0F);

        continueButton = Button.builder(Component.translatable("tt.update.continue"), button -> onClose())
                .bounds(centerX + 5, btnY, btnW, 20).build();
        continueButton.setAlpha(0.0F);

        this.addRenderableWidget(exitButton);
        this.addRenderableWidget(continueButton);
    }
}
