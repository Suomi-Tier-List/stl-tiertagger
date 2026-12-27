package com.tiertagger.drawer;

import com.mojang.blaze3d.platform.NativeImage;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.util.HexColor;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Saturation/brightness field with a hue bar. Textures belong to the widget, so call {@link #release()} when done. */
final class ColorField extends AbstractWidget {
    private static final Identifier SHADE_ID = Identifier.fromNamespaceAndPath("suomitiertagger", "dynamic/shade");
    private static final Identifier HUE_ID = Identifier.fromNamespaceAndPath("suomitiertagger", "dynamic/hue");
    private static final int HUE_WIDTH = 14;
    private static final int GAP = 6;

    private enum Drag { NONE, SHADE, HUE }

    private final IntConsumer onChange;
    private final int shadeWidth;
    private float hue;
    private float saturation;
    private float brightness;
    private Drag drag = Drag.NONE;
    private DynamicTexture shadeTexture;
    private DynamicTexture hueTexture;
    private float paintedHue = -1f;

    ColorField(int x, int y, int width, int height, Component message, int rgb, IntConsumer onChange) {
        super(x, y, width, height, message);
        this.onChange = onChange;
        this.shadeWidth = width - HUE_WIDTH - GAP;
        setColor(rgb);
    }

    void setColor(int rgb) {
        float[] hsb = java.awt.Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
        // Greys have no hue and black has no saturation, so keep where the markers already are.
        if (hsb[1] > 0f && hsb[2] > 0f) hue = hsb[0];
        if (hsb[2] > 0f) saturation = hsb[1];
        brightness = hsb[2];
    }

    int color() {
        return java.awt.Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        paint();
        int x = getX();
        int y = getY();
        int hueX = x + shadeWidth + GAP;
        ctx.blit(RenderPipelines.GUI_TEXTURED, SHADE_ID, x, y, 0f, 0f, shadeWidth, height, shadeWidth, height);
        ctx.blit(RenderPipelines.GUI_TEXTURED, HUE_ID, hueX, y, 0f, 0f, HUE_WIDTH, height, HUE_WIDTH, height);

        int markX = x + Math.round(saturation * (shadeWidth - 1));
        int markY = y + Math.round((1f - brightness) * (height - 1));
        ctx.outline(markX - 3, markY - 3, 7, 7, HexColor.inkOn(color()));
        int hueY = y + Math.round(hue * (height - 1));
        ctx.fill(hueX - 2, hueY - 2, hueX + HUE_WIDTH + 2, hueY + 2, HudTheme.INK);
        ctx.fill(hueX - 2, hueY - 1, hueX + HUE_WIDTH + 2, hueY + 1, HudTheme.ICE);
        handleCursor(ctx);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubled) {
        drag = event.x() < getX() + shadeWidth + GAP / 2.0 ? Drag.SHADE : Drag.HUE;
        aim(event.x(), event.y());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        aim(event.x(), event.y());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        drag = Drag.NONE;
    }

    @Override
    public void playDownSound(SoundManager sounds) {
        // Dragging a colour is continuous; a button click would be misleading.
    }

    private void aim(double mouseX, double mouseY) {
        if (drag == Drag.NONE) return;
        float down = Math.clamp((float) (mouseY - getY()) / (height - 1), 0f, 1f);
        if (drag == Drag.HUE) {
            hue = Math.min(down, 0.9999f);
        } else {
            saturation = Math.clamp((float) (mouseX - getX()) / (shadeWidth - 1), 0f, 1f);
            brightness = 1f - down;
        }
        onChange.accept(color());
    }

    private void paint() {
        var textures = Minecraft.getInstance().getTextureManager();
        if (hueTexture == null) {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, HUE_WIDTH, height, false);
            for (int py = 0; py < height; py++) {
                int argb = java.awt.Color.HSBtoRGB(py / (float) (height - 1), 1f, 1f);
                for (int px = 0; px < HUE_WIDTH; px++) image.setPixel(px, py, argb);
            }
            hueTexture = new DynamicTexture(() -> "tiertagger_hue", image);
            textures.register(HUE_ID, hueTexture);
        }
        if (shadeTexture != null && paintedHue == hue) return;
        if (shadeTexture == null) {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, shadeWidth, height, false);
            paintShades(image);
            shadeTexture = new DynamicTexture(() -> "tiertagger_shade", image);
            textures.register(SHADE_ID, shadeTexture);
        } else {
            paintShades(shadeTexture.getPixels());
            shadeTexture.upload();
        }
        paintedHue = hue;
    }

    private void paintShades(NativeImage image) {
        for (int py = 0; py < height; py++) {
            float b = 1f - py / (float) (height - 1);
            for (int px = 0; px < shadeWidth; px++) {
                image.setPixel(px, py, java.awt.Color.HSBtoRGB(hue, px / (float) (shadeWidth - 1), b));
            }
        }
    }

    void release() {
        var textures = Minecraft.getInstance().getTextureManager();
        if (hueTexture != null) textures.release(HUE_ID);
        if (shadeTexture != null) textures.release(SHADE_ID);
        hueTexture = null;
        shadeTexture = null;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, createNarrationMessage());
    }
}
