package com.tiertagger.update;

import com.mojang.blaze3d.platform.InputConstants;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import java.nio.file.Path;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Dismissible next-launch summary for the external update helper. */
public final class UpdateStatusScreen extends Screen {
    private static final int HEADER_HEIGHT = 40;
    private static final int FOOTER_HEIGHT = 38;
    private static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");

    private final Screen parent;
    private final Path modsDirectory;
    private final UpdateFinisher.PreviousUpdateStatus status;

    private Button dismissButton;
    private float dismissHover;
    private long lastFrameNanos;
    private float openProgress;
    private boolean keyboardNavigation;

    public UpdateStatusScreen(
            Screen parent,
            Path modsDirectory,
            UpdateFinisher.PreviousUpdateStatus status
    ) {
        super(Component.translatable("tt.update.status.title"));
        this.parent = parent;
        this.modsDirectory = modsDirectory;
        this.status = status;
    }

    private int cardW() { return Math.min(this.width - 24, 352); }
    private int cardH() { return Math.min(this.height - 24, 166); }
    private int cardX() { return (this.width - cardW()) / 2; }
    private int cardY() { return (this.height - cardH()) / 2; }

    @Override
    protected void init() {
        clearWidgets();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = System.nanoTime();
        }
        int footerTop = cardY() + cardH() - FOOTER_HEIGHT;
        int btnY = footerTop + (FOOTER_HEIGHT - 20) / 2;
        int btnW = Math.min(132, cardW() - 28);
        dismissButton = Button.builder(
                        Component.translatable("tt.update.status.dismiss"),
                        button -> onClose())
                .bounds(this.width / 2 - btnW / 2, btnY, btnW, 20)
                .build();
        dismissButton.setAlpha(0.0F);
        this.addRenderableWidget(dismissButton);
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

        int logoX = x + 12;
        int logoY = y + (HEADER_HEIGHT - 18) / 2;
        context.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEXTURE,
                logoX, logoY, 0f, 0f, 18, 18, 256, 256, 256, 256);
        context.text(this.font, Component.translatable("tt.update.status.title"),
                logoX + 26, y + (HEADER_HEIGHT - this.font.lineHeight) / 2 + 1,
                StudioTheme.TEXT_PRIMARY, false);

        int bodyX = x + 14;
        int bodyW = w - 28;
        int bannerY = y + HEADER_HEIGHT + 12;

        int fill;
        int border;
        int iconColor;
        switch (status.state()) {
            case SUCCESS -> {
                fill = StudioTheme.SUCCESS_SURFACE;
                border = StudioTheme.SUCCESS_BORDER;
                iconColor = StudioTheme.TEXT_SUCCESS;
            }
            case FAILED -> {
                fill = StudioTheme.DANGER_SURFACE;
                border = StudioTheme.DANGER_BORDER;
                iconColor = StudioTheme.TEXT_DANGER;
            }
            case PENDING -> {
                fill = StudioTheme.WARNING_SURFACE;
                border = StudioTheme.WARNING_BORDER;
                iconColor = StudioTheme.WARNING;
            }
            default -> {
                fill = StudioTheme.SURFACE_SUBTLE;
                border = StudioTheme.HAIRLINE;
                iconColor = StudioTheme.TEXT_MUTED;
            }
        }

        int msgMaxW = Math.max(40, bodyW - 30);
        var msgLines = this.font.split(Component.translatable(messageKey()), msgMaxW);
        int msgTextH = Math.max(1, msgLines.size()) * (this.font.lineHeight + 2);
        int bannerH = Math.min(44, Math.max(26, msgTextH + 12));
        StudioTheme.drawRoundedPanel(context, bodyX, bannerY, bodyW, bannerH, 4, fill, border);
        int iconCx = bodyX + 12;
        int iconCy = bannerY + bannerH / 2;
        if (status.state() == UpdateFinisher.PreviousUpdateState.SUCCESS) {
            StudioTheme.drawCheckIcon(context, iconCx, iconCy, iconColor);
        } else {
            StudioTheme.drawAlertIcon(context, iconCx, iconCy, iconColor);
        }
        int my = bannerY + Math.max(5, (bannerH - msgTextH) / 2 + 1);
        for (var line : msgLines) {
            if (my + this.font.lineHeight > bannerY + bannerH - 2) {
                break;
            }
            context.text(this.font, line, bodyX + 22, my, StudioTheme.TEXT_PRIMARY, false);
            my += this.font.lineHeight + 2;
        }

        int diagY = bannerY + bannerH + 8;
        Component diagnostic = Component.translatable(
                "tt.update.status.diagnostics", status.diagnosticFile().getFileName().toString());
        var diagLines = this.font.split(diagnostic, Math.max(40, bodyW - 16));
        int diagH = Math.max(20, Math.min(28, diagLines.size() * (this.font.lineHeight + 2) + 8));
        if (diagY + diagH <= footerTop - 6) {
            StudioTheme.drawRoundedPanel(context, bodyX, diagY, bodyW, diagH, 3,
                    StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
            int dy = diagY + Math.max(4, (diagH - diagLines.size() * (this.font.lineHeight + 2)) / 2 + 1);
            for (var line : diagLines) {
                if (dy + this.font.lineHeight > diagY + diagH - 2) {
                    break;
                }
                context.text(this.font, line, bodyX + 8, dy, StudioTheme.TEXT_MUTED, false);
                dy += this.font.lineHeight + 2;
            }
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        if (dismissButton != null) {
            boolean hovered = dismissButton.isHovered() && dismissButton.active;
            dismissHover = UiMotion.damp(dismissHover, hovered ? 1.0f : 0.0f, 18.0f, dt);
            StudioTheme.drawStudioButton(context, this.font, dismissButton, true, false, dismissHover, keyboardNavigation);
        }
    }

    private String messageKey() {
        return switch (status.state()) {
            case SUCCESS -> "tt.update.status.success";
            case FAILED -> "tt.update.status.failed";
            case PENDING -> "tt.update.status.pending";
        };
    }

    @Override
    public void onClose() {
        UpdateFinisher.dismissPreviousStatus(modsDirectory);
        this.minecraft.gui.setScreen(parent);
    }
}
