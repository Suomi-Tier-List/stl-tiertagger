package com.tiertagger.config;

import com.tiertagger.ui.StudioTheme;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

public class GeneralTab {
    private static final int CARD_PAD_X = 10;
    private static final int CARD_PAD_Y = 9;
    private static final int SECTION_HEADER_OFFSET = 28;
    private static final int SECTION_GAP = 10;
    private static final int BANNER_HEIGHT = 24;
    private static final int TOGGLE_WIDTH = 36;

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
        int innerX = layout.innerX;
        int innerW = layout.innerW;

        addToggleRow("general.world", innerX, innerW, layout.visRows[0], () -> tempWorld, () -> tempWorld = !tempWorld);
        addToggleRow("general.tab", innerX, innerW, layout.visRows[1], () -> tempTab, () -> tempTab = !tempTab);
        addToggleRow("general.chat", innerX, innerW, layout.visRows[2], () -> tempChat, () -> tempChat = !tempChat);
        addToggleRow("general.self", innerX, innerW, layout.visRows[3], () -> tempSelf, () -> tempSelf = !tempSelf);

        addToggleRow("general.peak", innerX, innerW, layout.presRows[0], () -> tempPeak, () -> tempPeak = !tempPeak);

        RowPlacement sepPlacement = layout.presRows[1];
        AdvancedConfigScreen.SettingRowLayout separatorRow = rowLayout(innerX, innerW, sepPlacement);
        parent.addSegmentedControl(
                "general.separator",
                List.of(
                        new AdvancedConfigScreenBase.SegmentOption("tt.separator.adaptive", ConfigManager.SeparatorMode.ADAPTIVE.ordinal()),
                        new AdvancedConfigScreenBase.SegmentOption("tt.separator.static", ConfigManager.SeparatorMode.STATIC.ordinal()),
                        new AdvancedConfigScreenBase.SegmentOption("tt.state.off", ConfigManager.SeparatorMode.OFF.ordinal())
                ),
                () -> tempSeparatorMode.ordinal(),
                ordinal -> {
                    ConfigManager.SeparatorMode next = ConfigManager.SeparatorMode.values()[ordinal];
                    if (next != tempSeparatorMode) {
                        tempSeparatorMode = next;
                        settingChanged();
                    }
                },
                separatorRow.controlX(), separatorRow.controlY(),
                separatorRow.controlWidth(), separatorRow.controlHeight()
        );

        RowPlacement posPlacement = layout.presRows[2];
        AdvancedConfigScreen.SettingRowLayout slotRow = rowLayout(innerX, innerW, posPlacement);
        parent.addSegmentedControl(
                "general.position",
                List.of(
                        new AdvancedConfigScreenBase.SegmentOption("tt.position.left", ConfigManager.SlotPosition.LEFT.ordinal()),
                        new AdvancedConfigScreenBase.SegmentOption("tt.position.right", ConfigManager.SlotPosition.RIGHT.ordinal())
                ),
                () -> tempSlot == ConfigManager.SlotPosition.RIGHT
                        ? ConfigManager.SlotPosition.RIGHT.ordinal()
                        : ConfigManager.SlotPosition.LEFT.ordinal(),
                ordinal -> {
                    ConfigManager.SlotPosition next = ConfigManager.SlotPosition.values()[ordinal];
                    if (next != tempSlot) {
                        tempSlot = next;
                        settingChanged();
                    }
                },
                slotRow.controlX(), slotRow.controlY(),
                slotRow.controlWidth(), slotRow.controlHeight()
        );
    }

    private void addToggleRow(String animKey, int innerX, int innerW, RowPlacement placement,
                              BooleanSupplier state, Runnable toggle) {
        AdvancedConfigScreen.SettingRowLayout row = rowLayout(innerX, innerW, placement);
        Runnable action = () -> {
            toggle.run();
            settingChanged();
        };
        parent.addAnimatedToggle(animKey, state, action,
                row.controlX(), row.controlY(), row.controlWidth(), row.controlHeight());
        parent.registerToggleRowHitArea(innerX, placement.logicalY, innerW, placement.height - 4,
                row.controlX(), row.controlWidth(), action);
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int x = parent.getContentX();
        int width = parent.getContentWidth();
        int innerX = layout.innerX;
        int innerW = layout.innerW;

        if (!tempEnabled) {
            int bannerY = parent.contentY(2);
            StudioTheme.drawRoundedPanel(context, x, bannerY, width, BANNER_HEIGHT, 4,
                    StudioTheme.WARNING_SURFACE, StudioTheme.WARNING_BORDER);
            StudioTheme.drawAlertIcon(context, x + 11, bannerY + BANNER_HEIGHT / 2, StudioTheme.WARNING);
            int maxBannerW = Math.max(40, width - 28);
            var lines = parent.getFont().split(Component.translatable("tt.general.disabled_banner"), maxBannerW);
            if (!lines.isEmpty()) {
                context.text(parent.getFont(), lines.get(0), x + 20,
                        bannerY + (BANNER_HEIGHT - parent.getFont().lineHeight) / 2 + 1,
                        StudioTheme.TEXT_PRIMARY, false);
            }
        }

        // Visibility section card
        int visCardY = parent.contentY(layout.visibilityCardY);
        StudioTheme.drawSectionCard(context, x, visCardY, width, layout.visibilityCardH);
        parent.drawSectionHeader(context, tr("tt.general.visibility"), tr("tt.general.visibility.help"),
                innerX, parent.contentY(layout.visibilityHeaderY));
        drawSetting(context, innerX, innerW, layout.visRows[0], "tt.general.world", "tt.general.world.help", true);
        drawSetting(context, innerX, innerW, layout.visRows[1], "tt.general.tab", "tt.general.tab.help", true);
        drawSetting(context, innerX, innerW, layout.visRows[2], "tt.general.chat", "tt.general.chat.help", true);
        drawSetting(context, innerX, innerW, layout.visRows[3], "tt.general.self", "tt.general.self.help", false);

        // Presentation section card
        int presCardY = parent.contentY(layout.presentationCardY);
        StudioTheme.drawSectionCard(context, x, presCardY, width, layout.presentationCardH);
        parent.drawSectionHeader(context, tr("tt.general.presentation"), tr("tt.general.presentation.help"),
                innerX, parent.contentY(layout.presentationHeaderY));
        drawSetting(context, innerX, innerW, layout.presRows[0],
                "tt.general.peak", "tt.general.peak.help", true);
        drawSetting(context, innerX, innerW, layout.presRows[1],
                "tt.general.separator", "tt.general.separator.help", true);
        drawSetting(context, innerX, innerW, layout.presRows[2],
                "tt.general.position", "tt.general.position.help", false);
    }

    private void drawSetting(GuiGraphicsExtractor context, int innerX, int innerW, RowPlacement placement,
                             String labelKey, String helpKey, boolean rowDivider) {
        AdvancedConfigScreen.SettingRowLayout row = rowLayout(innerX, innerW, placement);
        int titleColor = tempEnabled ? parent.getPrimaryTextColor() : StudioTheme.TEXT_SECONDARY;
        context.text(parent.getFont(), tr(labelKey), row.labelX(), row.labelY(), titleColor, false);
        parent.drawSettingHelp(context, tr(helpKey), row, innerX, innerW);
        if (rowDivider) {
            int sepY = parent.contentY(placement.logicalY + placement.height - 5);
            StudioTheme.drawHairlineH(context, innerX, sepY, innerW, 0x16FFFFFF);
        }
    }

    private AdvancedConfigScreen.SettingRowLayout rowLayout(int innerX, int innerW, RowPlacement placement) {
        return parent.layoutAdaptiveSettingRow(innerX, innerW, placement.logicalY, 0, placement.controlWidth);
    }

    private int separatorControlWidth(int sectionWidth) {
        return Math.min(sectionWidth, Math.max(162, parent.getControlWidth() + 28));
    }

    private int positionControlWidth(int sectionWidth) {
        return Math.min(sectionWidth, 120);
    }

    public boolean isEnabled() { return tempEnabled; }
    public boolean isWorld() { return tempWorld; }
    public boolean isTab() { return tempTab; }
    public boolean isChat() { return tempChat; }
    public boolean isSelf() { return tempSelf; }
    public boolean isPeak() { return tempPeak; }
    public ConfigManager.SeparatorMode getSeparatorMode() { return tempSeparatorMode; }
    public ConfigManager.SlotPosition getSlotPosition() { return tempSlot; }

    public void toggleEnabled() {
        tempEnabled = !tempEnabled;
        clearPreviewCache();
    }

    public void save() {
        ConfigManager.get().showSelf = tempSelf;
        ConfigManager.setDisabled(!tempEnabled);
        ConfigManager.setShowWorldNametags(tempWorld);
        ConfigManager.setShowTabTiers(tempTab);
        ConfigManager.setShowChatTiers(tempChat);
        ConfigManager.setShowPeakInNametag(tempPeak);
        ConfigManager.setSeparatorMode(tempSeparatorMode);
        ConfigManager.setSlotAPosition(tempSlot);
        clearPreviewCache();
    }

    public int getContentHeight() {
        return layout().totalHeight;
    }

    private Layout layout() {
        int x = parent.getContentX();
        int width = parent.getContentWidth();
        int innerX = x + CARD_PAD_X;
        int innerW = Math.max(100, width - CARD_PAD_X * 2);

        int visibilityCardY = tempEnabled ? 2 : (2 + BANNER_HEIGHT + 8);
        int visibilityHeaderY = visibilityCardY + CARD_PAD_Y;

        String[] visHelpKeys = {"tt.general.world.help", "tt.general.tab.help", "tt.general.chat.help", "tt.general.self.help"};
        RowPlacement[] visRows = new RowPlacement[4];
        int curY = visibilityHeaderY + SECTION_HEADER_OFFSET;
        for (int i = 0; i < 4; i++) {
            int h = measureRowHeight(innerW, TOGGLE_WIDTH, visHelpKeys[i]);
            visRows[i] = new RowPlacement(curY, h, TOGGLE_WIDTH);
            curY += h;
        }
        int visibilityCardH = (curY - 4 + CARD_PAD_Y) - visibilityCardY;

        int presentationCardY = visibilityCardY + visibilityCardH + SECTION_GAP;
        int presentationHeaderY = presentationCardY + CARD_PAD_Y;
        int[] presWidths = {TOGGLE_WIDTH, separatorControlWidth(innerW), positionControlWidth(innerW)};
        String[] presHelpKeys = {"tt.general.peak.help", "tt.general.separator.help", "tt.general.position.help"};
        RowPlacement[] presRows = new RowPlacement[3];
        curY = presentationHeaderY + SECTION_HEADER_OFFSET;
        for (int i = 0; i < 3; i++) {
            int h = measureRowHeight(innerW, presWidths[i], presHelpKeys[i]);
            presRows[i] = new RowPlacement(curY, h, presWidths[i]);
            curY += h;
        }
        int presentationCardH = (curY - 4 + CARD_PAD_Y) - presentationCardY;
        int totalHeight = presentationCardY + presentationCardH + 2;

        return new Layout(
                innerX, innerW,
                visibilityCardY, visibilityHeaderY, visibilityCardH, visRows,
                presentationCardY, presentationHeaderY, presentationCardH, presRows,
                totalHeight
        );
    }

    private int measureRowHeight(int innerW, int controlWidth, String helpKey) {
        if (parent.useStackedSettingRowLayout(innerW, controlWidth)) {
            return 50;
        }
        int lines = parent.measureSettingHelpLines(tr(helpKey), innerW, controlWidth);
        return lines > 1 ? 42 : 34;
    }

    private void settingChanged() {
        parent.markDirty();
        clearPreviewCache();
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private void clearPreviewCache() {
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    private record RowPlacement(int logicalY, int height, int controlWidth) {}

    private record Layout(
            int innerX,
            int innerW,
            int visibilityCardY,
            int visibilityHeaderY,
            int visibilityCardH,
            RowPlacement[] visRows,
            int presentationCardY,
            int presentationHeaderY,
            int presentationCardH,
            RowPlacement[] presRows,
            int totalHeight
    ) {}
}
