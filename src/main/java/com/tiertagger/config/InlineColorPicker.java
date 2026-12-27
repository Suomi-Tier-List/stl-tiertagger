package com.tiertagger.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public final class InlineColorPicker {
    public static final int POPOVER_WIDTH = 198;
    public static final int POPOVER_HEIGHT = 152;

    private static final int HEADER_HEIGHT = 28;
    private static final int SV_SIZE = 104;
    private static final int HUE_WIDTH = 14;
    private static final int HUE_HEIGHT = 104;
    private static final int SWATCH_WIDTH = 38;
    private static final int SWATCH_HALF_HEIGHT = 48;
    private static final int DONE_WIDTH = 46;
    private static final int DONE_HEIGHT = 20;

    private static final Identifier HUE_BAR_ID = Identifier.fromNamespaceAndPath("tiertagger", "inline_picker_hue");
    private static final Identifier SV_BOX_ID = Identifier.fromNamespaceAndPath("tiertagger", "inline_picker_sv");

    private boolean open;
    private String targetCode;
    private String initialHex;
    private int initialRgb;
    private int popX;
    private int popY;

    private float hue;
    private float sat;
    private float val;
    private float openProgress;
    private boolean draggingHue;
    private boolean draggingSv;
    private Consumer<String> onLiveChange;

    private DynamicTexture hueTexture;
    private DynamicTexture svTexture;
    private float lastSvHue = Float.NaN;

    public void open(String code, String hex, int anchorX, int anchorY,
                     int clampLeft, int clampTop, int clampRight, int clampBottom,
                     Consumer<String> onLiveChange) {
        this.targetCode = code;
        this.initialRgb = parseHexSafe(hex);
        this.initialHex = toHex(this.initialRgb);
        float[] hsv = rgbToHsv(this.initialRgb);
        this.hue = hsv[0];
        this.sat = hsv[1];
        this.val = hsv[2];
        this.onLiveChange = onLiveChange;
        this.draggingHue = false;
        this.draggingSv = false;
        this.openProgress = 0.0f;

        int maxX = Math.max(clampLeft, clampRight - POPOVER_WIDTH);
        int maxY = Math.max(clampTop, clampBottom - POPOVER_HEIGHT);
        this.popX = Mth.clamp(anchorX, clampLeft, maxX);
        this.popY = Mth.clamp(anchorY, clampTop, maxY);
        this.open = true;
    }

    public void close() {
        this.open = false;
        this.openProgress = 0.0f;
        this.draggingHue = false;
        this.draggingSv = false;
        this.targetCode = null;
        this.onLiveChange = null;
    }

    public boolean isOpen() {
        return open;
    }

    public String getTargetCode() {
        return open ? targetCode : null;
    }

    public void releaseTextures() {
        Minecraft client = Minecraft.getInstance();
        if (hueTexture != null) {
            if (client != null) {
                client.getTextureManager().release(HUE_BAR_ID);
            }
            hueTexture.close();
            hueTexture = null;
        }
        if (svTexture != null) {
            if (client != null) {
                client.getTextureManager().release(SV_BOX_ID);
            }
            svTexture.close();
            svTexture = null;
        }
        lastSvHue = Float.NaN;
    }

    public void renderBackdropScrim(GuiGraphicsExtractor ctx, int leftX, int leftY, int leftW, int leftH) {
        if (!open) {
            return;
        }
        float eased = UiMotion.easeOutCubic(openProgress);
        StudioTheme.drawRoundedRect(ctx, leftX, leftY, leftW, leftH, 3,
                UiMotion.scaleAlpha(0x7006080C, eased));
    }

    public void render(GuiGraphicsExtractor ctx, Font font, int mouseX, int mouseY, float dt) {
        if (!open) {
            return;
        }
        ensureTextures();
        openProgress = Math.min(1.0f, openProgress + dt * 7.0f);
        float eased = UiMotion.easeOutCubic(openProgress);
        int yOffset = Math.round((1.0f - eased) * 5.0f);
        int drawY = popY + yOffset;

        // Multi-layer 3D shadow + elevated surface + top specular highlight
        StudioTheme.drawElevatedShadow(ctx, popX, drawY, POPOVER_WIDTH, POPOVER_HEIGHT, 4, 3);
        StudioTheme.drawRoundedPanel(ctx, popX, drawY, POPOVER_WIDTH, POPOVER_HEIGHT, 4,
                StudioTheme.SHELL_BG, StudioTheme.HAIRLINE_STRONG);
        StudioTheme.drawSurfaceSheen(ctx, popX, drawY, POPOVER_WIDTH, POPOVER_HEIGHT, 16);

        // Header bar
        int rgb = hsvToRgb(hue, sat, val);
        String liveHex = toHex(rgb);
        String label = shortCodeLabel(targetCode);
        ctx.text(font, label, popX + 10, drawY + 10, StudioTheme.TEXT_PRIMARY, false);
        ctx.text(font, liveHex, popX + 14 + font.width(label), drawY + 10, StudioTheme.TEXT_MUTED, false);

        int doneX = doneX();
        int doneY = drawY + 4;
        boolean doneHover = inside(mouseX, mouseY, doneX, doneY, DONE_WIDTH, DONE_HEIGHT);
        if (doneHover) {
            ctx.requestCursor(CursorTypes.POINTING_HAND);
        }
        StudioTheme.drawPill(ctx, doneX, doneY, DONE_WIDTH, DONE_HEIGHT,
                doneHover ? StudioTheme.ACCENT_HOVER : StudioTheme.ACCENT,
                doneHover ? StudioTheme.ACCENT_HOVER : StudioTheme.ACCENT_BORDER);
        StudioTheme.drawSurfaceSheen(ctx, doneX, doneY, DONE_WIDTH, DONE_HEIGHT, 24);
        ctx.centeredText(font, I18n.get("tt.color_picker.done"),
                doneX + DONE_WIDTH / 2, doneY + (DONE_HEIGHT - font.lineHeight) / 2 + 1, 0xFFFFFFFF);

        StudioTheme.drawHairlineH(ctx, popX + 8, drawY + HEADER_HEIGHT, POPOVER_WIDTH - 16, StudioTheme.HAIRLINE);

        // SV square
        int sx = svX();
        int sy = drawY + 36;
        StudioTheme.drawRoundedPanel(ctx, sx - 1, sy - 1, SV_SIZE + 2, SV_SIZE + 2, 2,
                StudioTheme.STAGE_BG, StudioTheme.HAIRLINE_STRONG);
        ctx.blit(RenderPipelines.GUI_TEXTURED, SV_BOX_ID, sx, sy, 0f, 0f, SV_SIZE, SV_SIZE, SV_SIZE, SV_SIZE);
        int cursorX = sx + Math.round(sat * (SV_SIZE - 1));
        int cursorY = sy + Math.round((1f - val) * (SV_SIZE - 1));
        StudioTheme.drawRoundedOutline(ctx, cursorX - 3, cursorY - 3, 7, 7, 2, 0xCC000000);
        StudioTheme.drawRoundedOutline(ctx, cursorX - 2, cursorY - 2, 5, 5, 1, 0xFFFFFFFF);
        if (inside(mouseX, mouseY, sx, sy, SV_SIZE, SV_SIZE)) {
            ctx.requestCursor(CursorTypes.POINTING_HAND);
        }

        // Hue bar
        int hx = hueX();
        int hy = drawY + 36;
        StudioTheme.drawRoundedPanel(ctx, hx - 1, hy - 1, HUE_WIDTH + 2, HUE_HEIGHT + 2, 2,
                StudioTheme.STAGE_BG, StudioTheme.HAIRLINE_STRONG);
        ctx.blit(RenderPipelines.GUI_TEXTURED, HUE_BAR_ID, hx, hy, 0f, 0f, HUE_WIDTH, HUE_HEIGHT, HUE_WIDTH, HUE_HEIGHT);
        int hueMarkerY = hy + Math.round((hue / 360f) * (HUE_HEIGHT - 1));
        ctx.fill(hx - 2, hueMarkerY - 1, hx + HUE_WIDTH + 2, hueMarkerY + 2, 0xCC000000);
        ctx.fill(hx - 2, hueMarkerY, hx + HUE_WIDTH + 2, hueMarkerY + 1, 0xFFFFFFFF);
        if (inside(mouseX, mouseY, hx, hy, HUE_WIDTH, HUE_HEIGHT)) {
            ctx.requestCursor(CursorTypes.POINTING_HAND);
        }

        // New / Old split swatches (clicking Old restores initialHex)
        int swX = swatchX();
        int newY = drawY + 36;
        int oldY = newY + SWATCH_HALF_HEIGHT + 6;
        StudioTheme.drawRoundedPanel(ctx, swX - 1, newY - 1, SWATCH_WIDTH + 2, SWATCH_HALF_HEIGHT + 2, 3,
                0xFF000000 | (rgb & 0xFFFFFF), StudioTheme.HAIRLINE_STRONG);

        boolean oldHover = inside(mouseX, mouseY, swX, oldY, SWATCH_WIDTH, SWATCH_HALF_HEIGHT);
        if (oldHover) {
            ctx.requestCursor(CursorTypes.POINTING_HAND);
        }
        StudioTheme.drawRoundedPanel(ctx, swX - 1, oldY - 1, SWATCH_WIDTH + 2, SWATCH_HALF_HEIGHT + 2, 3,
                0xFF000000 | (initialRgb & 0xFFFFFF), oldHover ? StudioTheme.TEXT_PRIMARY : StudioTheme.HAIRLINE);
        int labelColor = luminance(initialRgb) > 0.55f ? 0xFF101216 : 0xFFF3F5F8;
        StudioTheme.drawResetIcon(ctx, swX + SWATCH_WIDTH / 2, oldY + SWATCH_HALF_HEIGHT / 2, labelColor);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!open) {
            return false;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        if (!inside(mouseX, mouseY, popX, popY, POPOVER_WIDTH, POPOVER_HEIGHT)) {
            close();
            return true;
        }
        if (inside(mouseX, mouseY, doneX(), popY + 4, DONE_WIDTH, DONE_HEIGHT)) {
            close();
            return true;
        }
        if (inside(mouseX, mouseY, svX(), svY(), SV_SIZE, SV_SIZE)) {
            draggingSv = true;
            updateSv(mouseX, mouseY);
            return true;
        }
        if (inside(mouseX, mouseY, hueX(), hueY(), HUE_WIDTH, HUE_HEIGHT)) {
            draggingHue = true;
            updateHue(mouseY);
            return true;
        }
        if (inside(mouseX, mouseY, swatchX(), swatchOldY(), SWATCH_WIDTH, SWATCH_HALF_HEIGHT)) {
            float[] hsv = rgbToHsv(initialRgb);
            this.hue = hsv[0];
            this.sat = hsv[1];
            this.val = hsv[2];
            emitChange();
            return true;
        }
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (!open) {
            return false;
        }
        if (draggingHue) {
            updateHue(mouseY);
            return true;
        }
        if (draggingSv) {
            updateSv(mouseX, mouseY);
            return true;
        }
        return inside(mouseX, mouseY, popX, popY, POPOVER_WIDTH, POPOVER_HEIGHT);
    }

    public void mouseReleased() {
        draggingHue = false;
        draggingSv = false;
    }

    public boolean keyPressed(int keyCode) {
        if (!open) {
            return false;
        }
        if (keyCode == InputConstants.KEY_ESCAPE
                || keyCode == InputConstants.KEY_RETURN
                || keyCode == InputConstants.KEY_NUMPADENTER) {
            close();
            return true;
        }
        return false;
    }

    private void updateHue(double mouseY) {
        float t = (float) ((mouseY - hueY()) / (double) (HUE_HEIGHT - 1));
        hue = Mth.clamp(t * 360f, 0f, 360f);
        emitChange();
    }

    private void updateSv(double mouseX, double mouseY) {
        sat = Mth.clamp((float) ((mouseX - svX()) / (double) (SV_SIZE - 1)), 0f, 1f);
        val = Mth.clamp(1f - (float) ((mouseY - svY()) / (double) (SV_SIZE - 1)), 0f, 1f);
        emitChange();
    }

    private void emitChange() {
        if (onLiveChange != null) {
            onLiveChange.accept(toHex(hsvToRgb(hue, sat, val)));
        }
    }

    private void ensureTextures() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        if (hueTexture == null) {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, HUE_WIDTH, HUE_HEIGHT, false);
            for (int y = 0; y < HUE_HEIGHT; y++) {
                float h = 360f * y / (HUE_HEIGHT - 1);
                int argb = 0xFF000000 | (hsvToRgb(h, 1f, 1f) & 0xFFFFFF);
                for (int x = 0; x < HUE_WIDTH; x++) {
                    img.setPixel(x, y, argb);
                }
            }
            hueTexture = new DynamicTexture(() -> "tiertagger_inline_picker_hue", img);
            client.getTextureManager().register(HUE_BAR_ID, hueTexture);
        }
        if (svTexture == null) {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, SV_SIZE, SV_SIZE, false);
            fillSvImage(img);
            svTexture = new DynamicTexture(() -> "tiertagger_inline_picker_sv", img);
            client.getTextureManager().register(SV_BOX_ID, svTexture);
            lastSvHue = hue;
        } else if (Float.isNaN(lastSvHue) || Math.abs(lastSvHue - hue) > 0.05f) {
            NativeImage img = svTexture.getPixels();
            if (img != null) {
                fillSvImage(img);
                svTexture.upload();
            }
            lastSvHue = hue;
        }
    }

    private void fillSvImage(NativeImage img) {
        for (int y = 0; y < SV_SIZE; y++) {
            float v = 1f - (float) y / (SV_SIZE - 1);
            for (int x = 0; x < SV_SIZE; x++) {
                float s = (float) x / (SV_SIZE - 1);
                int argb = 0xFF000000 | (hsvToRgb(hue, s, v) & 0xFFFFFF);
                img.setPixel(x, y, argb);
            }
        }
    }

    private int doneX() { return popX + POPOVER_WIDTH - DONE_WIDTH - 8; }
    private int svX() { return popX + 10; }
    private int svY() { return popY + 36; }
    private int hueX() { return popX + 122; }
    private int hueY() { return popY + 36; }
    private int swatchX() { return popX + 146; }
    private int swatchOldY() { return popY + 36 + SWATCH_HALF_HEIGHT + 6; }

    private static String shortCodeLabel(String code) {
        if ("SEPARATOR_STATIC".equals(code)) {
            return I18n.get("tt.colors.separator");
        }
        if ("PEAK_INDICATOR".equals(code)) {
            return I18n.get("tt.colors.peak");
        }
        return code != null ? code : "";
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float luminance(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        return 0.2126f * r + 0.7152f * g + 0.0722f * b;
    }

    private static int parseHexSafe(String hex) {
        if (hex == null) {
            return 0xFFFFFF;
        }
        String s = hex.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() != 6) {
            return 0xFFFFFF;
        }
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException ignored) {
            return 0xFFFFFF;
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
        if (h < 0) {
            h += 360f;
        }
        return new float[]{h, max == 0 ? 0 : d / max, max};
    }
}
