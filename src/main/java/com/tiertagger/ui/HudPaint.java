package com.tiertagger.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** Drawing shared by the mod's screens, all in {@link HudTheme} colours. */
public final class HudPaint {
    public static final int HEADER_HEIGHT = 30;
    public static final int FOOTER_HEIGHT = 32;
    public static final int LINE_HEIGHT = 11;

    private static final int SCRIM = 0x99080A0F;
    private static final double PROGRESS_SECONDS = 1.4;
    private static final Identifier LOGO = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");

    private HudPaint() {}

    // ---- dialogs ----

    public static void scrim(GuiGraphicsExtractor ctx, int width, int height) {
        ctx.fill(0, 0, width, height, SCRIM);
    }

    /** Panel with the logo and a title in its header. */
    public static void dialog(GuiGraphicsExtractor ctx, Font font, int x, int y, int w, int h, Component title) {
        ctx.fill(x, y, x + w, y + h, HudTheme.PANEL);
        ctx.outline(x - 1, y - 1, w + 2, h + 2, HudTheme.LINE);
        ctx.fill(x, y + HEADER_HEIGHT - 1, x + w, y + HEADER_HEIGHT, HudTheme.LINE);
        logo(ctx, x + 8, y + 6);
        ctx.text(font, title, x + 32, y + 11, HudTheme.ICE, false);
    }

    public static void logo(GuiGraphicsExtractor ctx, int x, int y) {
        ctx.blit(RenderPipelines.GUI_TEXTURED, LOGO, x, y, 0f, 0f, 18, 18, 256, 256, 256, 256);
    }

    /** Status box: a coloured bar and icon with the message next to it. Returns its height. */
    public static int banner(GuiGraphicsExtractor ctx, Font font, int x, int y, int w, Component text,
                             int color, boolean success) {
        int textWidth = w - 30;
        int h = Math.max(1, font.split(text, textWidth).size()) * LINE_HEIGHT + 11;
        ctx.fill(x, y, x + w, y + h, HudTheme.FIELD);
        ctx.fill(x, y, x + 2, y + h, color);
        if (success) check(ctx, x + 11, y + h / 2 - 2, color);
        else alert(ctx, x + 14, y + h / 2 - 3, color);
        paragraph(ctx, font, text, x + 24, y + 7, textWidth, HudTheme.ICE, false);
        return h;
    }

    /** Bar for work whose length is unknown. */
    public static void progress(GuiGraphicsExtractor ctx, int x, int y, int w) {
        double phase = System.nanoTime() / 1_000_000_000.0 / PROGRESS_SECONDS;
        int part = w / 3;
        int offset = (int) Math.round((w - part) * (0.5 - 0.5 * Math.cos(phase * Math.PI * 2.0)));
        ctx.fill(x, y, x + w, y + 3, HudTheme.LINE);
        ctx.fill(x + offset, y, x + offset + part, y + 3, HudTheme.CRIMSON);
    }

    // ---- text ----

    /** Draws wrapped text and returns the y below it. When centred, x is still the left edge. */
    public static int paragraph(GuiGraphicsExtractor ctx, Font font, Component text, int x, int y, int maxWidth,
                                int color, boolean centred) {
        for (FormattedCharSequence line : font.split(text, maxWidth)) {
            ctx.text(font, line, centred ? x + (maxWidth - font.width(line)) / 2 : x, y, color, false);
            y += LINE_HEIGHT;
        }
        return y;
    }

    public static String fit(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        return font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
    }

    // ---- controls ----

    /** Centres the label and shortens it if a translation does not fit. */
    public static void label(GuiGraphicsExtractor ctx, HudButton b, int color) {
        Font font = Minecraft.getInstance().font;
        String text = fit(font, b.getMessage().getString(), b.getWidth() - 4);
        ctx.text(font, text, b.getX() + (b.getWidth() - font.width(text) + 1) / 2,
                b.getY() + (b.getHeight() - 8) / 2, color, false);
    }

    public static void primary(GuiGraphicsExtractor ctx, HudButton b, float on) {
        int fill = !b.active ? HudTheme.LINE : b.isHovered() ? HudTheme.CRIMSON_HOVER : HudTheme.CRIMSON;
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), fill);
        label(ctx, b, b.active ? HudTheme.ICE : HudTheme.OFF);
    }

    public static void secondary(GuiGraphicsExtractor ctx, HudButton b, float on) {
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), b.isHovered() ? HudTheme.LINE_STRONG : HudTheme.LINE);
        label(ctx, b, HudTheme.ICE);
    }

    public static void field(GuiGraphicsExtractor ctx, int x, int y, int w, int h, boolean focused, boolean invalid) {
        ctx.fill(x, y, x + w, y + h, HudTheme.FIELD);
        ctx.outline(x, y, w, h, invalid ? HudTheme.DANGER : focused ? HudTheme.ICE : HudTheme.LINE);
    }

    // ---- icons, x and y are the top left corner ----

    public static void cross(GuiGraphicsExtractor ctx, int x, int y, int color) {
        for (int i = 0; i < 8; i++) {
            ctx.fill(x + i, y + i, x + i + 1, y + i + 1, color);
            ctx.fill(x + 7 - i, y + i, x + 8 - i, y + i + 1, color);
        }
    }

    public static void check(GuiGraphicsExtractor ctx, int x, int y, int color) {
        for (int i = 0; i < 7; i++) {
            int top = y + (i < 3 ? 2 + i : 6 - i);
            ctx.fill(x + i, top - 1, x + i + 1, top + 1, color);
        }
    }

    public static void alert(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x, y, x + 2, y + 4, color);
        ctx.fill(x, y + 5, x + 2, y + 7, color);
    }
}
