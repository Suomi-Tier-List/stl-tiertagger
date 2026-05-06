package com.tiertagger.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class OverlayTheme {
    public static final int SCRIM            = 0xA8101318;
    public static final int SHELL_BG         = 0xF0141619;
    public static final int SHELL_EDGE       = 0xFF2E3238;
    public static final int SHELL_EDGE_SOFT  = 0xFF232830;
    public static final int CARD_BG          = 0x00000000;
    public static final int CARD_BG_ALT      = 0x00000000;
    public static final int CARD_EDGE        = 0xFF2A2F36;
    public static final int ACCENT           = 0xFFC59B62;
    public static final int ACCENT_DIM       = 0x44C59B62;
    public static final int TEXT_PRIMARY     = 0xFFF2EEE7;
    public static final int TEXT_SECONDARY   = 0xFFD0C7BA;
    public static final int TEXT_MUTED       = 0xFF8A8178;
    public static final int TEXT_DANGER      = 0xFFF5968A;

    private OverlayTheme() {
    }

    public static void drawScrim(GuiGraphicsExtractor context, int width, int height) {
        context.fill(0, 0, width, height, SCRIM);
        context.fillGradient(0, 0, width, height / 2, 0x22000000, 0x00000000);
        context.fillGradient(0, height / 3, width, height, 0x00000000, 0x33000000);
    }

    public static void drawPanel(GuiGraphicsExtractor context, int x, int y, int width, int height, int fillColor, int borderColor) {
        int x2 = x + width;
        int y2 = y + height;
        context.fill(x, y, x2, y2, fillColor);
        context.fill(x, y, x2, y + 1, borderColor);
        context.fill(x, y2 - 1, x2, y2, borderColor);
        context.fill(x, y, x + 1, y2, borderColor);
        context.fill(x2 - 1, y, x2, y2, borderColor);
    }

    public static void drawDivider(GuiGraphicsExtractor context, int x, int y, int width) {
        context.fill(x, y, x + width, y + 1, CARD_EDGE);
    }
}
