package com.tiertagger.ui;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class StudioTheme {
    public static final int SCRIM             = 0x8C080A0F;
    public static final int SHELL_BG          = 0xF2101216;
    public static final int SHELL_BORDER      = 0xFF232730;
    public static final int SHELL_HIGHLIGHT   = 0x18FFFFFF;
    public static final int HEADER_BG         = 0xFA12151B;
    public static final int FOOTER_BG         = 0xFA12151B;
    public static final int STAGE_BG          = 0xFF13161C;
    public static final int CARD_BG           = 0xFF14171E;
    public static final int CARD_BORDER       = 0xFF20242D;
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
    public static final int DANGER_SURFACE    = 0xFF211317;
    public static final int DANGER_BORDER     = 0x66E5393F;
    public static final int WARNING           = 0xFFF5A623;
    public static final int WARNING_SURFACE   = 0xFF292114;
    public static final int WARNING_BORDER    = 0x88F5A623;
    public static final int SUCCESS_SURFACE   = 0xFF13241B;
    public static final int SUCCESS_BORDER    = 0x885CD68D;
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

    public static void drawElevatedShadow(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int level) {
        int clamped = Mth.clamp(level, 1, 3);
        if (clamped >= 3) {
            drawRoundedRect(ctx, x - 3, y + 3, w + 6, h + 6, Math.min(4, radius + 1), 0x1A000000);
        }
        if (clamped >= 2) {
            drawRoundedRect(ctx, x - 1, y + 2, w + 2, h + 4, radius, 0x26000000);
        }
        drawRoundedRect(ctx, x + 1, y + clamped + 1, w, h, radius, clamped == 1 ? 0x28000000 : 0x3D000000);
    }

    public static void drawSurfaceSheen(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int topAlpha) {
        if (w <= 4 || h <= 4 || topAlpha <= 0) {
            return;
        }
        int sheenH = Math.min(12, h / 2);
        ctx.fillGradient(x + 2, y + 1, x + w - 2, y + 1 + sheenH,
                UiMotion.withAlpha(0xFFFFFF, topAlpha), 0x00FFFFFF);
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

    public static void drawRoundedOutline(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int border) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = clampRadius(w, h, radius);
        if (r <= 0) {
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
                int leftEnd = Math.min(x + innerInset, x + w - rowInset);
                int rightStart = Math.max(leftEnd, x + w - innerInset);
                ctx.fill(x + rowInset, topY, leftEnd, topY + 1, border);
                ctx.fill(rightStart, topY, x + w - rowInset, topY + 1, border);
                ctx.fill(x + rowInset, botY, leftEnd, botY + 1, border);
                ctx.fill(rightStart, botY, x + w - rowInset, botY + 1, border);
            }
        }
        int midTop = y + insets.length;
        int midBot = y + h - insets.length;
        if (midBot > midTop) {
            ctx.fill(x, midTop, x + 1, midBot, border);
            ctx.fill(x + w - 1, midTop, x + w, midBot, border);
        }
    }

    public static void drawFocusRing(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius) {
        drawRoundedOutline(ctx, x - 2, y - 2, w + 4, h + 4, Math.min(4, radius + 1), 0x40E5393F);
        drawRoundedOutline(ctx, x - 1, y - 1, w + 2, h + 2, radius, ACCENT_HOVER);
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

    public static void drawTopRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int fill) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = clampRadius(w, h, radius);
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + h, fill);
            return;
        }
        int[] insets = CORNER_INSETS[r];
        int topRows = Math.min(h, insets.length);
        for (int i = 0; i < topRows; i++) {
            int inset = insets[i];
            ctx.fill(x + inset, y + i, x + w - inset, y + i + 1, fill);
        }
        if (h > topRows) {
            ctx.fill(x, y + topRows, x + w, y + h, fill);
        }
    }

    public static void drawBottomRoundedRect(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int radius, int fill) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = clampRadius(w, h, radius);
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + h, fill);
            return;
        }
        int[] insets = CORNER_INSETS[r];
        int botRows = Math.min(h, insets.length);
        if (h > botRows) {
            ctx.fill(x, y, x + w, y + h - botRows, fill);
        }
        for (int i = 0; i < botRows; i++) {
            int inset = insets[i];
            int rowY = y + h - 1 - i;
            ctx.fill(x + inset, rowY, x + w - inset, rowY + 1, fill);
        }
    }

    public static void drawSectionCard(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
        drawRoundedPanel(ctx, x, y, w, h, 4, CARD_BG, CARD_BORDER);
        if (w > 8) {
            drawHairlineH(ctx, x + 4, y + 1, w - 8, 0x0BFFFFFF);
        }
    }

    public static void drawDangerCard(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
        drawRoundedPanel(ctx, x, y, w, h, 4, DANGER_SURFACE, DANGER_BORDER);
        if (w > 8) {
            drawHairlineH(ctx, x + 4, y + 1, w - 8, 0x14E5393F);
        }
    }

    /** Draws a pixel-crisp 7x5 checkmark centered around (cx, cy). */
    public static void drawCheckIcon(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        int sx = cx - 3;
        int sy = cy - 2;
        ctx.fill(sx,     sy + 2, sx + 1, sy + 4, color);
        ctx.fill(sx + 1, sy + 3, sx + 2, sy + 5, color);
        ctx.fill(sx + 2, sy + 4, sx + 3, sy + 5, color);
        ctx.fill(sx + 3, sy + 2, sx + 4, sy + 4, color);
        ctx.fill(sx + 4, sy + 1, sx + 5, sy + 3, color);
        ctx.fill(sx + 5, sy,     sx + 6, sy + 2, color);
        ctx.fill(sx + 6, sy,     sx + 7, sy + 1, color);
    }

    /** Draws a pixel-crisp 7x7 counter-clockwise reset arrow centered around (cx, cy). */
    public static void drawResetIcon(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        int sx = cx - 3;
        int sy = cy - 3;
        // Top & right & bottom arc
        ctx.fill(sx + 2, sy,     sx + 6, sy + 1, color);
        ctx.fill(sx + 6, sy + 1, sx + 7, sy + 5, color);
        ctx.fill(sx + 2, sy + 6, sx + 6, sy + 7, color);
        ctx.fill(sx + 1, sy + 5, sx + 2, sy + 6, color);
        // Left arrow head pointing down-left
        ctx.fill(sx + 1, sy + 1, sx + 2, sy + 3, color);
        ctx.fill(sx,     sy + 2, sx + 3, sy + 3, color);
        ctx.fill(sx + 1, sy + 3, sx + 2, sy + 4, color);
    }

    /** Draws a pixel-crisp 7x7 close (X) icon centered around (cx, cy). */
    public static void drawCloseIcon(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        int sx = cx - 3;
        int sy = cy - 3;
        for (int i = 0; i < 7; i++) {
            ctx.fill(sx + i, sy + i, sx + i + 1, sy + i + 1, color);
            ctx.fill(sx + 6 - i, sy + i, sx + 7 - i, sy + i + 1, color);
        }
    }

    /** Draws a pixel-crisp 7x7 magnifier icon centered around (cx, cy). */
    public static void drawSearchIcon(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        int sx = cx - 3;
        int sy = cy - 3;
        ctx.fill(sx + 1, sy,     sx + 4, sy + 1, color);
        ctx.fill(sx + 1, sy + 4, sx + 4, sy + 5, color);
        ctx.fill(sx,     sy + 1, sx + 1, sy + 4, color);
        ctx.fill(sx + 4, sy + 1, sx + 5, sy + 4, color);
        ctx.fill(sx + 4, sy + 4, sx + 5, sy + 5, color);
        ctx.fill(sx + 5, sy + 5, sx + 6, sy + 6, color);
        ctx.fill(sx + 6, sy + 6, sx + 7, sy + 7, color);
    }

    /** Draws a pixel-crisp 2x7 alert (!) icon centered around (cx, cy). */
    public static void drawAlertIcon(GuiGraphicsExtractor ctx, int cx, int cy, int color) {
        int sx = cx - 1;
        int sy = cy - 3;
        ctx.fill(sx, sy,     sx + 2, sy + 4, color);
        ctx.fill(sx, sy + 5, sx + 2, sy + 7, color);
    }

    public static void drawSoftEllipseShadow(GuiGraphicsExtractor ctx, int cx, int cy, int rx, int ry, float alphaFactor) {
        if (alphaFactor <= 0.02f || rx <= 2 || ry <= 1) {
            return;
        }
        int[] alphas = {0x16, 0x22, 0x30, 0x3D};
        for (int i = 0; i < 4; i++) {
            float scale = 1.0f - i * 0.22f;
            int w = Math.max(4, Math.round(rx * 2 * scale));
            int h = Math.max(2, Math.round(ry * 2 * scale));
            int color = UiMotion.scaleAlpha(UiMotion.withAlpha(0x000000, alphas[i]), alphaFactor);
            drawRoundedRect(ctx, cx - w / 2, cy - h / 2, w, h, Math.min(4, h / 2), color);
        }
    }

    public static void drawScrollEdgeFades(GuiGraphicsExtractor ctx, int x, int y, int w, int h,
                                            boolean topFade, boolean bottomFade, int fadeColor) {
        int fadeH = Math.min(12, h / 4);
        if (fadeH <= 1 || w <= 0) {
            return;
        }
        int solid = UiMotion.withAlpha(fadeColor, 0xD8);
        int clear = UiMotion.withAlpha(fadeColor, 0x00);
        if (topFade) {
            ctx.fillGradient(x, y, x + w, y + fadeH, solid, clear);
        }
        if (bottomFade) {
            ctx.fillGradient(x, y + h - fadeH, x + w, y + h, clear, solid);
        }
    }

    public static void drawStudioButton(GuiGraphicsExtractor ctx, Font font, Button button,
                                        boolean primary, boolean danger, float hoverAmt, boolean showFocusRing) {
        if (button == null || !button.visible) {
            return;
        }
        boolean hovered = button.isHovered() && button.active;
        if (hovered) {
            ctx.requestCursor(CursorTypes.POINTING_HAND);
        }

        int baseFill;
        int hoverFill;
        int border;
        int textColor;

        if (!button.active) {
            baseFill = CONTROL_DISABLED;
            hoverFill = CONTROL_DISABLED;
            border = HAIRLINE;
            textColor = TEXT_MUTED;
        } else if (primary) {
            baseFill = ACCENT;
            hoverFill = ACCENT_HOVER;
            border = ACCENT_HOVER;
            textColor = 0xFFFFFFFF;
        } else if (danger) {
            baseFill = ACCENT_SURFACE;
            hoverFill = 0xFF3E1C21;
            border = ACCENT_BORDER;
            textColor = TEXT_DANGER;
        } else {
            baseFill = SURFACE_SUBTLE;
            hoverFill = SURFACE_HOVER;
            border = hoverAmt > 0.4f ? HAIRLINE_STRONG : HAIRLINE;
            textColor = UiMotion.lerpColor(TEXT_SECONDARY, TEXT_PRIMARY, hoverAmt);
        }

        int fill = button.active ? UiMotion.lerpColor(baseFill, hoverFill, hoverAmt) : CONTROL_DISABLED;
        int x = button.getX();
        int y = button.getY();
        int w = button.getWidth();
        int h = button.getHeight();
        drawRoundedPanel(ctx, x, y, w, h, 3, fill, border);
        if (button.active && (hoverAmt > 0.05f || primary)) {
            int alpha = primary ? 24 : Math.round(hoverAmt * 18);
            drawSurfaceSheen(ctx, x, y, w, h, alpha);
        }
        if (showFocusRing && button.isFocused()) {
            drawFocusRing(ctx, x, y, w, h, 3);
        }

        Component msg = button.getMessage();
        int maxW = Math.max(8, w - 10);
        if (font.width(msg) > maxW) {
            String ellipsis = "...";
            int labelW = Math.max(0, maxW - font.width(ellipsis));
            msg = Component.literal(font.plainSubstrByWidth(msg.getString(), labelW) + ellipsis);
        }
        ctx.centeredText(font, msg, x + w / 2, y + (h - font.lineHeight) / 2 + 1, textColor);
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
