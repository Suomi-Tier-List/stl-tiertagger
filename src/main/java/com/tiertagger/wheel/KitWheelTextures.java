package com.tiertagger.wheel;

import com.mojang.blaze3d.platform.NativeImage;
import com.tiertagger.ui.HudTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Ring and highlight textures, built on first use and rebuilt only when the wheel changes size. */
final class KitWheelTextures {
    private static final int TEXELS_PER_PIXEL = 2;
    private static final double SLICE_GAP = 2.0;
    static final int HUB_GAP = 5;
    private static final int BASE = KitWheelModel.KITS.size();

    private final DynamicTexture[] textures = new DynamicTexture[BASE + 1];
    private int outer;
    private int inner;

    void resize(int outerRadius, int innerRadius) {
        if (outer == outerRadius && inner == innerRadius) return;
        for (int i = 0; i < textures.length; i++) {
            if (textures[i] == null) continue;
            Minecraft.getInstance().getTextureManager().release(id(i));
            textures[i] = null;
        }
        outer = outerRadius;
        inner = innerRadius;
    }

    void drawRing(GuiGraphicsExtractor ctx, int cx, int cy, float alpha) {
        draw(ctx, BASE, cx, cy, alpha);
    }

    void drawHighlight(GuiGraphicsExtractor ctx, int slice, int cx, int cy, float alpha) {
        draw(ctx, slice, cx, cy, alpha);
    }

    private void draw(GuiGraphicsExtractor ctx, int index, int cx, int cy, float alpha) {
        int texels = outer * 2 * TEXELS_PER_PIXEL;
        if (textures[index] == null) {
            DynamicTexture texture = new DynamicTexture(() -> "tiertagger_kit_wheel_" + index, paint(index, texels));
            Minecraft.getInstance().getTextureManager().register(id(index), texture);
            textures[index] = texture;
        }
        int tint = Math.round(Math.clamp(alpha, 0f, 1f) * 255f) << 24 | 0xFFFFFF;
        ctx.blit(RenderPipelines.GUI_TEXTURED, id(index), cx - outer, cy - outer, 0f, 0f,
                outer * 2, outer * 2, texels, texels, texels, texels, tint);
    }

    private NativeImage paint(int index, int texels) {
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, texels, texels, true);
        double step = KitWheelModel.sliceAngle();
        for (int py = 0; py < texels; py++) {
            double y = (py + 0.5) / TEXELS_PER_PIXEL - outer;
            for (int px = 0; px < texels; px++) {
                double x = (px + 0.5) / TEXELS_PER_PIXEL - outer;
                double r = Math.sqrt(x * x + y * y);
                if (r > outer) continue;
                if (r < inner - HUB_GAP + 1) {
                    if (index == BASE) put(image, px, py, HudTheme.HUB, inner - HUB_GAP - r);
                    continue;
                }
                double turn = Math.atan2(x, -y) / step;
                long nearest = Math.round(turn);
                if (index != BASE && Math.floorMod(nearest, BASE) != index) continue;
                double toEdge = r * Math.sin((0.5 - Math.abs(turn - nearest)) * step) - SLICE_GAP / 2;
                double inside = Math.min(toEdge, Math.min(outer - r, r - inner));
                put(image, px, py, index == BASE ? HudTheme.SLICE : HudTheme.ICE, inside);
            }
        }
        return image;
    }

    /** Writes a colour, softened across one texel at the shape's edge. */
    private static void put(NativeImage image, int x, int y, int argb, double inside) {
        double coverage = Math.clamp(inside * TEXELS_PER_PIXEL + 0.5, 0.0, 1.0);
        if (coverage <= 0.0) return;
        int alpha = (int) Math.round((argb >>> 24) * coverage);
        image.setPixel(x, y, alpha << 24 | (argb & 0xFFFFFF));
    }

    private static Identifier id(int index) {
        return Identifier.fromNamespaceAndPath("suomitiertagger", "dynamic/kit_wheel_" + index);
    }
}
