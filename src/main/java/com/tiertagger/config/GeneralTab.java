package com.tiertagger.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class GeneralTab {
    private static final int PRIMARY_CARD_HEIGHT = 244;
    private static final int SECONDARY_CARD_HEIGHT = 60;
    private static final int PRIMARY_ROW_OFFSET = 50;
    private static final int SECONDARY_ROW_OFFSET = 24;
    private static final int ROW_SPACING = 38;

    private final AdvancedConfigScreen parent;

    private ButtonWidget showSelfButton;
    private ButtonWidget enabledButton;
    private net.minecraft.client.gui.widget.ButtonWidget separatorButton;
    private net.minecraft.client.gui.widget.ButtonWidget peakButton;
    private net.minecraft.client.gui.widget.ButtonWidget slotAButton;
    private net.minecraft.client.gui.widget.ButtonWidget showTabTiersButton;

    private boolean tempShowSelf;
    private boolean tempEnabled;
    private ConfigManager.SeparatorMode tempSeparatorMode;
    private boolean tempShowPeak;
    private ConfigManager.SlotPosition tempSlotA;
    private boolean tempShowTabTiers;

    public GeneralTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempShowSelf = cfg.showSelf == null || cfg.showSelf;
        tempEnabled = !ConfigManager.isDisabled();
        tempSeparatorMode = ConfigManager.getSeparatorMode();
        tempShowPeak          = ConfigManager.isShowPeakInNametag();
        tempSlotA             = ConfigManager.getSlotAPosition();
        tempShowTabTiers      = ConfigManager.isShowTabTiers();
    }

    public void init() {
        Layout layout = layout();
        int controlWidth = parent.getControlWidth();
        AdvancedConfigScreen.SettingRowLayout enabledRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET, controlWidth
        );

        enabledButton = ButtonWidget.builder(stateLabel(tempEnabled, "Päällä", "Pois"), button -> {
            tempEnabled = !tempEnabled;
            button.setMessage(stateLabel(tempEnabled, "Päällä", "Pois"));
        }).dimensions(enabledRow.controlX(), enabledRow.controlY(), enabledRow.controlWidth(), enabledRow.controlHeight()).build();
        parent.addChild(enabledButton);

        AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING, controlWidth);
        AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, controlWidth);
        AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, controlWidth);

        separatorButton = ButtonWidget.builder(Text.literal(separatorModeLabel(tempSeparatorMode)), button -> {
            tempSeparatorMode = cycleSeparatorMode(tempSeparatorMode);
            button.setMessage(Text.literal(separatorModeLabel(tempSeparatorMode)));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(separatorRow.controlX(), separatorRow.controlY(), separatorRow.controlWidth(), separatorRow.controlHeight()).build();
        parent.addChild(separatorButton);

        peakButton = ButtonWidget.builder(stateLabel(tempShowPeak, "Päällä", "Pois"), button -> {
            tempShowPeak = !tempShowPeak;
            button.setMessage(stateLabel(tempShowPeak, "Päällä", "Pois"));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(peakRow.controlX(), peakRow.controlY(), peakRow.controlWidth(), peakRow.controlHeight()).build();
        parent.addChild(peakButton);

        slotAButton = ButtonWidget.builder(Text.literal(slotPositionLabel(tempSlotA)), button -> {
            tempSlotA = cyclePosition(tempSlotA);
            button.setMessage(Text.literal(slotPositionLabel(tempSlotA)));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(slotARow.controlX(), slotARow.controlY(), slotARow.controlWidth(), slotARow.controlHeight()).build();
        parent.addChild(slotAButton);

        AdvancedConfigScreen.SettingRowLayout showTabTiersRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, controlWidth);
        showTabTiersButton = ButtonWidget.builder(stateLabel(tempShowTabTiers, "Päällä", "Pois"), button -> {
            tempShowTabTiers = !tempShowTabTiers;
            button.setMessage(stateLabel(tempShowTabTiers, "Päällä", "Pois"));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(showTabTiersRow.controlX(), showTabTiersRow.controlY(), showTabTiersRow.controlWidth(), showTabTiersRow.controlHeight()).build();
        parent.addChild(showTabTiersButton);

        AdvancedConfigScreen.SettingRowLayout selfRow = parent.layoutAdaptiveSettingRow(
                layout.secondaryX, layout.secondaryWidth, layout.secondaryY, SECONDARY_ROW_OFFSET, controlWidth
        );
        showSelfButton = ButtonWidget.builder(stateLabel(tempShowSelf, "Kyllä", "Ei"), button -> {
            tempShowSelf = !tempShowSelf;
            button.setMessage(stateLabel(tempShowSelf, "Kyllä", "Ei"));
        }).dimensions(selfRow.controlX(), selfRow.controlY(), selfRow.controlWidth(), selfRow.controlHeight()).build();
        parent.addChild(showSelfButton);
    }

    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int pad = parent.getCardPadding();
        AdvancedConfigScreen.SettingRowLayout enabledRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET, parent.getControlWidth()
        );
        AdvancedConfigScreen.SettingRowLayout selfRow = parent.layoutAdaptiveSettingRow(
                layout.secondaryX, layout.secondaryWidth, layout.secondaryY, SECONDARY_ROW_OFFSET, parent.getControlWidth()
        );

        int primaryY = parent.contentY(layout.primaryY);
        int secondaryY = parent.contentY(layout.secondaryY);

        parent.drawCard(context, layout.primaryX, primaryY, layout.primaryWidth, PRIMARY_CARD_HEIGHT, true);
        parent.drawCardTitle(context, "Perusasetukset", "Yleisimmät asetukset.", layout.primaryX + pad, primaryY + 12);
        context.drawTextWithShadow(parent.getTextRenderer(), "Modin tila", enabledRow.labelX(), enabledRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Ottaa tier taggerin käyttöön tai pois käytöstä.", enabledRow.labelX(), enabledRow.helpY());

        AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, parent.getControlWidth());

        context.drawTextWithShadow(parent.getTextRenderer(), "Erotin väri", separatorRow.labelX(), separatorRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Adaptiivinen, Staattinen, Pois", separatorRow.labelX(), separatorRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Näytä peak tieri", peakRow.labelX(), peakRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Näyttää pelaajan peak tierin nimikyltissä.", peakRow.labelX(), peakRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Sijainti", slotARow.labelX(), slotARow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Tierin sijainti: Vasen tai Oikea.", slotARow.labelX(), slotARow.helpY());

        AdvancedConfigScreen.SettingRowLayout showTabTiersRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, parent.getControlWidth());
        context.drawTextWithShadow(parent.getTextRenderer(), "Tabin tierit", showTabTiersRow.labelX(), showTabTiersRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Näyttää tierit tab-listassa.", showTabTiersRow.labelX(), showTabTiersRow.helpY());

        parent.drawCard(context, layout.secondaryX, secondaryY, layout.secondaryWidth, layout.secondaryHeight, false);
        context.drawTextWithShadow(parent.getTextRenderer(), "Näytä oma nimikyltti", selfRow.labelX(), selfRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Vaikuttaa vain omaan näkymääsi.", selfRow.labelX(), selfRow.helpY());
    }

    public void save() {
        var cfg = ConfigManager.get();
        cfg.showSelf = tempShowSelf;
        ConfigManager.setDisabled(!tempEnabled);
        ConfigManager.setSeparatorMode(tempSeparatorMode);
        ConfigManager.setShowPeakInNametag(tempShowPeak);
        ConfigManager.setSlotAPosition(tempSlotA);
        ConfigManager.setShowTabTiers(tempShowTabTiers);
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    public int getContentHeight() {
        Layout layout = layout();
        return Math.max(layout.primaryY + PRIMARY_CARD_HEIGHT, layout.secondaryY + layout.secondaryHeight);
    }

    private Layout layout() {
        int gap = parent.getSectionGap();
        int fullWidth = parent.getContentWidth();
        int controlWidth = parent.getControlWidth();

        if (parent.isNarrowLayout()) {
            int secondaryHeight = parent.useStackedSettingRowLayout(fullWidth, controlWidth)
                    ? SECONDARY_ROW_OFFSET + parent.getStackedRowHeight() + 12
                    : SECONDARY_CARD_HEIGHT;
            return new Layout(
                    parent.getContentX(),
                    0,
                    fullWidth,
                    parent.getContentX(),
                    PRIMARY_CARD_HEIGHT + gap,
                    fullWidth,
                    secondaryHeight
            );
        }

        int primaryWidth = Math.max(250, (fullWidth - gap) * 58 / 100);
        int secondaryWidth = fullWidth - primaryWidth - gap;
        int secondaryHeight = parent.useStackedSettingRowLayout(secondaryWidth, controlWidth)
                ? SECONDARY_ROW_OFFSET + parent.getStackedRowHeight() + 12
                : SECONDARY_CARD_HEIGHT;
        return new Layout(
                parent.getContentX(),
                0,
                primaryWidth,
                parent.getContentX() + primaryWidth + gap,
                0,
                secondaryWidth,
                secondaryHeight
        );
    }

    private Text stateLabel(boolean enabled, String onText, String offText) {
        return Text.literal(enabled ? onText : offText);
    }

    private ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
        return switch (current) {
            case LEFT, OFF -> ConfigManager.SlotPosition.RIGHT;
            case RIGHT     -> ConfigManager.SlotPosition.LEFT;
        };
    }

    private String slotPositionLabel(ConfigManager.SlotPosition pos) {
        return switch (pos) {
            case LEFT, OFF -> "Vasen";
            case RIGHT     -> "Oikea";
        };
    }

    private ConfigManager.SeparatorMode cycleSeparatorMode(ConfigManager.SeparatorMode current) {
        return switch (current) {
            case ADAPTIVE -> ConfigManager.SeparatorMode.STATIC;
            case STATIC   -> ConfigManager.SeparatorMode.OFF;
            case OFF      -> ConfigManager.SeparatorMode.ADAPTIVE;
        };
    }

    private String separatorModeLabel(ConfigManager.SeparatorMode mode) {
        return switch (mode) {
            case ADAPTIVE -> "Adaptiivinen";
            case STATIC   -> "Staattinen";
            case OFF      -> "Pois";
        };
    }

    private record Layout(int primaryX, int primaryY, int primaryWidth, int secondaryX, int secondaryY, int secondaryWidth, int secondaryHeight) {
    }
}
