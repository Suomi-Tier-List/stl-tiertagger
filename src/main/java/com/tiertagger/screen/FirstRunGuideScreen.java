package com.tiertagger.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.config.TierColorPreset;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

public final class FirstRunGuideScreen extends Screen {
    private static final int CARD_HEIGHT = 64;
    private static final int CARD_GAP = 6;
    private static final int HEADER_HEIGHT = 46;
    private static final int FOOTER_HEIGHT = 38;
    private static final int GRID_CARD_HEIGHT = 96;
    private static final String[] HT_CODES = {"HT1", "HT2", "HT3", "HT4", "HT5"};
    private static final String[] LT_CODES = {"LT1", "LT2", "LT3", "LT4", "LT5"};
    private static final String[] PREVIEW_KITS = {
            "Sword", "Axe", "Crystal", "NethPot", "Mace",
            "UHC", "DiaPot", "SMP", "Spear", "Sword"
    };
    private static final Identifier KIT_ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");
    private static final int PREVIEW_ICON_SLOT_WIDTH = 12;

    private final Screen parent;
    private final Map<Button, Float> buttonHover = new IdentityHashMap<>();
    private final float[] presetHover = new float[TierColorPreset.values().length];
    private Step step = Step.INTRODUCTION;
    private TierColorPreset selected;
    private Button primaryButton;
    private Button secondaryButton;
    private int scroll;
    private boolean saveFailed;
    private boolean keyboardNavigation;
    private long lastFrameNanos;
    private float openProgress;

    public FirstRunGuideScreen(Screen parent) {
        super(Component.translatable("tt.first_run.title"));
        this.parent = parent;
    }

    private enum Step {
        INTRODUCTION,
        COLORS
    }

    @Override
    protected void init() {
        clearWidgets();
        buttonHover.clear();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = System.nanoTime();
        }
        int x = panelX();
        int w = panelWidth();
        int footerTop = cardsBottom();
        int btnY = footerTop + (FOOTER_HEIGHT - 20) / 2;
        int btnW = Math.min(110, (w - 36) / 2);

        if (step == Step.INTRODUCTION) {
            secondaryButton = addStyledButton(Component.translatable("tt.first_run.later"), ignored -> onClose(),
                    x + 12, btnY, btnW, 20);
            primaryButton = addStyledButton(Component.translatable("tt.first_run.next"), ignored -> showColors(),
                    x + w - 12 - btnW, btnY, btnW, 20);
        } else {
            secondaryButton = addStyledButton(Component.translatable("tt.first_run.back"), ignored -> showIntroduction(),
                    x + 12, btnY, btnW, 20);
            primaryButton = addStyledButton(Component.translatable("tt.first_run.done"), ignored -> finish(),
                    x + w - 12 - btnW, btnY, btnW, 20);
            primaryButton.active = selected != null;
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private Button addStyledButton(Component label, Button.OnPress onPress, int x, int y, int w, int h) {
        Button btn = Button.builder(label, onPress).bounds(x, y, w, h).build();
        btn.setAlpha(0.0F);
        return addRenderableWidget(btn);
    }

    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - panelHeight()) / 2; }
    private int panelWidth() { return Math.min(width - 16, 520); }
    private int panelHeight() { return Math.min(height - 16, 320); }
    private int bodyTop() { return panelY() + HEADER_HEIGHT; }
    private int cardsTop() { return bodyTop() + 44; }
    private int cardsBottom() { return panelY() + panelHeight() - FOOTER_HEIGHT; }
    private boolean horizontalCards() {
        return panelWidth() >= 300 && cardsBottom() - cardsTop() >= GRID_CARD_HEIGHT + 8;
    }
    private int maxScroll() {
        if (horizontalCards()) return 0;
        return Math.max(0, TierColorPreset.values().length * (CARD_HEIGHT + CARD_GAP) - CARD_GAP
                - (cardsBottom() - cardsTop()));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // StudioTheme scrim replaces vanilla background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        openProgress = Math.min(1.0f, openProgress + dt / 0.18f);
        float easedOpen = UiMotion.easeOutCubic(openProgress);

        StudioTheme.drawScrim(graphics, width, height);

        int x = panelX();
        int y = panelY();
        int w = panelWidth();
        int h = panelHeight();
        int footerTop = cardsBottom();

        StudioTheme.drawElevatedShadow(graphics, x, y, w, h, 4, 3);
        StudioTheme.drawRoundedPanel(graphics, x, y, w, h, 4,
                UiMotion.scaleAlpha(StudioTheme.SHELL_BG, Math.max(0.85f, easedOpen)),
                StudioTheme.SHELL_BORDER);
        StudioTheme.drawTopRoundedRect(graphics, x + 1, y + 1, w - 2, HEADER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(StudioTheme.HEADER_BG, easedOpen));
        StudioTheme.drawHairlineH(graphics, x + 4, y + 1, w - 8,
                UiMotion.scaleAlpha(StudioTheme.SHELL_HIGHLIGHT, easedOpen));
        StudioTheme.drawHairlineH(graphics, x + 1, y + HEADER_HEIGHT, w - 2, StudioTheme.HAIRLINE);

        StudioTheme.drawBottomRoundedRect(graphics, x + 1, footerTop + 1, w - 2, FOOTER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(StudioTheme.FOOTER_BG, easedOpen));
        StudioTheme.drawHairlineH(graphics, x + 1, footerTop, w - 2, StudioTheme.HAIRLINE);

        // Header brand + step indicator
        int logoX = x + 12;
        int logoY = y + (HEADER_HEIGHT - 22) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEXTURE,
                logoX, logoY, 0f, 0f, 22, 22, 256, 256, 256, 256);
        int titleX = logoX + 30;
        graphics.text(font, Component.translatable("tt.first_run.title"), titleX, y + 10,
                StudioTheme.TEXT_PRIMARY, false);
        graphics.text(font, Component.translatable(step == Step.INTRODUCTION
                ? "tt.first_run.intro_heading" : "tt.first_run.color_title"),
                titleX, y + 23, StudioTheme.TEXT_MUTED, false);

        int stepNum = step == Step.INTRODUCTION ? 1 : 2;
        String stepText = I18n.get("tt.first_run.step", stepNum, 2);
        int pillW = font.width(stepText) + 26;
        int pillH = 18;
        int pillX = x + w - 12 - pillW;
        int pillY = y + (HEADER_HEIGHT - pillH) / 2;
        StudioTheme.drawPill(graphics, pillX, pillY, pillW, pillH, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        graphics.text(font, stepText, pillX + 8, pillY + (pillH - font.lineHeight) / 2 + 1,
                StudioTheme.TEXT_SECONDARY, false);
        int dotY = pillY + pillH / 2 - 2;
        graphics.fill(pillX + pillW - 14, dotY, pillX + pillW - 10, dotY + 4,
                stepNum == 1 ? StudioTheme.ACCENT : StudioTheme.HAIRLINE_STRONG);
        graphics.fill(pillX + pillW - 8, dotY, pillX + pillW - 4, dotY + 4,
                stepNum == 2 ? StudioTheme.ACCENT : StudioTheme.HAIRLINE_STRONG);

        if (step == Step.INTRODUCTION) {
            drawIntroduction(graphics, x, y, w);
            graphics.centeredText(font, Component.translatable("tt.first_run.community"), width / 2,
                    footerTop - 15, StudioTheme.TEXT_MUTED);
        } else {
            drawColorPicker(graphics, x, y, w, mouseX, mouseY, dt);
            if (saveFailed) {
                graphics.centeredText(font, Component.translatable("tt.first_run.save_failed"), width / 2,
                        footerTop - 15, StudioTheme.TEXT_DANGER);
            }
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        drawThemedFooterButton(graphics, secondaryButton, false, dt);
        drawThemedFooterButton(graphics, primaryButton, true, dt);
    }

    private void drawThemedFooterButton(GuiGraphicsExtractor graphics, Button btn, boolean primary, float dt) {
        if (btn == null) {
            return;
        }
        boolean hovered = btn.isHovered() && btn.active;
        float hover = UiMotion.damp(buttonHover.getOrDefault(btn, 0.0f), hovered ? 1.0f : 0.0f, 18.0f, dt);
        buttonHover.put(btn, hover);
        StudioTheme.drawStudioButton(graphics, font, btn, primary, false, hover, keyboardNavigation);
    }

    private void drawIntroduction(GuiGraphicsExtractor graphics, int x, int y, int w) {
        int top = bodyTop() + 10;
        int avail = cardsBottom() - 20 - top;
        if (panelHeight() < 270 || avail < 140) {
            int lineY = top + 2;
            for (String key : new String[]{"tt.first_run.guide_3", "tt.first_run.guide_4",
                    "tt.first_run.guide_5", "tt.first_run.guide_1", "tt.first_run.guide_2"}) {
                graphics.centeredText(font, Component.translatable(key), width / 2, lineY, StudioTheme.TEXT_SECONDARY);
                lineY += 13;
            }
            return;
        }

        int cardX = x + 14;
        int cardW = w - 28;
        int gap = 7;
        int card1H = 48;
        int card2H = 38;
        int card3H = 48;

        drawFeatureCard(graphics, cardX, top, cardW, card1H,
                "tt.first_run.feature_settings", "tt.first_run.feature_settings_1", "tt.first_run.feature_settings_2");
        drawFeatureCard(graphics, cardX, top + card1H + gap, cardW, card2H,
                "tt.first_run.feature_lookup", "tt.first_run.feature_lookup_1", null);
        drawFeatureCard(graphics, cardX, top + card1H + gap + card2H + gap, cardW, card3H,
                "tt.first_run.feature_tiers", "tt.first_run.feature_tiers_1", "tt.first_run.feature_tiers_2");
    }

    private void drawFeatureCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h,
                                 String titleKey, String lineOneKey, String lineTwoKey) {
        StudioTheme.drawSectionCard(graphics, x, y, w, h);
        graphics.fill(x + 1, y + 6, x + 3, y + h - 6, StudioTheme.ACCENT);
        int textX = x + 12;
        int maxW = Math.max(40, w - 22);
        graphics.text(font, Component.translatable(titleKey), textX, y + 7, StudioTheme.ACCENT_HOVER, false);

        var line1 = font.split(Component.translatable(lineOneKey), maxW);
        if (!line1.isEmpty()) {
            graphics.text(font, line1.get(0), textX, y + 20, StudioTheme.TEXT_PRIMARY, false);
        }
        if (lineTwoKey != null) {
            var line2 = font.split(Component.translatable(lineTwoKey), maxW);
            if (!line2.isEmpty()) {
                graphics.text(font, line2.get(0), textX, y + 32, StudioTheme.TEXT_MUTED, false);
            }
        }
    }

    private void drawColorPicker(GuiGraphicsExtractor graphics, int x, int y, int w,
                                 int mouseX, int mouseY, float dt) {
        int top = bodyTop() + 10;
        graphics.centeredText(font, Component.translatable("tt.first_run.choose"), width / 2, top,
                StudioTheme.TEXT_PRIMARY);
        graphics.centeredText(font, Component.translatable("tt.first_run.color_hint"), width / 2, top + 13,
                StudioTheme.TEXT_MUTED);

        graphics.enableScissor(x + 6, cardsTop(), x + w - 6, cardsBottom() - 4);
        TierColorPreset[] presets = TierColorPreset.values();
        if (horizontalCards()) {
            int cardWidth = (w - 36) / 3;
            int startX = x + (w - (cardWidth * 3 + CARD_GAP * 2)) / 2;
            int cardY = cardsTop() + Math.max(2, (cardsBottom() - cardsTop() - GRID_CARD_HEIGHT) / 2 - 4);
            for (int i = 0; i < presets.length; i++) {
                drawGridPreset(graphics, presets[i], i, startX + i * (cardWidth + CARD_GAP), cardY, cardWidth,
                        mouseX, mouseY, dt);
            }
        } else {
            for (int i = 0; i < presets.length; i++) {
                int cardY = cardsTop() + i * (CARD_HEIGHT + CARD_GAP) - scroll;
                if (cardY + CARD_HEIGHT > cardsTop() && cardY < cardsBottom()) {
                    drawPreset(graphics, presets[i], i, x + 12, cardY, w - 24, mouseX, mouseY, dt);
                }
            }
        }
        graphics.disableScissor();
    }

    private void drawPreset(GuiGraphicsExtractor graphics, TierColorPreset preset, int index,
                            int x, int y, int w, int mouseX, int mouseY, float dt) {
        boolean active = preset == selected;
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + CARD_HEIGHT
                && mouseY >= cardsTop() && mouseY < cardsBottom();
        if (hover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        presetHover[index] = UiMotion.damp(presetHover[index], hover ? 1.0f : 0.0f, 16.0f, dt);
        float hAmt = presetHover[index];

        int fill = active
                ? UiMotion.lerpColor(StudioTheme.ACCENT_SURFACE, 0xFF351B21, hAmt)
                : UiMotion.lerpColor(StudioTheme.CARD_BG, StudioTheme.SURFACE_HOVER, hAmt);
        int border = active
                ? StudioTheme.ACCENT_BORDER
                : UiMotion.lerpColor(StudioTheme.CARD_BORDER, StudioTheme.HAIRLINE_STRONG, hAmt);
        StudioTheme.drawRoundedPanel(graphics, x, y, w, CARD_HEIGHT, 4, fill, border);
        if (hAmt > 0.05f) {
            StudioTheme.drawSurfaceSheen(graphics, x, y, w, CARD_HEIGHT, Math.round(hAmt * 14));
        }

        graphics.text(font, preset.label(), x + 9, y + 7, StudioTheme.TEXT_PRIMARY, false);
        if (active) {
            StudioTheme.drawCheckIcon(graphics, x + w - 12, y + 10, StudioTheme.TEXT_SUCCESS);
        }
        drawColorRow(graphics, preset, HT_CODES, x + 9, y + 24, w - 18);
        drawColorRow(graphics, preset, LT_CODES, x + 9, y + 43, w - 18);
    }

    private void drawGridPreset(GuiGraphicsExtractor graphics, TierColorPreset preset, int index,
                                int x, int y, int w, int mouseX, int mouseY, float dt) {
        boolean active = preset == selected;
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + GRID_CARD_HEIGHT
                && mouseY >= cardsTop() && mouseY < cardsBottom();
        if (hover) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }
        presetHover[index] = UiMotion.damp(presetHover[index], hover ? 1.0f : 0.0f, 16.0f, dt);
        float hAmt = presetHover[index];

        int fill = active
                ? UiMotion.lerpColor(StudioTheme.ACCENT_SURFACE, 0xFF351B21, hAmt)
                : UiMotion.lerpColor(StudioTheme.CARD_BG, StudioTheme.SURFACE_HOVER, hAmt);
        int border = active
                ? StudioTheme.ACCENT_BORDER
                : UiMotion.lerpColor(StudioTheme.CARD_BORDER, StudioTheme.HAIRLINE_STRONG, hAmt);
        StudioTheme.drawRoundedPanel(graphics, x, y, w, GRID_CARD_HEIGHT, 4, fill, border);
        if (hAmt > 0.05f) {
            StudioTheme.drawSurfaceSheen(graphics, x, y, w, GRID_CARD_HEIGHT, Math.round(hAmt * 14));
        }

        graphics.text(font, preset.label(), x + 8, y + 8, StudioTheme.TEXT_PRIMARY, false);
        if (active) {
            StudioTheme.drawCheckIcon(graphics, x + w - 12, y + 11, StudioTheme.TEXT_SUCCESS);
        }
        StudioTheme.drawHairlineH(graphics, x + 8, y + 20, w - 16, StudioTheme.HAIRLINE);

        int half = (w - 14) / 2;
        for (int i = 1; i <= 5; i++) {
            int rowY = y + 26 + (i - 1) * 13;
            drawCompactColor(graphics, preset, "HT" + i, x + 8, rowY);
            drawCompactColor(graphics, preset, "LT" + i, x + 8 + half, rowY);
        }
    }

    private void drawCompactColor(GuiGraphicsExtractor graphics, TierColorPreset preset, String code,
                                  int x, int y) {
        int rgb = Integer.parseInt(preset.colors().get(code).substring(1), 16);
        drawTierPreview(graphics, code, rgb, x, y);
    }

    private void drawColorRow(GuiGraphicsExtractor graphics, TierColorPreset preset, String[] codes,
                              int x, int y, int width) {
        int cellWidth = width / 5;
        for (int i = 0; i < codes.length; i++) {
            String code = codes[i];
            int cellX = x + i * cellWidth;
            int rgb = Integer.parseInt(preset.colors().get(code).substring(1), 16);
            drawTierPreview(graphics, code, rgb, cellX, y + 1);
        }
    }

    /** Draws a stable, varied in-game example without color swatches. */
    private void drawTierPreview(GuiGraphicsExtractor graphics, String code, int color, int x, int y) {
        int tierIndex = code.charAt(2) - '1';
        int kitIndex = (code.charAt(0) == 'L' ? 5 : 0) + tierIndex;
        String icon = TierTextFormatter.iconForKit(PREVIEW_KITS[kitIndex]);
        if (icon != null) {
            Component iconComponent = Component.literal(icon).setStyle(
                    Style.EMPTY.withFont(new FontDescription.Resource(KIT_ICON_FONT)));
            graphics.text(font, iconComponent, x + (PREVIEW_ICON_SLOT_WIDTH - font.width(iconComponent)) / 2, y,
                    StudioTheme.TEXT_PRIMARY, false);
        }
        graphics.text(font, Component.literal(code).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color))),
                x + PREVIEW_ICON_SLOT_WIDTH, y, StudioTheme.TEXT_SECONDARY, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean consumed) {
        keyboardNavigation = false;
        if (step == Step.COLORS && click.button() == InputConstants.MOUSE_BUTTON_LEFT && click.x() >= panelX() + 9 && click.x() < panelX() + panelWidth() - 9
                && click.y() >= cardsTop() && click.y() < cardsBottom()) {
            int index;
            boolean hit;
            if (horizontalCards()) {
                int cardWidth = (panelWidth() - 36) / 3;
                int startX = panelX() + (panelWidth() - (cardWidth * 3 + CARD_GAP * 2)) / 2;
                int cardY = cardsTop() + Math.max(2, (cardsBottom() - cardsTop() - GRID_CARD_HEIGHT) / 2 - 4);
                int relativeX = (int) click.x() - startX;
                index = relativeX / (cardWidth + CARD_GAP);
                hit = relativeX >= 0 && relativeX % (cardWidth + CARD_GAP) < cardWidth
                        && click.y() >= cardY && click.y() < cardY + GRID_CARD_HEIGHT;
            } else {
                int relativeY = (int) click.y() - cardsTop() + scroll;
                index = relativeY / (CARD_HEIGHT + CARD_GAP);
                hit = relativeY % (CARD_HEIGHT + CARD_GAP) < CARD_HEIGHT;
            }
            if (hit && index >= 0 && index < TierColorPreset.values().length) {
                selected = TierColorPreset.values()[index];
                if (primaryButton != null) primaryButton.active = true;
                saveFailed = false;
                return true;
            }
        }
        return super.mouseClicked(click, consumed);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_TAB
                || keyCode == InputConstants.KEY_UP
                || keyCode == InputConstants.KEY_DOWN
                || keyCode == InputConstants.KEY_LEFT
                || keyCode == InputConstants.KEY_RIGHT) {
            keyboardNavigation = true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (step == Step.COLORS && !horizontalCards() && mouseX >= panelX() && mouseX < panelX() + panelWidth()
                && mouseY >= cardsTop() && mouseY < cardsBottom()) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(verticalAmount) * 24));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void finish() {
        if (selected == null) return;
        if (!ConfigManager.completeOnboarding(selected)) {
            saveFailed = true;
            return;
        }
        TierTaggerClient.clearNametagCache();
        minecraft.gui.setScreen(parent);
    }

    private void showColors() {
        step = Step.COLORS;
        init();
    }

    private void showIntroduction() {
        step = Step.INTRODUCTION;
        init();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
