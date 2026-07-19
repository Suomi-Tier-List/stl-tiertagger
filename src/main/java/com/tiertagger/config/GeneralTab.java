package com.tiertagger.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.Text;

public class GeneralTab {
    private static final int VISIBILITY_CARD_HEIGHT = 244;
    private static final int PRESENTATION_CARD_HEIGHT = 168;
    private static final int FIRST_ROW_OFFSET = 50;
    private static final int ROW_SPACING = 38;

    private final AdvancedConfigScreen parent;

    private ButtonWidget enabledButton;
    private ButtonWidget worldButton;
    private ButtonWidget tabButton;
    private ButtonWidget chatButton;
    private ButtonWidget selfButton;
    private ButtonWidget peakButton;
    private ButtonWidget separatorButton;
    private ButtonWidget slotButton;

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
        int controlWidth = parent.getControlWidth();

        enabledButton = toggleButton(tempEnabled, layout.visibilityX, layout.visibilityWidth,
                layout.visibilityY, 0, controlWidth, value -> tempEnabled = value);
        worldButton = toggleButton(tempWorld, layout.visibilityX, layout.visibilityWidth,
                layout.visibilityY, 1, controlWidth, value -> tempWorld = value);
        tabButton = toggleButton(tempTab, layout.visibilityX, layout.visibilityWidth,
                layout.visibilityY, 2, controlWidth, value -> tempTab = value);
        chatButton = toggleButton(tempChat, layout.visibilityX, layout.visibilityWidth,
                layout.visibilityY, 3, controlWidth, value -> tempChat = value);
        selfButton = toggleButton(tempSelf, layout.visibilityX, layout.visibilityWidth,
                layout.visibilityY, 4, controlWidth, value -> tempSelf = value);

        peakButton = toggleButton(tempPeak, layout.presentationX, layout.presentationWidth,
                layout.presentationY, 0, controlWidth, value -> tempPeak = value);

        AdvancedConfigScreen.SettingRowLayout separatorRow = row(
                layout.presentationX, layout.presentationWidth, layout.presentationY, 1, controlWidth);
        separatorButton = ButtonWidget.builder(Text.translatable(separatorModeKey(tempSeparatorMode)), button -> {
            tempSeparatorMode = cycleSeparatorMode(tempSeparatorMode);
            button.setMessage(Text.translatable(separatorModeKey(tempSeparatorMode)));
            clearPreviewCache();
        }).dimensions(separatorRow.controlX(), separatorRow.controlY(), separatorRow.controlWidth(), separatorRow.controlHeight()).build();
        parent.addChild(separatorButton);

        AdvancedConfigScreen.SettingRowLayout slotRow = row(
                layout.presentationX, layout.presentationWidth, layout.presentationY, 2, controlWidth);
        slotButton = ButtonWidget.builder(Text.translatable(slotPositionKey(tempSlot)), button -> {
            tempSlot = cyclePosition(tempSlot);
            button.setMessage(Text.translatable(slotPositionKey(tempSlot)));
            clearPreviewCache();
        }).dimensions(slotRow.controlX(), slotRow.controlY(), slotRow.controlWidth(), slotRow.controlHeight()).build();
        parent.addChild(slotButton);
    }

    private ButtonWidget toggleButton(boolean initial, int cardX, int cardWidth, int cardY,
                                      int rowIndex, int controlWidth, java.util.function.Consumer<Boolean> setter) {
        AdvancedConfigScreen.SettingRowLayout row = row(cardX, cardWidth, cardY, rowIndex, controlWidth);
        final boolean[] value = {initial};
        ButtonWidget button = ButtonWidget.builder(stateLabel(initial), clicked -> {
            value[0] = !value[0];
            setter.accept(value[0]);
            clicked.setMessage(stateLabel(value[0]));
            clearPreviewCache();
        }).dimensions(row.controlX(), row.controlY(), row.controlWidth(), row.controlHeight()).build();
        parent.addChild(button);
        return button;
    }

    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int pad = parent.getCardPadding();
        int controlWidth = parent.getControlWidth();
        int visibilityY = parent.contentY(layout.visibilityY);
        int presentationY = parent.contentY(layout.presentationY);

        parent.drawCard(context, layout.visibilityX, visibilityY, layout.visibilityWidth, VISIBILITY_CARD_HEIGHT, true);
        parent.drawCardTitle(context, tr("tt.general.visibility"), tr("tt.general.visibility.help"),
                layout.visibilityX + pad, visibilityY + 12);
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 0, controlWidth,
                "tt.general.enabled", "tt.general.enabled.help");
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 1, controlWidth,
                "tt.general.world", "tt.general.world.help");
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 2, controlWidth,
                "tt.general.tab", "tt.general.tab.help");
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 3, controlWidth,
                "tt.general.chat", "tt.general.chat.help");
        drawSetting(context, layout.visibilityX, layout.visibilityWidth, layout.visibilityY, 4, controlWidth,
                "tt.general.self", "tt.general.self.help");

        parent.drawCard(context, layout.presentationX, presentationY, layout.presentationWidth, PRESENTATION_CARD_HEIGHT, false);
        parent.drawCardTitle(context, tr("tt.general.presentation"), tr("tt.general.presentation.help"),
                layout.presentationX + pad, presentationY + 12);
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 0, controlWidth,
                "tt.general.peak", "tt.general.peak.help");
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 1, controlWidth,
                "tt.general.separator", "tt.general.separator.help");
        drawSetting(context, layout.presentationX, layout.presentationWidth, layout.presentationY, 2, controlWidth,
                "tt.general.position", "tt.general.position.help");
    }

    private void drawSetting(DrawContext context, int cardX, int cardWidth, int cardY,
                             int rowIndex, int controlWidth, String labelKey, String helpKey) {
        AdvancedConfigScreen.SettingRowLayout row = row(cardX, cardWidth, cardY, rowIndex, controlWidth);
        context.drawTextWithShadow(parent.getTextRenderer(), tr(labelKey), row.labelX(), row.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, tr(helpKey), row.labelX(), row.helpY());
    }

    private AdvancedConfigScreen.SettingRowLayout row(int cardX, int cardWidth, int cardY,
                                                       int rowIndex, int controlWidth) {
        return parent.layoutSettingRow(cardX, cardWidth, cardY,
                FIRST_ROW_OFFSET + ROW_SPACING * rowIndex, controlWidth);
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
        Layout layout = layout();
        return Math.max(layout.visibilityY + VISIBILITY_CARD_HEIGHT,
                layout.presentationY + PRESENTATION_CARD_HEIGHT);
    }

    private Layout layout() {
        int gap = parent.getSectionGap();
        int fullWidth = parent.getContentWidth();
        int x = parent.getContentX();
        return new Layout(x, 0, fullWidth, x, VISIBILITY_CARD_HEIGHT + gap, fullWidth);
    }

    private Text stateLabel(boolean enabled) {
        return Text.translatable(enabled ? "tt.state.on" : "tt.state.off");
    }

    private ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
        return current == ConfigManager.SlotPosition.RIGHT
                ? ConfigManager.SlotPosition.LEFT
                : ConfigManager.SlotPosition.RIGHT;
    }

    private String slotPositionKey(ConfigManager.SlotPosition position) {
        return position == ConfigManager.SlotPosition.RIGHT
                ? "tt.position.right"
                : "tt.position.left";
    }

    private ConfigManager.SeparatorMode cycleSeparatorMode(ConfigManager.SeparatorMode current) {
        return switch (current) {
            case ADAPTIVE -> ConfigManager.SeparatorMode.STATIC;
            case STATIC -> ConfigManager.SeparatorMode.OFF;
            case OFF -> ConfigManager.SeparatorMode.ADAPTIVE;
        };
    }

    private String separatorModeKey(ConfigManager.SeparatorMode mode) {
        return switch (mode) {
            case ADAPTIVE -> "tt.separator.adaptive";
            case STATIC -> "tt.separator.static";
            case OFF -> "tt.state.off";
        };
    }

    private static String tr(String key) {
        return I18n.translate(key);
    }

    private void clearPreviewCache() {
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    private record Layout(
            int visibilityX,
            int visibilityY,
            int visibilityWidth,
            int presentationX,
            int presentationY,
            int presentationWidth
    ) {}
}
