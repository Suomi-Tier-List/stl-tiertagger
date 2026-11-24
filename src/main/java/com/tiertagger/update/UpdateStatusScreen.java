package com.tiertagger.update;

import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;

/** Dismissible next-launch summary for the external update helper. */
public final class UpdateStatusScreen extends Screen {
    private final Screen parent;
    private final Path modsDirectory;
    private final UpdateFinisher.PreviousUpdateStatus status;
    private Button dismissButton;

    public UpdateStatusScreen(Screen parent, Path modsDirectory, UpdateFinisher.PreviousUpdateStatus status) {
        super(Component.translatable("tt.update.status.title"));
        this.parent = parent;
        this.modsDirectory = modsDirectory;
        this.status = status;
    }

    private int panelWidth() { return Math.min(340, this.width - 16); }
    private int panelHeight() { return 160; }
    private int panelX() { return (this.width - panelWidth()) / 2; }
    private int panelY() { return (this.height - panelHeight()) / 2; }

    @Override
    protected void init() {
        int btnW = 120;
        dismissButton = Button.builder(Component.translatable("tt.update.status.dismiss"), button -> onClose())
                .bounds(this.width / 2 - btnW / 2, panelY() + panelHeight() - 30, btnW, 20)
                .build();
        dismissButton.setAlpha(0.0F);
        this.addRenderableWidget(dismissButton);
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

        boolean success = status.state() == UpdateFinisher.PreviousUpdateState.SUCCESS;
        int accentColor = success ? OverlayTheme.TEXT_SUCCESS
                : status.state() == UpdateFinisher.PreviousUpdateState.FAILED ? OverlayTheme.TEXT_DANGER : OverlayTheme.WARNING;

        OverlayTheme.drawShadowedPanel(context, x, y, w, h, OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);
        context.fill(x + 1, y + 1, x + w - 1, y + 36, OverlayTheme.HEADER_BG);
        context.fill(x + 1, y + 34, x + w - 1, y + 36, accentColor);
        OverlayTheme.drawStatusDot(context, x + 14, y + 15, accentColor);
        context.text(this.font, this.title, x + 26, y + 14, OverlayTheme.TEXT_PRIMARY);

        int footerTop = y + h - 38;
        context.fill(x + 1, footerTop, x + w - 1, y + h - 1, OverlayTheme.HEADER_BG);
        OverlayTheme.drawDivider(context, x + 1, footerTop, w - 2);

        int centerX = this.width / 2;
        int textY = y + 52;
        int maxWidth = Math.max(140, w - 32);
        for (var line : this.font.split(Component.translatable(messageKey()), maxWidth)) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, textY, accentColor, true);
            textY += this.font.lineHeight + 2;
        }

        textY += 8;
        Component diagnostic = Component.translatable(
                "tt.update.status.diagnostics", status.diagnosticFile().getFileName().toString());
        for (var line : this.font.split(diagnostic, maxWidth)) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, textY, OverlayTheme.TEXT_MUTED, false);
            textY += this.font.lineHeight + 2;
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        OverlayTheme.drawActionButton(context, this.font, dismissButton, true, false);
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
        if (this.minecraft != null) this.minecraft.gui.setScreen(parent);
    }
}
