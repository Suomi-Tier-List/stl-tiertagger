package com.tiertagger.config;

import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;

public class GeneralTab {
    private static final int SECTION_HEADER_OFFSET = 28;
    private static final int ROW_SPACING = 34;
    private static final int STACKED_ROW_SPACING = 46;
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
        int x = parent.getContentX();
        int width = parent.getContentWidth();

        addToggleRow("general.world", x, width, layout.visibilityY, 0, () -> tempWorld, () -> tempWorld = !tempWorld);
        addToggleRow("general.tab", x, width, layout.visibilityY, 1, () -> tempTab, () -> tempTab = !tempTab);
        addToggleRow("general.chat", x, width, layout.visibilityY, 2, () -> tempChat, () -> tempChat = !tempChat);
        addToggleRow("general.self", x, width, layout.visibilityY, 3, () -> tempSelf, () -> tempSelf = !tempSelf);

        addToggleRow("general.peak", x, width, layout.presentationY, 0, () -> tempPeak, () -> tempPeak = !tempPeak);

        int sepWidth = separatorControlWidth(width);
        AdvancedConfigScreen.SettingRowLayout separatorRow = row(x, width, layout.presentationY, 1, sepWidth);
        parent.addSegmentedControl(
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

        int posWidth = positionControlWidth(width);
        AdvancedConfigScreen.SettingRowLayout slotRow = row(x, width, layout.presentationY, 2, posWidth);
        parent.addSegmentedControl(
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

    private void addToggleRow(String animKey, int x, int width, int sectionY, int rowIndex,
                              BooleanSupplier state, Runnable toggle) {
        AdvancedConfigScreen.SettingRowLayout row = row(x, width, sectionY, rowIndex, TOGGLE_WIDTH);
        parent.addAnimatedToggle(animKey, state, () -> {
            toggle.run();
            settingChanged();
        }, row.controlX(), row.controlY(), row.controlWidth(), row.controlHeight());
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int x = parent.getContentX();
        int width = parent.getContentWidth();

        int visY = parent.contentY(layout.visibilityY);
        parent.drawSectionHeader(context, tr("tt.general.visibility"), tr("tt.general.visibility.help"), x, visY);
        drawSetting(context, x, width, layout.visibilityY, 0, TOGGLE_WIDTH, "tt.general.world", "tt.general.world.help");
        drawSetting(context, x, width, layout.visibilityY, 1, TOGGLE_WIDTH, "tt.general.tab", "tt.general.tab.help");
        drawSetting(context, x, width, layout.visibilityY, 2, TOGGLE_WIDTH, "tt.general.chat", "tt.general.chat.help");
        drawSetting(context, x, width, layout.visibilityY, 3, TOGGLE_WIDTH, "tt.general.self", "tt.general.self.help");

        int divY = parent.contentY(layout.dividerY);
        parent.drawSectionDivider(context, x, divY, width);

        int presY = parent.contentY(layout.presentationY);
        parent.drawSectionHeader(context, tr("tt.general.presentation"), tr("tt.general.presentation.help"), x, presY);
        drawSetting(context, x, width, layout.presentationY, 0, TOGGLE_WIDTH,
                "tt.general.peak", "tt.general.peak.help");
        drawSetting(context, x, width, layout.presentationY, 1, separatorControlWidth(width),
                "tt.general.separator", "tt.general.separator.help");
        drawSetting(context, x, width, layout.presentationY, 2, positionControlWidth(width),
                "tt.general.position", "tt.general.position.help");
    }

    private void drawSetting(GuiGraphicsExtractor context, int x, int width, int sectionY,
                             int rowIndex, int controlWidth, String labelKey, String helpKey) {
        AdvancedConfigScreen.SettingRowLayout row = row(x, width, sectionY, rowIndex, controlWidth);
        context.text(parent.getFont(), tr(labelKey), row.labelX(), row.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr(helpKey), row, x, width);
    }

    private AdvancedConfigScreen.SettingRowLayout row(int x, int width, int sectionY, int rowIndex, int controlWidth) {
        int offset = SECTION_HEADER_OFFSET;
        if (sectionY == layout().visibilityY) {
            offset += rowIndex * ROW_SPACING;
            return parent.layoutAdaptiveSettingRow(x, width, sectionY, offset, controlWidth);
        }
        // Presentation rows can vary in whether each row stacks
        int curOffset = SECTION_HEADER_OFFSET;
        int[] widths = {TOGGLE_WIDTH, separatorControlWidth(width), positionControlWidth(width)};
        for (int i = 0; i < rowIndex; i++) {
            curOffset += parent.useStackedSettingRowLayout(width, widths[i]) ? STACKED_ROW_SPACING : ROW_SPACING;
        }
        return parent.layoutAdaptiveSettingRow(x, width, sectionY, curOffset, controlWidth);
    }

    private int separatorControlWidth(int sectionWidth) {
        return Math.min(sectionWidth, Math.max(156, parent.getControlWidth() + 26));
    }

    private int positionControlWidth(int sectionWidth) {
        return Math.min(sectionWidth, 118);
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
        int width = parent.getContentWidth();
        int visibilityY = 2;
        int visibilityHeight = SECTION_HEADER_OFFSET + 4 * ROW_SPACING;
        int dividerY = visibilityY + visibilityHeight + 6;
        int presentationY = dividerY + 12;

        int presOffset = SECTION_HEADER_OFFSET;
        int[] widths = {TOGGLE_WIDTH, separatorControlWidth(width), positionControlWidth(width)};
        for (int w : widths) {
            presOffset += parent.useStackedSettingRowLayout(width, w) ? STACKED_ROW_SPACING : ROW_SPACING;
        }
        int totalHeight = presentationY + presOffset;
        return new Layout(visibilityY, dividerY, presentationY, totalHeight);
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

    private record Layout(int visibilityY, int dividerY, int presentationY, int totalHeight) {}
}
