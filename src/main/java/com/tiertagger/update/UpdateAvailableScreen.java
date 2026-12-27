package com.tiertagger.update;

import com.mojang.blaze3d.platform.InputConstants;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Studio modal popup that informs the player about a new version and
 * can download the updated JAR into the mods directory.
 */
public class UpdateAvailableScreen extends Screen {
    private static final int HEADER_HEIGHT = 40;
    private static final int FOOTER_HEIGHT = 38;
    private static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");

    private final Screen parent;
    private final UpdateChecker.UpdateInfo info;
    private final Map<Button, Float> buttonHover = new IdentityHashMap<>();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private boolean downloading = false;
    private String statusMessage = "";
    private boolean statusIsError = false;

    private Button ignoreButton;
    private Button updateButton;
    private Button exitButton;
    private Button continueButton;

    private long lastFrameNanos;
    private float openProgress;
    private float downloadAnimPhase;
    private boolean keyboardNavigation;

    public UpdateAvailableScreen(Screen parent, UpdateChecker.UpdateInfo info) {
        super(Component.translatable("tt.update.title"));
        this.parent = parent;
        this.info = info;
    }

    private int cardW() { return Math.min(this.width - 24, 352); }
    private int cardH() { return Math.min(this.height - 24, 186); }
    private int cardX() { return (this.width - cardW()) / 2; }
    private int cardY() { return (this.height - cardH()) / 2; }

    @Override
    protected void init() {
        clearWidgets();
        buttonHover.clear();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = System.nanoTime();
        }
        int cx = cardX();
        int cw = cardW();
        int footerTop = cardY() + cardH() - FOOTER_HEIGHT;
        int btnY = footerTop + (FOOTER_HEIGHT - 20) / 2;
        int btnW = Math.min(130, (cw - 36) / 2);

        ignoreButton = Button.builder(
                        Component.translatable("tt.update.skip"),
                        button -> onClose()
                )
                .bounds(cx + 12, btnY, btnW, 20)
                .build();
        ignoreButton.setAlpha(0.0F);
        this.addRenderableWidget(ignoreButton);

        updateButton = Button.builder(
                        Component.translatable("tt.update.now"),
                        button -> startVerifiedDownload()
                )
                .bounds(cx + cw - 12 - btnW, btnY, btnW, 20)
                .build();
        updateButton.setAlpha(0.0F);
        this.addRenderableWidget(updateButton);

        if (exitButton != null && continueButton != null) {
            exitButton.setPosition(cx + 12, btnY);
            exitButton.setWidth(btnW);
            continueButton.setPosition(cx + cw - 12 - btnW, btnY);
            continueButton.setWidth(btnW);
            this.addRenderableWidget(exitButton);
            this.addRenderableWidget(continueButton);
            setInitialButtonsVisible(false);
        } else if (downloading) {
            setInitialButtonsVisible(false);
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
                UpdateInstaller.downloadAndInstall(http, info, modsDir, minecraftVersion, currentJar);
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
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean consumed) {
        keyboardNavigation = false;
        return super.mouseClicked(click, consumed);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_TAB
                || keyCode == InputConstants.KEY_UP
                || keyCode == InputConstants.KEY_DOWN
                || keyCode == InputConstants.KEY_LEFT
                || keyCode == InputConstants.KEY_RIGHT) {
            keyboardNavigation = true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // StudioTheme scrim replaces vanilla background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        openProgress = Math.min(1.0f, openProgress + dt / 0.18f);
        float easedOpen = UiMotion.easeOutCubic(openProgress);

        StudioTheme.drawScrim(context, this.width, this.height);

        int x = cardX();
        int y = cardY();
        int w = cardW();
        int h = cardH();
        int footerTop = y + h - FOOTER_HEIGHT;

        StudioTheme.drawElevatedShadow(context, x, y, w, h, 4, 3);
        StudioTheme.drawRoundedPanel(context, x, y, w, h, 4,
                UiMotion.scaleAlpha(StudioTheme.SHELL_BG, Math.max(0.85f, easedOpen)),
                StudioTheme.SHELL_BORDER);
        StudioTheme.drawTopRoundedRect(context, x + 1, y + 1, w - 2, HEADER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(StudioTheme.HEADER_BG, easedOpen));
        StudioTheme.drawHairlineH(context, x + 4, y + 1, w - 8,
                UiMotion.scaleAlpha(StudioTheme.SHELL_HIGHLIGHT, easedOpen));
        StudioTheme.drawHairlineH(context, x + 1, y + HEADER_HEIGHT, w - 2, StudioTheme.HAIRLINE);

        StudioTheme.drawBottomRoundedRect(context, x + 1, footerTop + 1, w - 2, FOOTER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(StudioTheme.FOOTER_BG, easedOpen));
        StudioTheme.drawHairlineH(context, x + 1, footerTop, w - 2, StudioTheme.HAIRLINE);

        // Header logo + title
        int logoX = x + 12;
        int logoY = y + (HEADER_HEIGHT - 18) / 2;
        context.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEXTURE,
                logoX, logoY, 0f, 0f, 18, 18, 256, 256, 256, 256);
        context.text(this.font, Component.translatable("tt.update.title"),
                logoX + 26, y + (HEADER_HEIGHT - this.font.lineHeight) / 2 + 1,
                StudioTheme.TEXT_PRIMARY, false);

        int bodyX = x + 14;
        int bodyW = w - 28;
        int bodyTop = y + HEADER_HEIGHT + 12;

        if (downloading) {
            downloadAnimPhase = (downloadAnimPhase + dt * 1.35f) % 1.0f;
            int barY = bodyTop + 14;
            int barH = 8;
            StudioTheme.drawPill(context, bodyX, barY, bodyW, barH, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
            int segW = Math.max(32, bodyW / 3);
            int travel = bodyW - segW - 2;
            float wave = (float) (0.5 - 0.5 * Math.cos(downloadAnimPhase * Math.PI * 2.0));
            int segX = bodyX + 1 + Math.round(travel * wave);
            StudioTheme.drawPill(context, segX, barY + 1, segW, barH - 2, StudioTheme.ACCENT, StudioTheme.ACCENT_HOVER);

            drawWrappedStatus(context, bodyX, barY + 20, bodyW, StudioTheme.TEXT_SECONDARY, true);
        } else if (exitButton != null && exitButton.visible) {
            renderStatusBanner(context, bodyX, bodyTop, bodyW, footerTop - bodyTop - 10, false);
        } else {
            // Available update info + version pills
            int availLines = drawWrappedCentered(context, Component.translatable("tt.update.available"),
                    this.width / 2, bodyTop, bodyW, StudioTheme.TEXT_PRIMARY);
            int pillRowY = bodyTop + availLines * (this.font.lineHeight + 2) + 8;

            String currentDisplay = formatVersionTag(stripMinecraftSuffix(info.currentVersion));
            String latestDisplay = formatVersionTag(stripMinecraftSuffix(info.latestVersion));
            int curW = Math.max(44, this.font.width(currentDisplay) + 14);
            int latW = Math.max(44, this.font.width(latestDisplay) + 14);
            int arrowW = 18;
            int totalRowW = curW + arrowW + latW;
            int rx = this.width / 2 - totalRowW / 2;
            int pillH = 20;

            StudioTheme.drawPill(context, rx, pillRowY, curW, pillH, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
            context.centeredText(this.font, currentDisplay, rx + curW / 2,
                    pillRowY + (pillH - this.font.lineHeight) / 2 + 1, StudioTheme.TEXT_SECONDARY);

            context.centeredText(this.font, "→", rx + curW + arrowW / 2,
                    pillRowY + (pillH - this.font.lineHeight) / 2 + 1, StudioTheme.TEXT_MUTED);

            int latX = rx + curW + arrowW;
            StudioTheme.drawPill(context, latX, pillRowY, latW, pillH,
                    StudioTheme.SUCCESS_SURFACE, StudioTheme.SUCCESS_BORDER);
            context.centeredText(this.font, latestDisplay, latX + latW / 2,
                    pillRowY + (pillH - this.font.lineHeight) / 2 + 1, StudioTheme.TEXT_SUCCESS);

            if (!statusMessage.isEmpty()) {
                int bannerY = pillRowY + pillH + 10;
                int bannerH = Math.max(24, footerTop - bannerY - 8);
                renderStatusBanner(context, bodyX, bannerY, bodyW, bannerH, statusIsError);
            }
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        drawStudioButton(context, ignoreButton, false, dt);
        drawStudioButton(context, updateButton, true, dt);
        drawStudioButton(context, exitButton, true, dt);
        drawStudioButton(context, continueButton, false, dt);
    }

    private void drawStudioButton(GuiGraphicsExtractor context, Button btn, boolean primary, float dt) {
        if (btn == null || !btn.visible) {
            return;
        }
        boolean hovered = btn.isHovered() && btn.active;
        float hover = UiMotion.damp(buttonHover.getOrDefault(btn, 0.0f), hovered ? 1.0f : 0.0f, 18.0f, dt);
        buttonHover.put(btn, hover);
        StudioTheme.drawStudioButton(context, this.font, btn, primary, false, hover, keyboardNavigation);
    }

    private void renderStatusBanner(GuiGraphicsExtractor context, int x, int y, int w, int maxH, boolean danger) {
        if (statusMessage.isEmpty()) {
            return;
        }
        int textMaxW = Math.max(40, w - 28);
        var lines = this.font.split(Component.literal(statusMessage), textMaxW);
        int textH = Math.max(1, lines.size()) * (this.font.lineHeight + 2);
        int h = Math.min(maxH, Math.max(24, textH + 12));
        int fill = danger ? StudioTheme.DANGER_SURFACE : StudioTheme.SUCCESS_SURFACE;
        int border = danger ? StudioTheme.DANGER_BORDER : StudioTheme.SUCCESS_BORDER;
        int iconColor = danger ? StudioTheme.TEXT_DANGER : StudioTheme.TEXT_SUCCESS;
        int textColor = danger ? StudioTheme.TEXT_DANGER : StudioTheme.TEXT_PRIMARY;

        StudioTheme.drawRoundedPanel(context, x, y, w, h, 4, fill, border);
        int iconCx = x + 12;
        int iconCy = y + h / 2;
        if (danger) {
            StudioTheme.drawAlertIcon(context, iconCx, iconCy, iconColor);
        } else {
            StudioTheme.drawCheckIcon(context, iconCx, iconCy, iconColor);
        }
        int ty = y + Math.max(4, (h - textH) / 2 + 1);
        for (var line : lines) {
            if (ty + this.font.lineHeight > y + h - 2) {
                break;
            }
            context.text(this.font, line, x + 22, ty, textColor, false);
            ty += this.font.lineHeight + 2;
        }
    }

    private int drawWrappedCentered(GuiGraphicsExtractor context, Component text, int centerX, int y,
                                    int maxWidth, int color) {
        var lines = this.font.split(text, maxWidth);
        for (var line : lines) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, y, color, false);
            y += this.font.lineHeight + 2;
        }
        return Math.max(1, lines.size());
    }

    private void drawWrappedStatus(GuiGraphicsExtractor context, int x, int y, int maxWidth, int color, boolean centered) {
        if (statusMessage.isEmpty()) return;
        for (var line : this.font.split(Component.literal(statusMessage), maxWidth)) {
            int lx = centered ? (x + (maxWidth - this.font.width(line)) / 2) : x;
            context.text(this.font, line, lx, y, color, false);
            y += this.font.lineHeight + 2;
        }
    }

    private static String formatVersionTag(String version) {
        if (version == null || version.isBlank()) {
            return "v?";
        }
        return version.startsWith("v") || version.startsWith("V") ? version : ("v" + version);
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
        int cx = cardX();
        int cw = cardW();
        int footerTop = cardY() + cardH() - FOOTER_HEIGHT;
        int btnY = footerTop + (FOOTER_HEIGHT - 20) / 2;
        int btnW = Math.min(130, (cw - 36) / 2);

        if (exitButton == null) {
            exitButton = Button.builder(
                    Component.translatable("tt.update.exit"),
                    button -> {
                        Minecraft client = Minecraft.getInstance();
                        if (client != null) {
                            client.stop();
                        }
                    }
            )
            .bounds(cx + 12, btnY, btnW, 20)
            .build();
            exitButton.setAlpha(0.0F);
        }

        if (continueButton == null) {
            continueButton = Button.builder(
                    Component.translatable("tt.update.continue"),
                    button -> onClose()
            )
            .bounds(cx + cw - 12 - btnW, btnY, btnW, 20)
            .build();
            continueButton.setAlpha(0.0F);
        }

        this.addRenderableWidget(exitButton);
        this.addRenderableWidget(continueButton);
    }
}
