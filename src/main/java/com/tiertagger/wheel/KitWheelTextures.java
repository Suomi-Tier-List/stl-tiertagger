package com.tiertagger.wheel;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * White shapes that are tinted when drawn: a fill and a rim for every slice, and the hub. They are built
 * on first use and rebuilt only when the wheel changes size.
 */
final class KitWheelTextures {
    static final int HUB_GAP = 5;
    private static final int TEXELS_PER_PIXEL = 2;
    private static final double SLICE_GAP = 2.0;
    private static final double RIM_WIDTH = 1.5;
    private static final int SLICES = KitWheelModel.KITS.size();
    private static final int HUB = SLICES * 2;

    /** A texture and the box it covers, in GUI pixels from the wheel's centre. */
    private record Shape(Identifier id, int x, int y, int width, int height) {}

    private final Shape[] shapes = new Shape[HUB + 1];
    private int outer;
    private int inner;

    void resize(int outerRadius, int innerRadius) {
        if (outer == outerRadius && inner == innerRadius) return;
        for (int i = 0; i < shapes.length; i++) {
            if (shapes[i] == null) continue;
            Minecraft.getInstance().getTextureManager().release(shapes[i].id());
            shapes[i] = null;
        }
        outer = outerRadius;
        inner = innerRadius;
    }

    void drawSlice(GuiGraphicsExtractor ctx, int slice, int cx, int cy, int argb) {
        draw(ctx, slice, cx, cy, argb);
    }

    void drawRim(GuiGraphicsExtractor ctx, int slice, int cx, int cy, int argb) {
        draw(ctx, SLICES + slice, cx, cy, argb);
    }

    void drawHub(GuiGraphicsExtractor ctx, int cx, int cy, int argb) {
        draw(ctx, HUB, cx, cy, argb);
    }

    private void draw(GuiGraphicsExtractor ctx, int index, int cx, int cy, int argb) {
        if (shapes[index] == null) shapes[index] = build(index);
        Shape shape = shapes[index];
        int texelWidth = shape.width() * TEXELS_PER_PIXEL;
        int texelHeight = shape.height() * TEXELS_PER_PIXEL;
        ctx.blit(RenderPipelines.GUI_TEXTURED, shape.id(), cx + shape.x(), cy + shape.y(), 0f, 0f,
                shape.width(), shape.height(), texelWidth, texelHeight, texelWidth, texelHeight, argb);
    }

    private Shape build(int index) {
        Identifier id = Identifier.fromNamespaceAndPath("suomitiertagger", "dynamic/kit_wheel_" + index);
        Shape shape = index == HUB
                ? new Shape(id, -inner, -inner, inner * 2, inner * 2)
                : sliceBox(id, index % SLICES);
        NativeImage image = new NativeImage(NativeImage.Format.RGBA,
                shape.width() * TEXELS_PER_PIXEL, shape.height() * TEXELS_PER_PIXEL, true);
        for (int py = 0; py < image.getHeight(); py++) {
            double y = (py + 0.5) / TEXELS_PER_PIXEL + shape.y();
            for (int px = 0; px < image.getWidth(); px++) {
                double x = (px + 0.5) / TEXELS_PER_PIXEL + shape.x();
                put(image, px, py, inside(index, x, y));
            }
        }
        DynamicTexture texture = new DynamicTexture(() -> "tiertagger_kit_wheel_" + index, image);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return shape;
    }

    /** Distance from a point to the edge of a shape, negative outside it. */
    private double inside(int index, double x, double y) {
        double r = Math.sqrt(x * x + y * y);
        if (index == HUB) return inner - HUB_GAP - r;
        double step = KitWheelModel.sliceAngle();
        double turn = Math.atan2(x, -y) / step;
        long nearest = Math.round(turn);
        if (Math.floorMod(nearest, SLICES) != index % SLICES) return -1;
        double toSide = r * Math.sin((0.5 - Math.abs(turn - nearest)) * step) - SLICE_GAP / 2;
        double depth = Math.min(toSide, Math.min(outer - r, r - inner));
        return index < SLICES ? depth : Math.min(depth, RIM_WIDTH - depth);
    }

    private Shape sliceBox(Identifier id, int slice) {
        double minX = outer, minY = outer, maxX = -outer, maxY = -outer;
        for (int i = -4; i <= 4; i++) {
            double angle = KitWheelModel.centreAngle(slice) + i / 8.0 * KitWheelModel.sliceAngle();
            for (int r : new int[] {inner, outer}) {
                double x = Math.sin(angle) * r;
                double y = -Math.cos(angle) * r;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        int x = (int) Math.floor(minX) - 1;
        int y = (int) Math.floor(minY) - 1;
        return new Shape(id, x, y, (int) Math.ceil(maxX) + 1 - x, (int) Math.ceil(maxY) + 1 - y);
    }

    /** Writes white, softened across one texel at the shape's edge. */
    private static void put(NativeImage image, int x, int y, double inside) {
        double coverage = Math.clamp(inside * TEXELS_PER_PIXEL + 0.5, 0.0, 1.0);
        if (coverage > 0.0) image.setPixel(x, y, (int) Math.round(255 * coverage) << 24 | 0xFFFFFF);
    }
}
