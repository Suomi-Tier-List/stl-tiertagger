package com.tiertagger.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public final class OverlayTheme {
    public static final int SCRIM             = 0xC6090B0F;
    public static final int SHELL_BG          = 0xFA0E1117;
    public static final int SHELL_EDGE        = 0xFF303540;
    public static final int SHELL_EDGE_SOFT   = 0xFF232833;
    public static final int HEADER_BG         = 0xFF131720;
    public static final int SIDEBAR_BG        = 0xFF10131A;
    public static final int CARD_BG           = 0xF5171B24;
    public static final int CARD_BG_ALT       = 0xF51B202A;
    public static final int CARD_EDGE         = 0xFF2E3442;
    public static final int CARD_HIGHLIGHT    = 0x18FFFFFF;
    public static final int CONTROL_BG        = 0xFF1E232E;
    public static final int CONTROL_HOVER     = 0xFF282E3C;
    public static final int CONTROL_DISABLED  = 0xFF161921;
    public static final int ACCENT            = 0xFFE5393F;
    public static final int ACCENT_HOVER      = 0xFFFF5257;
    public static final int ACCENT_DARK       = 0xFF8F1E24;
    public static final int ACCENT_DIM        = 0x66E5393F;
    public static final int ACCENT_SURFACE    = 0xFF321920;
    public static final int SUCCESS           = 0xFF37B374;
    public static final int SUCCESS_HOVER     = 0xFF45C986;
    public static final int SUCCESS_DARK      = 0xFF226945;
    public static final int SUCCESS_SURFACE   = 0xFF162C22;
    public static final int WARNING           = 0xFFF0B44C;
    public static final int WARNING_SURFACE   = 0xFF312614;
    public static final int DANGER_BG         = 0xFF381920;
    public static final int DANGER_HOVER      = 0xFF52212B;
    public static final int DANGER_BORDER     = 0xFFA32E37;
    public static final int TEXT_PRIMARY      = 0xFFF4F6F8;
    public static final int TEXT_SECONDARY    = 0xFFC9CED6;
    public static final int TEXT_MUTED        = 0xFF8C95A4;
    public static final int TEXT_DANGER       = 0xFFFF6B70;
    public static final int TEXT_SUCCESS      = 0xFF71D69A;
    public static final int NAMETAG_PILL_BG   = 0x66000000;
    public static final int CHAT_LINE_BG      = 0x80000000;

    private OverlayTheme() {
    }

    public static void drawScrim(GuiGraphicsExtractor context, int width, int height) {
        context.fill(0, 0, width, height, SCRIM);
        context.fillGradient(0, 0, width, height / 2, 0x24101420, 0x00000000);
        context.fillGradient(0, height / 3, width, height, 0x00000000, 0x58000000);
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

    public static void drawShadowedPanel(GuiGraphicsExtractor context, int x, int y, int width, int height, int fillColor, int borderColor) {
        context.fill(x + 4, y + 5, x + width + 4, y + height + 5, 0x66000000);
        drawPanel(context, x, y, width, height, fillColor, borderColor);
    }

    public static void drawDivider(GuiGraphicsExtractor context, int x, int y, int width) {
        context.fill(x, y, x + width, y + 1, SHELL_EDGE_SOFT);
    }

    public static void drawCard(GuiGraphicsExtractor context, int x, int y, int width, int height, boolean accent) {
        drawPanel(context, x, y, width, height, accent ? CARD_BG_ALT : CARD_BG, CARD_EDGE);
        context.fill(x + 1, y + 1, x + width - 1, y + 2, CARD_HIGHLIGHT);
        if (accent) {
            context.fill(x, y, x + 2, y + height, ACCENT);
        }
    }

    public static void drawInset(GuiGraphicsExtractor context, int x, int y, int width, int height) {
        drawPanel(context, x, y, width, height, CONTROL_BG, SHELL_EDGE_SOFT);
    }

    public static void drawStatusDot(GuiGraphicsExtractor context, int x, int y, int color) {
        context.fill(x + 1, y, x + 5, y + 6, color);
        context.fill(x, y + 1, x + 6, y + 5, color);
    }

    public static void drawFloatingTooltip(GuiGraphicsExtractor context, Font font, Component text,
                                           int mouseX, int mouseY, int screenWidth, int screenHeight) {
        if (text == null) return;
        int padX = 6;
        int padY = 4;
        int boxW = font.width(text) + padX * 2;
        int boxH = font.lineHeight + padY * 2;
        int x = mouseX + 10;
        int y = mouseY - boxH - 4;
        if (x + boxW > screenWidth - 4) x = Math.max(4, mouseX - boxW - 10);
        if (y < 4) y = Math.min(screenHeight - boxH - 4, mouseY + 14);
        drawShadowedPanel(context, x, y, boxW, boxH, 0xF5121620, ACCENT_DARK);
        context.text(font, text, x + padX, y + padY, TEXT_PRIMARY);
    }

    public static void drawActionButton(GuiGraphicsExtractor context, Font font, Button button, boolean primary, boolean danger) {
        if (button == null || !button.visible) return;
        int x = button.getX();
        int y = button.getY();
        int width = button.getWidth();
        int height = button.getHeight();
        boolean hovered = button.isHovered() && button.active;

        int fill;
        int border;
        int textColor;
        if (!button.active) {
            fill = CONTROL_DISABLED;
            border = SHELL_EDGE_SOFT;
            textColor = TEXT_MUTED;
        } else if (danger) {
            fill = hovered ? DANGER_HOVER : DANGER_BG;
            border = DANGER_BORDER;
            textColor = TEXT_DANGER;
        } else if (primary) {
            fill = hovered ? ACCENT_HOVER : ACCENT;
            border = hovered ? 0xFFFF7A7E : ACCENT_HOVER;
            textColor = 0xFFFFFFFF;
        } else {
            fill = hovered ? CONTROL_HOVER : CONTROL_BG;
            border = button.isFocused() ? ACCENT : CARD_EDGE;
            textColor = hovered ? TEXT_PRIMARY : TEXT_SECONDARY;
        }

        drawPanel(context, x, y, width, height, fill, border);
        if (button.active) {
            context.fill(x + 1, y + 1, x + width - 1, y + 2, 0x16FFFFFF);
        }
        Component label = fitText(font, button.getMessage(), Math.max(8, width - 8));
        context.centeredText(font, label, x + width / 2,
                y + (height - font.lineHeight) / 2, textColor);
    }

    public static Component fitText(Font font, Component message, int maxWidth) {
        if (font.width(message) <= maxWidth) {
            return message;
        }
        String ellipsis = "...";
        int labelWidth = Math.max(0, maxWidth - font.width(ellipsis));
        return Component.literal(font.plainSubstrByWidth(message.getString(), labelWidth) + ellipsis);
    }

    public static int lerpColor(int from, int to, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int a1 = (from >>> 24) & 0xFF, r1 = (from >>> 16) & 0xFF, g1 = (from >>> 8) & 0xFF, b1 = from & 0xFF;
        int a2 = (to >>> 24) & 0xFF, r2 = (to >>> 16) & 0xFF, g2 = (to >>> 8) & 0xFF, b2 = to & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * clamped);
        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
