package com.tiertagger.config;

import com.mojang.blaze3d.platform.NativeImage;
import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.function.Consumer;

public class ColorPickerScreen extends Screen {
    private static final int[] QUICK_SWATCHES = {
            0x990000, 0xFF0000, 0xFF9900, 0xFFCC00, 0xFFFF00,
            0xE8BA3A, 0xC4D3E7, 0xF89F5A, 0x81749A, 0x55FF55,
            0x55FFFF, 0xAAAAAA, 0x555555, 0xFFFFFF
    };
    private static final int SWATCH_SIZE = 15;
    private static final int SWATCH_GAP = 4;

    private final Screen parent;
    private final Consumer<String> onPick;
    private final int originalRgb;

    private float hue;
    private float sat;
    private float val;

    private int panelX, panelY, panelWidth, panelHeight;
    private int hueX, hueY, hueW, hueH;
    private int svX, svY, svW, svH;
    private int swatchStartX, swatchY;

    private boolean draggingHue = false;
    private boolean draggingSV = false;
    private boolean updatingHexField = false;

    private EditBox hexField;
    private Button applyButton;
    private Button cancelButton;

    private DynamicTexture hueBarTexture;
    private DynamicTexture svTexture;
    private float lastSvHue = Float.NaN;

    private static final Identifier HUE_BAR_ID = Identifier.fromNamespaceAndPath("tiertagger", "color_picker_hue");
    private static final Identifier SV_ID = Identifier.fromNamespaceAndPath("tiertagger", "color_picker_sv");

    public ColorPickerScreen(Screen parent, String initialHex, Consumer<String> onPick) {
        super(Component.translatable("tt.color_picker.title"));
        this.parent = parent;
        this.onPick = onPick;
        this.originalRgb = parseHexSafe(initialHex);
        float[] hsv = rgbToHsv(originalRgb);
        this.hue = hsv[0];
        this.sat = hsv[1];
        this.val = hsv[2];
    }

    @Override
    protected void init() {
        panelWidth = Math.min(340, this.width - 12);
        panelHeight = 236;
        panelX = (this.width - panelWidth) / 2;
        panelY = (this.height - panelHeight) / 2;

        hueW = 18;
        hueH = 104;
        hueX = panelX + 16;
        hueY = panelY + 52;

        svW = 122;
        svH = 104;
        svX = hueX + hueW + 14;
        svY = hueY;

        int rightX = svX + svW + 16;
        int rightW = Math.max(82, panelX + panelWidth - 16 - rightX);

        hexField = new EditBox(this.font, rightX, svY + 70, rightW, 18, Component.translatable("tt.color_picker.hex"));
        hexField.setMaxLength(7);
        hexField.setBordered(false);
        hexField.setValue(toHex(hsvToRgb(hue, sat, val)));
        hexField.setResponder(value -> {
            if (updatingHexField) return;
            Integer parsed = parseHexStrict(value);
            if (parsed != null) {
                float[] hsv = rgbToHsv(parsed);
                hue = hsv[0];
                sat = hsv[1];
                val = hsv[2];
            }
        });
        this.addRenderableWidget(hexField);

        int swatchesWidth = QUICK_SWATCHES.length * SWATCH_SIZE + (QUICK_SWATCHES.length - 1) * SWATCH_GAP;
        swatchStartX = panelX + Math.max(14, (panelWidth - swatchesWidth) / 2);
        swatchY = svY + svH + 22;

        int btnY = panelY + panelHeight - 28;
        int btnW = 92;
        cancelButton = Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(panelX + panelWidth - 14 - btnW * 2 - 8, btnY, btnW, 20).build();
        cancelButton.setAlpha(0.0F);
        this.addRenderableWidget(cancelButton);

        applyButton = Button.builder(Component.translatable("tt.action.apply"), b -> {
            String hex = toHex(hsvToRgb(hue, sat, val));
            onPick.accept(hex);
            Minecraft.getInstance().gui.setScreen(parent);
        }).bounds(panelX + panelWidth - 14 - btnW, btnY, btnW, 20).build();
        applyButton.setAlpha(0.0F);
        this.addRenderableWidget(applyButton);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Custom OverlayTheme scrim replaces vanilla blur.
    }

    private void buildHueBarTexture() {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, hueW, hueH, false);
        for (int i = 0; i < hueH; i++) {
            float h = 360f * i / (hueH - 1);
            int argb = toNativeImageArgb(hsvToRgb(h, 1f, 1f));
            for (int x = 0; x < hueW; x++) {
                img.setPixel(x, i, argb);
            }
        }
        if (hueBarTexture != null) hueBarTexture.close();
        hueBarTexture = new DynamicTexture(() -> "tiertagger_color_picker_hue", img);
        Minecraft.getInstance().getTextureManager().register(HUE_BAR_ID, hueBarTexture);
    }

    private void buildSvTexture() {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, svW, svH, false);
        for (int y = 0; y < svH; y++) {
            float v = 1f - (float) y / (svH - 1);
            for (int x = 0; x < svW; x++) {
                float s = (float) x / (svW - 1);
                img.setPixel(x, y, toNativeImageArgb(hsvToRgb(hue, s, v)));
            }
        }
        if (svTexture != null) svTexture.close();
        svTexture = new DynamicTexture(() -> "tiertagger_color_picker_sv", img);
        Minecraft.getInstance().getTextureManager().register(SV_ID, svTexture);
        lastSvHue = hue;
    }

    private static int toNativeImageArgb(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        OverlayTheme.drawScrim(ctx, this.width, this.height);
        OverlayTheme.drawShadowedPanel(ctx, panelX, panelY, panelWidth, panelHeight,
                OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);

        ctx.fill(panelX + 1, panelY + 1, panelX + panelWidth - 1, panelY + 34, OverlayTheme.HEADER_BG);
        ctx.fill(panelX + 1, panelY + 33, panelX + panelWidth - 1, panelY + 35, OverlayTheme.ACCENT_DARK);
        ctx.text(this.font, this.title, panelX + 14, panelY + 13, OverlayTheme.TEXT_PRIMARY);

        int footerTop = panelY + panelHeight - 36;
        ctx.fill(panelX + 1, footerTop, panelX + panelWidth - 1, panelY + panelHeight - 1, OverlayTheme.HEADER_BG);
        OverlayTheme.drawDivider(ctx, panelX + 1, footerTop, panelWidth - 2);

        if (hueBarTexture == null) buildHueBarTexture();
        if (Float.isNaN(lastSvHue) || lastSvHue != hue) {
            buildSvTexture();
        }

        ctx.text(this.font, Component.translatable("tt.color_picker.hue"), hueX, hueY - 12,
                OverlayTheme.TEXT_MUTED, false);
        ctx.fill(hueX - 2, hueY - 2, hueX + hueW + 2, hueY + hueH + 2, OverlayTheme.CARD_EDGE);
        ctx.blit(RenderPipelines.GUI_TEXTURED, HUE_BAR_ID, hueX, hueY, 0f, 0f, hueW, hueH, hueW, hueH);
        int selY = (int) (hueY + (hue / 360f) * (hueH - 1));
        ctx.fill(hueX - 3, selY - 2, hueX + hueW + 3, selY + 2, 0xFF000000);
        ctx.fill(hueX - 2, selY - 1, hueX + hueW + 2, selY + 1, 0xFFFFFFFF);

        ctx.text(this.font, Component.translatable("tt.color_picker.saturation"), svX, svY - 12,
                OverlayTheme.TEXT_MUTED, false);
        ctx.fill(svX - 2, svY - 2, svX + svW + 2, svY + svH + 2, OverlayTheme.CARD_EDGE);
        ctx.blit(RenderPipelines.GUI_TEXTURED, SV_ID, svX, svY, 0f, 0f, svW, svH, svW, svH);
        int sx = (int) (svX + sat * (svW - 1));
        int sy = (int) (svY + (1f - val) * (svH - 1));
        ctx.fill(sx - 5, sy - 2, sx + 6, sy + 2, 0xAA000000);
        ctx.fill(sx - 2, sy - 5, sx + 2, sy + 6, 0xAA000000);
        ctx.fill(sx - 4, sy - 1, sx + 5, sy + 1, 0xFFFFFFFF);
        ctx.fill(sx - 1, sy - 4, sx + 1, sy + 5, 0xFFFFFFFF);

        int rgb = hsvToRgb(hue, sat, val);
        int cx = svX + svW + 16;
        int rightW = Math.max(82, panelX + panelWidth - 16 - cx);
        ctx.text(this.font, Component.translatable("tt.color_picker.preview"), cx, svY - 12,
                OverlayTheme.TEXT_MUTED, false);

        int halfW = rightW / 2;
        ctx.fill(cx - 2, svY - 2, cx + rightW + 2, svY + 38, OverlayTheme.CARD_EDGE);
        ctx.fill(cx, svY, cx + halfW, svY + 36, 0xFF000000 | (originalRgb & 0xFFFFFF));
        ctx.fill(cx + halfW, svY, cx + rightW, svY + 36, 0xFF000000 | (rgb & 0xFFFFFF));
        ctx.text(this.font, Component.translatable("tt.color_picker.old"), cx, svY + 41, OverlayTheme.TEXT_MUTED, false);
        Component newLabel = Component.translatable("tt.color_picker.new");
        ctx.text(this.font, newLabel, cx + rightW - this.font.width(newLabel), svY + 41,
                OverlayTheme.TEXT_SECONDARY, false);

        ctx.text(this.font, Component.translatable("tt.color_picker.hex"), cx, svY + 57, OverlayTheme.TEXT_MUTED, false);
        if (hexField != null) {
            boolean valid = parseHexStrict(hexField.getValue()) != null;
            int border = !valid ? OverlayTheme.TEXT_DANGER : hexField.isFocused() ? OverlayTheme.ACCENT : OverlayTheme.CARD_EDGE;
            OverlayTheme.drawPanel(ctx, hexField.getX() - 3, hexField.getY() - 2,
                    hexField.getWidth() + 6, hexField.getHeight() + 4, OverlayTheme.CONTROL_BG, border);
        }

        ctx.text(this.font, Component.translatable("tt.color_picker.swatches"),
                swatchStartX, swatchY - 11, OverlayTheme.TEXT_MUTED, false);
        for (int i = 0; i < QUICK_SWATCHES.length; i++) {
            int sxPos = swatchStartX + i * (SWATCH_SIZE + SWATCH_GAP);
            if (sxPos + SWATCH_SIZE > panelX + panelWidth - 10) break;
            boolean hovered = inside(mouseX, mouseY, sxPos - 1, swatchY - 1, SWATCH_SIZE + 2, SWATCH_SIZE + 2);
            int border = hovered ? 0xFFFFFFFF : OverlayTheme.CARD_EDGE;
            ctx.fill(sxPos - 1, swatchY - 1, sxPos + SWATCH_SIZE + 1, swatchY + SWATCH_SIZE + 1, border);
            ctx.fill(sxPos, swatchY, sxPos + SWATCH_SIZE, swatchY + SWATCH_SIZE, 0xFF000000 | QUICK_SWATCHES[i]);
        }

        super.extractRenderState(ctx, mouseX, mouseY, delta);
        OverlayTheme.drawActionButton(ctx, this.font, cancelButton, false, false);
        OverlayTheme.drawActionButton(ctx, this.font, applyButton, true, false);
    }

    @Override
    public void removed() {
        super.removed();
        if (hueBarTexture != null) {
            Minecraft.getInstance().getTextureManager().release(HUE_BAR_ID);
            hueBarTexture.close();
            hueBarTexture = null;
        }
        if (svTexture != null) {
            Minecraft.getInstance().getTextureManager().release(SV_ID);
            svTexture.close();
            svTexture = null;
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent click, boolean consumed) {
        return handleMouseClicked(click.x(), click.y(), click.button()) || super.mouseClicked(click, consumed);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent click, double dx, double dy) {
        return handleMouseDragged(click.x(), click.y(), click.button(), dx, dy) || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent click) {
        handleMouseReleased(click.x(), click.y(), click.button());
        return super.mouseReleased(click);
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        int mx = (int) mouseX;
        int my = (int) mouseY;
        if (inside(mx, my, hueX - 2, hueY - 2, hueW + 4, hueH + 4)) {
            draggingHue = true;
            updateHue(my);
            return true;
        }
        if (inside(mx, my, svX - 2, svY - 2, svW + 4, svH + 4)) {
            draggingSV = true;
            updateSV(mx, my);
            return true;
        }
        for (int i = 0; i < QUICK_SWATCHES.length; i++) {
            int sxPos = swatchStartX + i * (SWATCH_SIZE + SWATCH_GAP);
            if (sxPos + SWATCH_SIZE > panelX + panelWidth - 10) break;
            if (inside(mx, my, sxPos - 1, swatchY - 1, SWATCH_SIZE + 2, SWATCH_SIZE + 2)) {
                float[] hsv = rgbToHsv(QUICK_SWATCHES[i]);
                hue = hsv[0];
                sat = hsv[1];
                val = hsv[2];
                syncHexFieldFromHsv();
                return true;
            }
        }
        return false;
    }

    public boolean handleMouseReleased(double mouseX, double mouseY, int button) {
        draggingHue = false;
        draggingSV = false;
        return true;
    }

    public boolean handleMouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (draggingHue) {
            updateHue((int) mouseY);
            return true;
        }
        if (draggingSV) {
            updateSV((int) mouseX, (int) mouseY);
            return true;
        }
        return false;
    }

    private void updateHue(int y) {
        y = Math.max(hueY, Math.min(hueY + hueH - 1, y));
        hue = Math.max(0f, Math.min(360f, (y - hueY) / (float) (hueH - 1) * 360f));
        syncHexFieldFromHsv();
    }

    private void updateSV(int x, int y) {
        x = Math.max(svX, Math.min(svX + svW - 1, x));
        y = Math.max(svY, Math.min(svY + svH - 1, y));
        sat = (x - svX) / (float) (svW - 1);
        val = 1f - (y - svY) / (float) (svH - 1);
        syncHexFieldFromHsv();
    }

    private void syncHexFieldFromHsv() {
        if (hexField == null) return;
        updatingHexField = true;
        try {
            hexField.setValue(toHex(hsvToRgb(hue, sat, val)));
        } finally {
            updatingHexField = false;
        }
    }

    private boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int parseHexSafe(String hex) {
        Integer parsed = parseHexStrict(hex);
        return parsed == null ? 0xFFFFFF : parsed;
    }

    private static Integer parseHexStrict(String hex) {
        if (hex == null) return null;
        String s = hex.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return null;
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String toHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    private static int hsvToRgb(float h, float s, float v) {
        float c = v * s;
        float hh = (h / 60f) % 6f;
        float x = c * (1f - Math.abs((hh % 2f) - 1f));
        float r1 = 0, g1 = 0, b1 = 0;
        if      (hh < 1) { r1 = c; g1 = x; }
        else if (hh < 2) { r1 = x; g1 = c; }
        else if (hh < 3) { g1 = c; b1 = x; }
        else if (hh < 4) { g1 = x; b1 = c; }
        else if (hh < 5) { r1 = x; b1 = c; }
        else             { r1 = c; b1 = x; }
        float m = v - c;
        int r = Math.round((r1 + m) * 255f);
        int g = Math.round((g1 + m) * 255f);
        int b = Math.round((b1 + m) * 255f);
        return (r << 16) | (g << 8) | b;
    }

    private static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h;
        if      (d == 0)   h = 0;
        else if (max == r) h = 60f * (((g - b) / d) % 6f);
        else if (max == g) h = 60f * (((b - r) / d) + 2f);
        else               h = 60f * (((r - g) / d) + 4f);
        if (h < 0) h += 360f;
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }
}
