package com.tiertagger.update;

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

    @Override
    protected void init() {
        this.addRenderableWidget(Button.builder(
                        Component.translatable("tt.update.status.dismiss"),
                        button -> onClose())
                .bounds(this.width / 2 - 60, this.height / 2 + 35, 120, 20)
                .build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        super.extractRenderState(context, mouseX, mouseY, delta);
        int centerX = this.width / 2;
        int y = this.height / 2 - 38;
        int color = status.state() == UpdateFinisher.PreviousUpdateState.SUCCESS
                ? 0xFF55FF55 : 0xFFFFAA00;
        context.centeredText(this.font, Component.translatable(messageKey()), centerX, y, color);
        y += 18;
        Component diagnostic = Component.translatable(
                "tt.update.status.diagnostics", status.diagnosticFile().getFileName().toString());
        int maxWidth = Math.max(140, this.width - 50);
        for (var line : this.font.split(diagnostic, maxWidth)) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, y, 0xFFAAAAAA, true);
            y += this.font.lineHeight + 2;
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
