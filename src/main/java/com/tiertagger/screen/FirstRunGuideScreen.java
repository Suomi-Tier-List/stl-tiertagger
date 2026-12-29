package com.tiertagger.screen;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.config.TierColorPreset;
import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.wheel.KitWheelModel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

public final class FirstRunGuideScreen extends Screen {
    private enum Step { INTRODUCTION, COLORS }

    private static final int MAX_WIDTH = 400;
    private static final int MAX_HEIGHT = 236;
    private static final int PAD = 10;
    private static final int CARD_GAP = 6;
    private static final int CARD_HEIGHT = 98;

    private final Screen parent;
    private Step step = Step.INTRODUCTION;
    private TierColorPreset selected;
    private boolean saveFailed;

    public FirstRunGuideScreen(Screen parent) {
        super(Component.translatable("tt.first_run.title"));
        this.parent = parent;
    }

    private int panelWidth() { return Math.min(width - 16, MAX_WIDTH); }
    private int panelHeight() { return Math.min(height - 16, MAX_HEIGHT); }
    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - panelHeight()) / 2; }
    private int bodyTop() { return panelY() + HudPaint.HEADER_HEIGHT; }
    private int bodyBottom() { return panelY() + panelHeight() - HudPaint.FOOTER_HEIGHT; }

    @Override
    protected void init() {
        boolean intro = step == Step.INTRODUCTION;
        int buttonWidth = Math.min(110, (panelWidth() - PAD * 3) / 2);
        int y = bodyBottom() + (HudPaint.FOOTER_HEIGHT - 20) / 2;
        if (!intro) addPresets();
        addRenderableWidget(new HudButton(panelX() + PAD, y, buttonWidth, 20,
                Component.translatable(intro ? "tt.first_run.later" : "tt.first_run.back"), null, HudPaint::secondary,
                intro ? this::onClose : () -> show(Step.INTRODUCTION)));
        HudButton next = new HudButton(panelX() + panelWidth() - PAD - buttonWidth, y, buttonWidth, 20,
                Component.translatable(intro ? "tt.first_run.next" : "tt.first_run.done"), null, HudPaint::primary,
                intro ? () -> show(Step.COLORS) : this::finish);
        next.active = intro || selected != null;
        addRenderableWidget(next);
    }

    private void addPresets() {
        TierColorPreset[] presets = TierColorPreset.values();
        int cardWidth = (panelWidth() - PAD * 2 - CARD_GAP * (presets.length - 1)) / presets.length;
        int top = bodyTop() + 34;
        int y = top + Math.max(0, (bodyBottom() - 12 - top - CARD_HEIGHT) / 2);
        for (int i = 0; i < presets.length; i++) {
            TierColorPreset preset = presets[i];
            addRenderableWidget(new HudButton(panelX() + PAD + i * (cardWidth + CARD_GAP), y, cardWidth, CARD_HEIGHT,
                    Component.literal(preset.label()), () -> selected == preset,
                    (ctx, b, on) -> paintPreset(ctx, b, on, preset), () -> {
                        selected = preset;
                        saveFailed = false;
                        rebuildWidgets();
                    }));
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // In a world the scrim below is enough, on the title screen the panorama belongs behind it.
        if (minecraft.level == null) super.extractBackground(ctx, mouseX, mouseY, delta);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        HudPaint.scrim(ctx, width, height);
        HudPaint.dialog(ctx, font, panelX(), panelY(), panelWidth(), panelHeight(), title);
        ctx.fill(panelX(), bodyBottom(), panelX() + panelWidth(), bodyBottom() + 1, HudTheme.LINE);
        String stepText = I18n.get("tt.first_run.step", step.ordinal() + 1, Step.values().length);
        int stepX = panelX() + panelWidth() - PAD - font.width(stepText);
        if (stepX > panelX() + 38 + font.width(title)) {
            ctx.text(font, stepText, stepX, panelY() + 11, HudTheme.MUTED, false);
        }
        if (step == Step.INTRODUCTION) paintIntroduction(ctx);
        else paintColorTexts(ctx);
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void paintIntroduction(GuiGraphicsExtractor ctx) {
        int y = bodyTop() + 8;
        y = paintFeature(ctx, y, "tt.first_run.feature_settings", "tt.first_run.feature_settings_1", "tt.first_run.feature_settings_2");
        y = paintFeature(ctx, y, "tt.first_run.feature_lookup", "tt.first_run.feature_lookup_1");
        paintFeature(ctx, y, "tt.first_run.feature_tiers", "tt.first_run.feature_tiers_1", "tt.first_run.feature_tiers_2");
        paintNote(ctx, "tt.first_run.community", HudTheme.OFF);
    }

    private int paintFeature(GuiGraphicsExtractor ctx, int top, String titleKey, String... lineKeys) {
        int x = panelX() + PAD + 8;
        int textWidth = panelWidth() - PAD * 2 - 8;
        ctx.text(font, Component.translatable(titleKey), x, top, HudTheme.ICE, false);
        int y = top + 12;
        for (String key : lineKeys) {
            y = HudPaint.paragraph(ctx, font, Component.translatable(key), x, y, textWidth, HudTheme.MUTED, false);
        }
        ctx.fill(panelX() + PAD, top - 1, panelX() + PAD + 2, y - 2, HudTheme.CRIMSON);
        return y + 6;
    }

    private void paintColorTexts(GuiGraphicsExtractor ctx) {
        int x = panelX() + PAD;
        int textWidth = panelWidth() - PAD * 2;
        int y = HudPaint.paragraph(ctx, font, Component.translatable("tt.first_run.choose"), x, bodyTop() + 8, textWidth,
                HudTheme.ICE, true);
        HudPaint.paragraph(ctx, font, Component.translatable("tt.first_run.color_hint"), x, y, textWidth, HudTheme.MUTED, true);
        if (saveFailed) paintNote(ctx, "tt.first_run.save_failed", HudTheme.DANGER);
    }

    private void paintNote(GuiGraphicsExtractor ctx, String key, int color) {
        HudPaint.paragraph(ctx, font, Component.translatable(key), panelX() + PAD, bodyBottom() - 12, panelWidth() - PAD * 2,
                color, true);
    }

    /** Preset card: how each tier looks in game, with a different kit icon on every row. */
    private void paintPreset(GuiGraphicsExtractor ctx, HudButton b, float on, TierColorPreset preset) {
        int border = b.isHovered() ? HudTheme.LINE_STRONG : HudTheme.LINE;
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), HudTheme.FIELD);
        ctx.outline(b.getX(), b.getY(), b.getWidth(), b.getHeight(), UiMotion.lerpColor(border, HudTheme.ICE, on));
        ctx.text(font, b.getMessage(), b.getX() + 7, b.getY() + 7, HudTheme.ICE, false);
        if (b.isOn()) HudPaint.check(ctx, b.getRight() - 14, b.getY() + 8, HudTheme.ON);
        ctx.fill(b.getX() + 7, b.getY() + 19, b.getRight() - 7, b.getY() + 20, HudTheme.LINE);
        int half = (b.getWidth() - 10) / 2;
        for (int tier = 1; tier <= 5; tier++) {
            int y = b.getY() + 11 + tier * 14;
            paintTier(ctx, preset, "HT" + tier, tier, b.getX() + 6, y);
            paintTier(ctx, preset, "LT" + tier, tier + 4, b.getX() + 6 + half, y);
        }
    }

    private void paintTier(GuiGraphicsExtractor ctx, TierColorPreset preset, String code, int kit, int x, int y) {
        KitIcons.draw(ctx, KitWheelModel.KITS.get(kit), x, y - 2, 12, 0xFFFFFFFF);
        ctx.text(font, code, x + 14, y, 0xFF000000 | Integer.parseInt(preset.colors().get(code).substring(1), 16), false);
    }

    private void show(Step next) {
        step = next;
        rebuildWidgets();
    }

    private void finish() {
        if (!ConfigManager.completeOnboarding(selected)) {
            saveFailed = true;
            return;
        }
        TierTaggerClient.clearNametagCache();
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
