package com.tiertagger.screen;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.config.TierColorPreset;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

public final class FirstRunGuideScreen extends Screen {
    private static final int CARD_HEIGHT = 64;
    private static final int CARD_GAP = 6;
    private static final int FOOTER_HEIGHT = 42;
    private static final int GRID_CARD_HEIGHT = 92;
    private static final String[] HT_CODES = {"HT1", "HT2", "HT3", "HT4", "HT5"};
    private static final String[] LT_CODES = {"LT1", "LT2", "LT3", "LT4", "LT5"};
    private static final String[] PREVIEW_KITS = {
            "Sword", "Axe", "Crystal", "NethPot", "Mace",
            "UHC", "DiaPot", "SMP", "Spear", "Sword"
    };
    private static final Identifier KIT_ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final int PREVIEW_ICON_SLOT_WIDTH = 12;

    private final Screen parent;
    private Step step = Step.INTRODUCTION;
    private TierColorPreset selected;
    private Button leftButton;
    private Button rightButton;
    private Button doneButton;
    private int scroll;
    private boolean saveFailed;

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
        int center = width / 2;
        int footerY = panelY() + panelHeight() - 27;
        if (step == Step.INTRODUCTION) {
            leftButton = Button.builder(Component.translatable("tt.first_run.later"), ignored -> onClose())
                    .bounds(center - 103, footerY, 96, 20).build();
            leftButton.setAlpha(0.0F);
            addRenderableWidget(leftButton);
            rightButton = Button.builder(Component.translatable("tt.first_run.next"), ignored -> showColors())
                    .bounds(center + 7, footerY, 96, 20).build();
            rightButton.setAlpha(0.0F);
            addRenderableWidget(rightButton);
            doneButton = null;
        } else {
            leftButton = Button.builder(Component.translatable("tt.first_run.back"), ignored -> showIntroduction())
                    .bounds(center - 103, footerY, 96, 20).build();
            leftButton.setAlpha(0.0F);
            addRenderableWidget(leftButton);
            doneButton = Button.builder(Component.translatable("tt.first_run.done"), ignored -> finish())
                    .bounds(center + 7, footerY, 96, 20).build();
            doneButton.setAlpha(0.0F);
            addRenderableWidget(doneButton);
            doneButton.active = selected != null;
            rightButton = doneButton;
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - panelHeight()) / 2; }
    private int panelWidth() { return Math.min(width - 16, 500); }
    private int panelHeight() { return Math.min(height - 16, 310); }
    private int headerHeight() { return step == Step.INTRODUCTION ? 96 : 84; }
    private int cardsTop() { return panelY() + headerHeight(); }
    private int cardsBottom() { return panelY() + panelHeight() - FOOTER_HEIGHT; }
    private boolean horizontalCards() {
        return panelWidth() >= 260 && cardsBottom() - cardsTop() >= GRID_CARD_HEIGHT + 6;
    }
    private int maxScroll() {
        if (horizontalCards()) return 0;
        return Math.max(0, TierColorPreset.values().length * (CARD_HEIGHT + CARD_GAP) - CARD_GAP
                - (cardsBottom() - cardsTop()));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        OverlayTheme.drawScrim(graphics, width, height);
        int x = panelX();
        int y = panelY();
        int w = panelWidth();
        OverlayTheme.drawShadowedPanel(graphics, x, y, w, panelHeight(), OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);
        graphics.fill(x + 1, y + 1, x + w - 1, y + headerHeight() - 2, OverlayTheme.HEADER_BG);
        graphics.fill(x + 1, y + headerHeight() - 2, x + w - 1, y + headerHeight() - 1, OverlayTheme.ACCENT_DARK);
        if (step == Step.INTRODUCTION) {
            drawIntroduction(graphics, x, y, w);
        } else {
            drawColorPicker(graphics, x, y, w);
        }

        graphics.fill(x + 1, cardsBottom(), x + w - 1, y + panelHeight() - 1, OverlayTheme.HEADER_BG);
        graphics.fill(x + 1, cardsBottom(), x + w - 1, cardsBottom() + 1, OverlayTheme.SHELL_EDGE_SOFT);
        if (step == Step.INTRODUCTION) {
            graphics.centeredText(font, Component.translatable("tt.first_run.community"), width / 2,
                    cardsBottom() - 16, OverlayTheme.TEXT_MUTED);
        } else if (saveFailed) {
            graphics.centeredText(font, Component.translatable("tt.first_run.save_failed"), width / 2,
                    cardsBottom() + 2, OverlayTheme.TEXT_DANGER);
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        OverlayTheme.drawActionButton(graphics, font, leftButton, false, false);
        OverlayTheme.drawActionButton(graphics, font, rightButton, true, false);
    }

    private void drawIntroduction(GuiGraphicsExtractor graphics, int x, int y, int w) {
        int logoSize = 44;
        int logoX = x + (w - logoSize) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED,
                Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png"),
                logoX, y + 7, 0f, 0f, logoSize, logoSize, 256, 256, 256, 256);
        graphics.centeredText(font, Component.translatable("tt.first_run.title"), width / 2, y + 57,
                OverlayTheme.TEXT_PRIMARY);
        graphics.centeredText(font, Component.translatable("tt.first_run.intro_heading"), width / 2, y + 76,
                OverlayTheme.TEXT_MUTED);

        if (panelHeight() < 286) {
            int lineY = y + headerHeight() + 6;
            for (String key : new String[]{"tt.first_run.guide_3", "tt.first_run.guide_4",
                    "tt.first_run.guide_5", "tt.first_run.guide_1", "tt.first_run.guide_2"}) {
                graphics.centeredText(font, Component.translatable(key), width / 2, lineY, OverlayTheme.TEXT_SECONDARY);
                lineY += 12;
            }
            return;
        }

        drawFeature(graphics, "tt.first_run.feature_settings", "tt.first_run.feature_settings_1",
                "tt.first_run.feature_settings_2", y + headerHeight() + 9);
        drawFeature(graphics, "tt.first_run.feature_lookup", "tt.first_run.feature_lookup_1",
                null, y + headerHeight() + 52);
        drawFeature(graphics, "tt.first_run.feature_tiers", "tt.first_run.feature_tiers_1",
                "tt.first_run.feature_tiers_2", y + headerHeight() + 95);
    }

    private void drawFeature(GuiGraphicsExtractor graphics, String titleKey, String lineOneKey, String lineTwoKey, int y) {
        graphics.centeredText(font, Component.translatable(titleKey), width / 2, y, OverlayTheme.ACCENT);
        graphics.centeredText(font, Component.translatable(lineOneKey), width / 2, y + 13, OverlayTheme.TEXT_SECONDARY);
        if (lineTwoKey != null) {
            graphics.centeredText(font, Component.translatable(lineTwoKey), width / 2, y + 25,
                    OverlayTheme.TEXT_MUTED);
        }
    }

    private void drawColorPicker(GuiGraphicsExtractor graphics, int x, int y, int w) {
        graphics.centeredText(font, Component.translatable("tt.first_run.color_title"), width / 2, y + 12,
                OverlayTheme.TEXT_PRIMARY);
        graphics.centeredText(font, Component.translatable("tt.first_run.choose"), width / 2, y + 32,
                OverlayTheme.TEXT_SECONDARY);
        graphics.centeredText(font, Component.translatable("tt.first_run.color_hint"), width / 2, y + 57,
                OverlayTheme.TEXT_MUTED);

        graphics.enableScissor(x + 5, cardsTop(), x + w - 5, cardsBottom());
        TierColorPreset[] presets = TierColorPreset.values();
        if (horizontalCards()) {
            int cardWidth = (w - 30) / 3;
            int startX = x + (w - (cardWidth * 3 + CARD_GAP * 2)) / 2;
            int cardY = cardsTop() + (cardsBottom() - cardsTop() - GRID_CARD_HEIGHT) / 2;
            for (int i = 0; i < presets.length; i++) {
                drawGridPreset(graphics, presets[i], startX + i * (cardWidth + CARD_GAP), cardY, cardWidth);
            }
        } else {
            for (int i = 0; i < presets.length; i++) {
                int cardY = cardsTop() + i * (CARD_HEIGHT + CARD_GAP) - scroll;
                if (cardY + CARD_HEIGHT > cardsTop() && cardY < cardsBottom()) {
                    drawPreset(graphics, presets[i], x + 9, cardY, w - 18);
                }
            }
        }
        graphics.disableScissor();
    }

    private void drawPreset(GuiGraphicsExtractor graphics, TierColorPreset preset, int x, int y, int w) {
        boolean active = preset == selected;
        OverlayTheme.drawPanel(graphics, x, y, w, CARD_HEIGHT,
                active ? OverlayTheme.ACCENT_SURFACE : OverlayTheme.CARD_BG,
                active ? OverlayTheme.ACCENT : OverlayTheme.CARD_EDGE);
        graphics.text(font, preset.label(), x + 9, y + 7, OverlayTheme.TEXT_PRIMARY);
        if (active) graphics.text(font, "✓", x + w - 17, y + 7, OverlayTheme.TEXT_SUCCESS);
        drawColorRow(graphics, preset, HT_CODES, x + 9, y + 24, w - 18);
        drawColorRow(graphics, preset, LT_CODES, x + 9, y + 43, w - 18);
    }

    private void drawGridPreset(GuiGraphicsExtractor graphics, TierColorPreset preset, int x, int y, int w) {
        boolean active = preset == selected;
        OverlayTheme.drawPanel(graphics, x, y, w, GRID_CARD_HEIGHT,
                active ? OverlayTheme.ACCENT_SURFACE : OverlayTheme.CARD_BG,
                active ? OverlayTheme.ACCENT : OverlayTheme.CARD_EDGE);
        graphics.text(font, preset.label(), x + 6, y + 6, OverlayTheme.TEXT_PRIMARY);
        if (active) graphics.text(font, "✓", x + w - 12, y + 6, OverlayTheme.TEXT_SUCCESS);
        int half = (w - 12) / 2;
        for (int i = 1; i <= 5; i++) {
            int rowY = y + 24 + (i - 1) * 12;
            drawCompactColor(graphics, preset, "HT" + i, x + 6, rowY);
            drawCompactColor(graphics, preset, "LT" + i, x + 6 + half, rowY);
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
                    OverlayTheme.TEXT_PRIMARY);
        }
        graphics.text(font, Component.literal(code).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color))),
                x + PREVIEW_ICON_SLOT_WIDTH, y, OverlayTheme.TEXT_SECONDARY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean consumed) {
        if (step == Step.COLORS && click.button() == 0 && click.x() >= panelX() + 9 && click.x() < panelX() + panelWidth() - 9
                && click.y() >= cardsTop() && click.y() < cardsBottom()) {
            int index;
            boolean hit;
            if (horizontalCards()) {
                int cardWidth = (panelWidth() - 30) / 3;
                int startX = panelX() + (panelWidth() - (cardWidth * 3 + CARD_GAP * 2)) / 2;
                int cardY = cardsTop() + (cardsBottom() - cardsTop() - GRID_CARD_HEIGHT) / 2;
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
                if (doneButton != null) doneButton.active = true;
                saveFailed = false;
                return true;
            }
        }
        return super.mouseClicked(click, consumed);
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
