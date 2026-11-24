package com.tiertagger.config;

import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.List;
import java.util.function.BooleanSupplier;

public class GeneralTab {
    private static final int DISABLED_BANNER_HEIGHT = 28;
    private static final int VISIBILITY_CARD_HEIGHT = 192;
    private static final int PRESENTATION_CARD_HEIGHT = 158;
    private static final int PREVIEW_CARD_HEIGHT = 210;
    private static final int FIRST_ROW_OFFSET = 42;
    private static final int ROW_SPACING = 38;

    private final AdvancedConfigScreen parent;

    private boolean tempEnabled;
    private boolean tempWorld;
    private boolean tempTab;
    private boolean tempChat;
    private boolean tempSelf;
    private boolean tempPeak;
    private ConfigManager.SeparatorMode tempSeparatorMode;
    private ConfigManager.SlotPosition tempSlot;

    public GeneralTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        tempEnabled = !ConfigManager.isDisabled();
        tempWorld = ConfigManager.isShowWorldNametags();
        tempTab = ConfigManager.isShowTabTiers();
        tempChat = ConfigManager.isShowChatTiers();
        tempSelf = ConfigManager.get().showSelf == null || ConfigManager.get().showSelf;
        tempPeak = ConfigManager.isShowPeakInNametag();
        tempSeparatorMode = ConfigManager.getSeparatorMode();
        tempSlot = ConfigManager.getSlotAPosition();
    }

    public void init() {
        Layout layout = layout();
        int toggleWidth = Math.min(82, parent.getControlWidth());
        int segWidth = Math.max(122, parent.getControlWidth() + 18);

        toggleButton(layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 0, toggleWidth,
                () -> tempWorld, () -> {
                    tempWorld = !tempWorld;
                    parent.refreshCurrentView();
                }, tempEnabled, null);
        toggleButton(layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 1, toggleWidth,
                () -> tempTab, () -> tempTab = !tempTab, tempEnabled, null);
        toggleButton(layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 2, toggleWidth,
                () -> tempChat, () -> tempChat = !tempChat, tempEnabled, null);
        toggleButton(layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 3, toggleWidth,
                () -> tempSelf, () -> tempSelf = !tempSelf, tempEnabled && tempWorld,
                !tempWorld && tempEnabled ? Tooltip.create(Component.translatable("tt.general.self.requires_world")) : null);

        toggleButton(layout.presentationX, layout.presentationWidth, layout.presentationY, 0, toggleWidth,
                () -> tempPeak, () -> tempPeak = !tempPeak, tempEnabled, null);

        AdvancedConfigScreen.SettingRowLayout separatorRow = row(
                layout.presentationX, layout.presentationWidth, layout.presentationY, 1, segWidth);
        parent.addSegmentedControl(
                separatorRow.controlX(), separatorRow.controlY(), separatorRow.controlWidth(), separatorRow.controlHeight(),
                List.of(
                        Component.translatable("tt.separator.adaptive.short"),
                        Component.translatable("tt.separator.static.short"),
                        Component.translatable("tt.state.off")
                ),
                List.of(
                        () -> { tempSeparatorMode = ConfigManager.SeparatorMode.ADAPTIVE; settingChanged(); },
                        () -> { tempSeparatorMode = ConfigManager.SeparatorMode.STATIC; settingChanged(); },
                        () -> { tempSeparatorMode = ConfigManager.SeparatorMode.OFF; settingChanged(); }
                ),
                List.of(
                        () -> tempSeparatorMode == ConfigManager.SeparatorMode.ADAPTIVE,
                        () -> tempSeparatorMode == ConfigManager.SeparatorMode.STATIC,
                        () -> tempSeparatorMode == ConfigManager.SeparatorMode.OFF
                ),
                tempEnabled
        );

        AdvancedConfigScreen.SettingRowLayout slotRow = row(
                layout.presentationX, layout.presentationWidth, layout.presentationY, 2, segWidth);
        parent.addSegmentedControl(
                slotRow.controlX(), slotRow.controlY(), slotRow.controlWidth(), slotRow.controlHeight(),
                List.of(
                        Component.translatable("tt.position.left"),
                        Component.translatable("tt.position.right")
                ),
                List.of(
                        () -> { tempSlot = ConfigManager.SlotPosition.LEFT; settingChanged(); },
                        () -> { tempSlot = ConfigManager.SlotPosition.RIGHT; settingChanged(); }
                ),
                List.of(
                        () -> tempSlot != ConfigManager.SlotPosition.RIGHT,
                        () -> tempSlot == ConfigManager.SlotPosition.RIGHT
                ),
                tempEnabled
        );
    }

    private void toggleButton(int cardX, int cardWidth, int cardY, int rowIndex, int controlWidth,
                              BooleanSupplier state, Runnable toggle, boolean enabled, Tooltip tooltip) {
        AdvancedConfigScreen.SettingRowLayout row = row(cardX, cardWidth, cardY, rowIndex, controlWidth);
        Button btn = parent.addThemedButton(Component.translatable(state.getAsBoolean() ? "tt.state.on" : "tt.state.off"), button -> {
            toggle.run();
            button.setMessage(Component.translatable(state.getAsBoolean() ? "tt.state.on" : "tt.state.off"));
            settingChanged();
        }, row.controlX(), row.controlY(), row.controlWidth(), row.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.TOGGLE, state, tooltip);
        parent.setContentWidgetActive(btn, enabled);
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int pad = parent.getCardPadding();
        int toggleWidth = Math.min(82, parent.getControlWidth());
        int segWidth = Math.max(122, parent.getControlWidth() + 18);

        if (!tempEnabled) {
            int bannerY = parent.contentY(0);
            OverlayTheme.drawPanel(context, parent.getContentX(), bannerY, parent.getContentWidth(),
                    DISABLED_BANNER_HEIGHT, OverlayTheme.WARNING_SURFACE, OverlayTheme.WARNING);
            OverlayTheme.drawStatusDot(context, parent.getContentX() + 10, bannerY + 11, OverlayTheme.WARNING);
            Component banner = OverlayTheme.fitText(parent.getFont(),
                    Component.translatable("tt.general.disabled_banner"), parent.getContentWidth() - 28);
            context.text(parent.getFont(), banner, parent.getContentX() + 22, bannerY + 10,
                    OverlayTheme.WARNING, false);
        }

        int visibilityY = parent.contentY(layout.visibilityY);
        int presentationY = parent.contentY(layout.presentationY);
        int previewY = parent.contentY(layout.previewY);

        parent.drawCard(context, layout.visibilityX, visibilityY, layout.visibilityWidth, visibilityCardHeight(layout.visibilityWidth), false);
        parent.drawCardTitle(context, tr("tt.general.visibility"), tr("tt.general.visibility.help"),
                layout.visibilityX + pad, visibilityY + 10);
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 0, toggleWidth,
                "tt.general.world", "tt.general.world.help", tempEnabled);
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 1, toggleWidth,
                "tt.general.tab", "tt.general.tab.help", tempEnabled);
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 2, toggleWidth,
                "tt.general.chat", "tt.general.chat.help", tempEnabled);
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 3, toggleWidth,
                "tt.general.self",
                (!tempWorld && tempEnabled) ? "tt.general.self.requires_world" : "tt.general.self.help",
                tempEnabled && tempWorld);

        parent.drawCard(context, layout.presentationX, presentationY, layout.presentationWidth, presentationCardHeight(layout.presentationWidth), false);
        parent.drawCardTitle(context, tr("tt.general.presentation"), tr("tt.general.presentation.help"),
                layout.presentationX + pad, presentationY + 10);
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 0, toggleWidth,
                "tt.general.peak", "tt.general.peak.help", tempEnabled);
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 1, segWidth,
                "tt.general.separator", "tt.general.separator.help", tempEnabled);
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 2, segWidth,
                "tt.general.position", "tt.general.position.help", tempEnabled);

        drawLivePreview(context, layout.previewX, previewY, layout.previewWidth);
    }

    private void drawLivePreview(GuiGraphicsExtractor context, int x, int y, int width) {
        int pad = parent.getCardPadding();
        int innerW = width - pad * 2;
        parent.drawCard(context, x, y, width, PREVIEW_CARD_HEIGHT, true);
        parent.drawCardTitle(context, tr("tt.preview.title"), tr("tt.preview.help"), x + pad, y + 10);

        String previewKit = parent.getPreviewKit();
        String activeKit = "All".equalsIgnoreCase(previewKit) ? "Sword" : previewKit;
        String activeTier = tempPeak ? "HT1" : "HT2";
        TierDisplayResolver.TierDisplay sampleDisplay = new TierDisplayResolver.TierDisplay(activeKit, activeTier);

        int row1Y = y + 40;
        context.text(parent.getFont(), tr("tt.preview.nametag"), x + pad, row1Y, OverlayTheme.TEXT_MUTED, false);
        int box1Y = row1Y + 11;
        int box1H = 38;
        context.fillGradient(x + pad, box1Y, x + pad + innerW, box1Y + box1H, 0xFF1A283D, 0xFF16222E);
        OverlayTheme.drawPanel(context, x + pad, box1Y, innerW, box1H, 0x00000000, OverlayTheme.SHELL_EDGE_SOFT);
        Component nametag = tempEnabled && tempWorld ? buildNametagPreview(sampleDisplay) : hiddenText();
        int pillW = Math.min(innerW - 12, parent.getFont().width(nametag) + 12);
        int pillX = x + pad + (innerW - pillW) / 2;
        int pillY = box1Y + (box1H - 16) / 2;
        context.fill(pillX, pillY, pillX + pillW, pillY + 16, OverlayTheme.NAMETAG_PILL_BG);
        context.centeredText(parent.getFont(),
                OverlayTheme.fitText(parent.getFont(), nametag, pillW - 6),
                x + pad + innerW / 2, pillY + 4, OverlayTheme.TEXT_PRIMARY);

        int row2Y = box1Y + box1H + 9;
        context.text(parent.getFont(), tr("tt.preview.tab"), x + pad, row2Y, OverlayTheme.TEXT_MUTED, false);
        int box2Y = row2Y + 11;
        int box2H = 24;
        OverlayTheme.drawPanel(context, x + pad, box2Y, innerW, box2H, 0xCC16181F, OverlayTheme.SHELL_EDGE_SOFT);
        int headX = x + pad + 6;
        int headY = box2Y + 7;
        context.fill(headX, headY, headX + 10, headY + 10, 0xFFB58D6E);
        context.fill(headX, headY, headX + 10, headY + 3, 0xFF4A311E);
        context.fill(headX + 2, headY + 4, headX + 4, headY + 6, 0xFF2B2B5C);
        context.fill(headX + 6, headY + 4, headX + 8, headY + 6, 0xFF2B2B5C);
        Component tabText = tempEnabled && tempTab ? buildNametagPreview(sampleDisplay) : hiddenText();
        context.text(parent.getFont(),
                OverlayTheme.fitText(parent.getFont(), tabText, innerW - 42),
                headX + 14, box2Y + 8, OverlayTheme.TEXT_PRIMARY);
        int pingX = x + pad + innerW - 18;
        for (int b = 0; b < 5; b++) {
            int barH = 3 + b * 2;
            context.fill(pingX + b * 3, box2Y + 18 - barH, pingX + b * 3 + 2, box2Y + 18, OverlayTheme.TEXT_SUCCESS);
        }

        int row3Y = box2Y + box2H + 9;
        context.text(parent.getFont(), tr("tt.preview.chat"), x + pad, row3Y, OverlayTheme.TEXT_MUTED, false);
        int box3Y = row3Y + 11;
        int box3H = 24;
        OverlayTheme.drawPanel(context, x + pad, box3Y, innerW, box3H, OverlayTheme.CHAT_LINE_BG, OverlayTheme.SHELL_EDGE_SOFT);
        Component chatLine = tempEnabled && tempChat ? buildChatPreview(sampleDisplay) : hiddenText();
        context.text(parent.getFont(),
                OverlayTheme.fitText(parent.getFont(), chatLine, innerW - 12),
                x + pad + 6, box3Y + 8, OverlayTheme.TEXT_PRIMARY);

        if (tempEnabled && tempPeak) {
            Component peakNote = OverlayTheme.fitText(parent.getFont(),
                    Component.translatable("tt.preview.peak_note"), innerW);
            context.text(parent.getFont(), peakNote, x + pad, y + PREVIEW_CARD_HEIGHT - 14,
                    OverlayTheme.TEXT_SUCCESS, false);
        }
    }

    private Component buildNametagPreview(TierDisplayResolver.TierDisplay display) {
        MutableComponent tier = TierTextFormatter.formatNametag(display, tempSlot, tempSeparatorMode, parent::getPreviewColor);
        Component player = Component.literal("Steve").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xF4F6F8)));
        MutableComponent result = Component.empty();
        if (tempSlot == ConfigManager.SlotPosition.LEFT) {
            result.append(tier).append(player);
        } else if (tempSlot == ConfigManager.SlotPosition.RIGHT) {
            result.append(player).append(tier);
        } else {
            result.append(player);
        }
        return result;
    }

    private Component buildChatPreview(TierDisplayResolver.TierDisplay display) {
        MutableComponent prefix = TierTextFormatter.formatChat(display, parent::getPreviewColor);
        MutableComponent result = Component.empty();
        if (prefix != null) {
            result.append(prefix).append(Component.literal(" "));
        }
        result.append(Component.literal("<Steve> ").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xC9CED6))))
                .append(Component.literal("gg").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xF4F6F8))));
        return result;
    }

    private Component hiddenText() {
        return Component.translatable("tt.preview.hidden").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0x8C95A4)));
    }

    private void drawSetting(GuiGraphicsExtractor context, int cardX, int cardWidth, int cardY,
                             int rowIndex, int controlWidth, String labelKey, String helpKey, boolean enabled) {
        AdvancedConfigScreen.SettingRowLayout row = row(cardX, cardWidth, cardY, rowIndex, controlWidth);
        int labelColor = enabled ? parent.getPrimaryTextColor() : OverlayTheme.TEXT_MUTED;
        context.text(parent.getFont(), tr(labelKey), row.labelX(), row.labelY(), labelColor);
        parent.drawSettingHelp(context, tr(helpKey), row, cardX, cardWidth);
    }

    private AdvancedConfigScreen.SettingRowLayout row(int cardX, int cardWidth, int cardY,
                                                      int rowIndex, int controlWidth) {
        int spacing = parent.useStackedSettingRowLayout(cardWidth, controlWidth) ? 48 : ROW_SPACING;
        return parent.layoutAdaptiveSettingRow(cardX, cardWidth, cardY,
                FIRST_ROW_OFFSET + spacing * rowIndex, controlWidth);
    }

    public boolean isEnabled() { return tempEnabled; }
    public void toggleEnabled() { tempEnabled = !tempEnabled; }

    public void applyTo(ConfigManager.ConfigData data) {
        data.showSelf = tempSelf;
        data.disabled = !tempEnabled;
        data.showWorldNametags = tempWorld;
        data.showTabTiers = tempTab;
        data.showChatTiers = tempChat;
        data.showPeakInNametag = tempPeak;
        data.separatorMode = tempSeparatorMode.name();
        data.separatorAdaptiveColor = (tempSeparatorMode == ConfigManager.SeparatorMode.ADAPTIVE);
        data.slotAPosition = tempSlot.name();
    }

    public int getContentHeight() {
        Layout layout = layout();
        return Math.max(
                Math.max(layout.visibilityY + visibilityCardHeight(layout.visibilityWidth),
                        layout.presentationY + presentationCardHeight(layout.presentationWidth)),
                layout.previewY + PREVIEW_CARD_HEIGHT
        );
    }

    private Layout layout() {
        int gap = parent.getSectionGap();
        int fullWidth = parent.getContentWidth();
        int x = parent.getContentX();
        int topOffset = tempEnabled ? 0 : DISABLED_BANNER_HEIGHT + gap;
        if (parent.getLayoutTier() == AdvancedConfigScreen.LayoutTier.WIDE) {
            int leftWidth = (fullWidth - gap) * 58 / 100;
            int rightWidth = fullWidth - leftWidth - gap;
            int visibilityHeight = visibilityCardHeight(leftWidth);
            return new Layout(
                    x, topOffset, leftWidth,
                    x, topOffset + visibilityHeight + gap, leftWidth,
                    x + leftWidth + gap, topOffset, rightWidth
            );
        }

        int visibilityHeight = visibilityCardHeight(fullWidth);
        int presentationHeight = presentationCardHeight(fullWidth);
        int presentationY = topOffset + visibilityHeight + gap;
        int previewY = presentationY + presentationHeight + gap;
        return new Layout(x, topOffset, fullWidth, x, presentationY, fullWidth, x, previewY, fullWidth);
    }

    private int visibilityCardHeight(int cardWidth) {
        return parent.useStackedSettingRowLayout(cardWidth, Math.min(82, parent.getControlWidth())) ? 248 : VISIBILITY_CARD_HEIGHT;
    }

    private int presentationCardHeight(int cardWidth) {
        return parent.useStackedSettingRowLayout(cardWidth, Math.max(122, parent.getControlWidth() + 18)) ? 204 : PRESENTATION_CARD_HEIGHT;
    }

    private void settingChanged() {
        parent.markDirty(AdvancedConfigScreen.Tab.GENERAL);
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private record Layout(
            int visibilityX, int visibilityY, int visibilityWidth,
            int presentationX, int presentationY, int presentationWidth,
            int previewX, int previewY, int previewWidth
    ) {}
}
