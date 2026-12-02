package com.tiertagger.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class StudioTheme {
    public static final int SCRIM             = 0x8C080A0F;
    public static final int SHELL_BG          = 0xF2101216;
    public static final int SHELL_BORDER      = 0xFF232730;
    public static final int SHELL_HIGHLIGHT   = 0x16FFFFFF;
    public static final int HEADER_BG         = 0xFA12151B;
    public static final int STAGE_BG          = 0xFF13161C;
    public static final int SURFACE_SUBTLE    = 0xFF171A21;
    public static final int SURFACE_HOVER     = 0xFF1E222B;
    public static final int SURFACE_ACTIVE    = 0xFF252A35;
    public static final int CONTROL_DISABLED  = 0xFF14171D;
    public static final int HAIRLINE          = 0xFF22262F;
    public static final int HAIRLINE_STRONG   = 0xFF333947;
    public static final int ACCENT            = 0xFFE5393F;
    public static final int ACCENT_HOVER      = 0xFFF25257;
    public static final int ACCENT_SOFT       = 0x26E5393F;
    public static final int ACCENT_SURFACE    = 0xFF2A161B;
    public static final int ACCENT_BORDER     = 0x99E5393F;
    public static final int TEXT_PRIMARY      = 0xFFF3F5F8;
    public static final int TEXT_SECONDARY    = 0xFFB8C0CC;
    public static final int TEXT_MUTED        = 0xFF7B8494;
    public static final int TEXT_DANGER       = 0xFFFF6B70;
    public static final int TEXT_SUCCESS      = 0xFF5CD68D;
    public static final int NAMETAG_PLATE     = 0x80000000;

    private static final int[][] CORNER_INSETS = {
            {},
            {1},
            {2, 1},
            {2, 1, 1},
            {3, 2, 1, 1}
    };

    private StudioTheme() {
    }

    public static void drawScrim(GuiGraphicsExtractor ctx, int width, int height) {
        ctx.blurBeforeThisStratum();
        ctx.fill(0, 0, width, height, SCRIM);
        ctx.fillGradient(0, 0, width, height / 2, 0x200E121A, 0x00000000);
        ctx.fillGradient(0, height / 2, width, height, 0x00000000, 0x44000000);
    }

    public static void drawRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int fill) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = clampRadius(w, h, radius);
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + h, fill);
            return;
        }
        int[] insets = CORNER_INSETS[r];
        for (int i = 0; i < insets.length; i++) {
            int inset = insets[i];
            ctx.fill(x + inset, y + i, x + w - inset, y + i + 1, fill);
            ctx.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, fill);
        }
        if (h > insets.length * 2) {
            ctx.fill(x, y + insets.length, x + w, y + h - insets.length, fill);
        }
    }

    public static void drawRoundedPanel(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int fill, int border) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (w <= 2 || h <= 2) {
            ctx.fill(x, y, x + w, y + h, border);
            return;
        }
        int r = clampRadius(w, h, radius);
        if (r <= 0) {
            ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
            ctx.fill(x, y, x + w, y + 1, border);
            ctx.fill(x, y + h - 1, x + w, y + h, border);
            ctx.fill(x, y + 1, x + 1, y + h - 1, border);
            ctx.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
            return;
        }

        int[] insets = CORNER_INSETS[r];
        for (int i = 0; i < insets.length; i++) {
            int topY = y + i;
            int botY = y + h - 1 - i;
            int rowInset = insets[i];
            if (i == 0) {
                ctx.fill(x + rowInset, topY, x + w - rowInset, topY + 1, border);
                ctx.fill(x + rowInset, botY, x + w - rowInset, botY + 1, border);
            } else {
                int innerInset = Math.max(rowInset + 1, insets[i - 1]);
                drawPanelRow(ctx, x, w, topY, rowInset, innerInset, fill, border);
                drawPanelRow(ctx, x, w, botY, rowInset, innerInset, fill, border);
            }
        }

        int midTop = y + insets.length;
        int midBot = y + h - insets.length;
        if (midBot > midTop) {
            ctx.fill(x + 1, midTop, x + w - 1, midBot, fill);
            ctx.fill(x, midTop, x + 1, midBot, border);
            ctx.fill(x + w - 1, midTop, x + w, midBot, border);
        }
    }

    private static void drawPanelRow(GuiGraphicsExtractor ctx, int x, int w, int rowY,
                                     int outerInset, int innerInset, int fill, int border) {
        int leftEnd = Math.min(x + innerInset, x + w - outerInset);
        int rightStart = Math.max(leftEnd, x + w - innerInset);
        ctx.fill(x + outerInset, rowY, leftEnd, rowY + 1, border);
        if (rightStart > leftEnd) {
            ctx.fill(leftEnd, rowY, rightStart, rowY + 1, fill);
        }
        if (x + w - outerInset > rightStart) {
            ctx.fill(rightStart, rowY, x + w - outerInset, rowY + 1, border);
        }
    }

    public static void drawPill(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int fill, int border) {
        drawRoundedPanel(ctx, x, y, w, h, Math.min(4, h / 2), fill, border);
    }

    public static void drawHairlineH(GuiGraphicsExtractor ctx, int x, int y, int w, int color) {
        if (w > 0) {
            ctx.fill(x, y, x + w, y + 1, color);
        }
    }

    public static void drawHairlineV(GuiGraphicsExtractor ctx, int x, int y, int h, int color) {
        if (h > 0) {
            ctx.fill(x, y, x + 1, y + h, color);
        }
    }

    public static void drawNametagPlate(GuiGraphicsExtractor ctx, Font font, Component text, int centerX, int y) {
        int textWidth = font.width(text);
        int padX = 4;
        int padY = 2;
        int boxW = textWidth + padX * 2;
        int boxH = font.lineHeight + padY * 2;
        int x = centerX - boxW / 2;
        ctx.fill(x, y, x + boxW, y + boxH, NAMETAG_PLATE);
        ctx.text(font, text, x + padX, y + padY + 1, TEXT_PRIMARY, false);
    }

    private static int clampRadius(int w, int h, int radius) {
        if (radius <= 0) {
            return 0;
        }
        int maxAllowed = Math.min(4, Math.min((w - 2) / 2, (h - 2) / 2));
        return Math.max(0, Math.min(radius, maxAllowed));
    }
}
