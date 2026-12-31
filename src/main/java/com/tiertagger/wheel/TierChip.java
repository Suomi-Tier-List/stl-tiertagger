package com.tiertagger.wheel;

import com.tiertagger.ui.UiMotion;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

/** Same label as in the site's overall list: filled for a current tier, outlined for a retired one. */
public final class TierChip {
    public static final int HEIGHT = 11;
    private static final int PADDING = 7;

    private TierChip() {}

    public static int width(TextRenderer font, String tier) {
        return font.getWidth(tier) + PADDING;
    }

    public static void draw(DrawContext ctx, TextRenderer font, String tier, int x, int y, float alpha) {
        KitPalette.Chip chip = KitPalette.chip(tier);
        int right = x + width(font, tier);
        ctx.fill(x, y, right, y + HEIGHT, UiMotion.scaleAlpha(chip.border(), alpha));
        if (chip.fill() != chip.border()) {
            ctx.fill(x + 1, y + 1, right - 1, y + HEIGHT - 1, UiMotion.scaleAlpha(chip.fill(), alpha));
        }
        ctx.drawText(font, tier, x + 4, y + 2, UiMotion.scaleAlpha(chip.ink(), alpha), false);
    }
}
