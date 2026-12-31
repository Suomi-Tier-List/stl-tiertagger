package com.tiertagger.update;

import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import java.nio.file.Path;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

public final class UpdateStatusScreen extends Screen {
    private static final int HEIGHT = 140;
    private static final int PAD = 10;

    private final Screen parent;
    private final Path modsDirectory;
    private final UpdateFinisher.PreviousUpdateStatus status;

    public UpdateStatusScreen(Screen parent, Path modsDirectory, UpdateFinisher.PreviousUpdateStatus status) {
        super(Text.translatable("tt.update.status.title"));
        this.parent = parent;
        this.modsDirectory = modsDirectory;
        this.status = status;
    }

    private int panelWidth() { return Math.min(width - 16, 340); }
    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - HEIGHT) / 2; }

    @Override
    protected void init() {
        addDrawableChild(new HudButton(panelX() + panelWidth() - PAD - 110, panelY() + HEIGHT - 26, 110, 20,
                Text.translatable("tt.update.status.dismiss"), null, HudPaint::primary, this::close));
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // In a world the scrim below is enough, on the title screen the panorama belongs behind it.
        if (client.world == null) super.renderBackground(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        HudPaint.scrim(ctx, width, height);
        HudPaint.dialog(ctx, textRenderer, panelX(), panelY(), panelWidth(), HEIGHT, title);
        int footer = panelY() + HEIGHT - HudPaint.FOOTER_HEIGHT;
        ctx.fill(panelX(), footer, panelX() + panelWidth(), footer + 1, HudTheme.LINE);

        String key = switch (status.state()) {
            case SUCCESS -> "tt.update.status.success";
            case FAILED -> "tt.update.status.failed";
            case PENDING -> "tt.update.status.pending";
        };
        int color = switch (status.state()) {
            case SUCCESS -> HudTheme.ON;
            case FAILED -> HudTheme.DANGER;
            case PENDING -> HudTheme.WARNING;
        };
        int x = panelX() + PAD;
        int y = panelY() + HudPaint.HEADER_HEIGHT + PAD;
        y += HudPaint.banner(ctx, textRenderer, x, y, panelWidth() - PAD * 2, Text.translatable(key), color,
                status.state() == UpdateFinisher.PreviousUpdateState.SUCCESS) + 8;
        HudPaint.paragraph(ctx, textRenderer, Text.translatable("tt.update.status.diagnostics",
                status.diagnosticFile().getFileName().toString()), x, y, panelWidth() - PAD * 2, HudTheme.OFF, false);
        super.render(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        UpdateFinisher.dismissPreviousStatus(modsDirectory);
        client.setScreen(parent);
    }
}
