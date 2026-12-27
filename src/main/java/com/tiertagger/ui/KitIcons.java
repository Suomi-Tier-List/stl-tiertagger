package com.tiertagger.ui;

import com.tiertagger.wheel.KitWheelModel;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class KitIcons {
    private static final int TEXTURE_SIZE = 120;
    private static final Map<String, Identifier> TEXTURES = Map.of(
            "Sword", texture("sword"),
            "Axe", texture("axe"),
            "NethPot", texture("nethop"),
            "UHC", texture("uhc"),
            "DiaPot", texture("pot"),
            "Crystal", texture("vanilla"),
            "SMP", texture("smp"),
            "Mace", texture("mace"),
            "Spear", texture("spear"));

    private KitIcons() {}

    /** Draws a kit icon in a square box. "All" has no texture, so it is drawn as a 3x3 grid in the given colour. */
    public static void draw(GuiGraphicsExtractor ctx, String kit, int x, int y, int size, int argb) {
        Identifier texture = TEXTURES.get(kit);
        if (texture != null) {
            ctx.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, size, size,
                    TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, (argb & 0xFF000000) | 0xFFFFFF);
            return;
        }
        if (!KitWheelModel.ALL.equals(kit)) return;
        int gap = Math.max(1, size / 12);
        int cell = Math.max(2, (size * 3 / 4 - gap * 2) / 3);
        int inset = (size - (cell * 3 + gap * 2)) / 2;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int cx = x + inset + col * (cell + gap);
                int cy = y + inset + row * (cell + gap);
                ctx.fill(cx, cy, cx + cell, cy + cell, argb);
            }
        }
    }

    /** Dark copy of a kit icon to draw first, so the icon stands out on a background of its own colour. */
    public static void drawShadow(GuiGraphicsExtractor ctx, String kit, int x, int y, int size, int argb) {
        Identifier texture = TEXTURES.get(kit);
        if (texture == null) return;
        ctx.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, size, size,
                TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, argb);
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("suomitiertagger", "textures/stt/" + name + ".png");
    }
}
