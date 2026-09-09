package com.tiertagger.update;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.nio.file.Path;

/** Dismissible next-launch summary for the external update helper. */
public final class UpdateStatusScreen extends Screen {
    private final Screen parent;
    private final Path modsDirectory;
    private final UpdateFinisher.PreviousUpdateStatus status;

    public UpdateStatusScreen(Screen parent, Path modsDirectory, UpdateFinisher.PreviousUpdateStatus status) {
        super(Text.translatable("tt.update.status.title"));
        this.parent = parent;
        this.modsDirectory = modsDirectory;
        this.status = status;
    }

    @Override
    protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.translatable("tt.update.status.dismiss"), button -> close())
                .dimensions(this.width / 2 - 60, this.height / 2 + 35, 120, 20)
                .build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int centerX = this.width / 2;
        int y = this.height / 2 - 38;
        int color = status.state() == UpdateFinisher.PreviousUpdateState.SUCCESS ? 0xFF55FF55 : 0xFFFFAA00;
        context.drawCenteredTextWithShadow(this.textRenderer, Text.translatable(messageKey()), centerX, y, color);
        y += 18;
        Text diagnostic = Text.translatable(
                "tt.update.status.diagnostics", status.diagnosticFile().getFileName().toString());
        int maxWidth = Math.max(140, this.width - 50);
        for (var line : this.textRenderer.wrapLines(diagnostic, maxWidth)) {
            context.drawTextWithShadow(this.textRenderer, line, centerX - this.textRenderer.getWidth(line) / 2, y, 0xFFAAAAAA);
            y += this.textRenderer.fontHeight + 2;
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
    public void close() {
        UpdateFinisher.dismissPreviousStatus(modsDirectory);
        if (client != null) client.setScreen(parent);
    }
}
