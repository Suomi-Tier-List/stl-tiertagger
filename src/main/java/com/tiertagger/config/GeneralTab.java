package com.tiertagger.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public class GeneralTab {
    private static final int PRIMARY_CARD_HEIGHT = 244;
    private static final int SECONDARY_CARD_HEIGHT = 60;
    private static final int PRIMARY_ROW_OFFSET = 50;
    private static final int SECONDARY_ROW_OFFSET = 24;
    private static final int ROW_SPACING = 38;

    private final AdvancedConfigScreen parent;

    private TextFieldWidget drawDistanceField;
    private ButtonWidget showSelfButton;
    private ButtonWidget enabledButton;
    private net.minecraft.client.gui.widget.ButtonWidget separatorButton;
    private net.minecraft.client.gui.widget.ButtonWidget peakButton;
    private net.minecraft.client.gui.widget.ButtonWidget slotAButton;
    private net.minecraft.client.gui.widget.ButtonWidget slotBButton;

    private double tempDrawDistance;
    private boolean tempShowSelf;
    private boolean tempEnabled;
    private boolean tempSeparatorAdaptive;
    private boolean tempShowPeak;
    private ConfigManager.SlotPosition tempSlotA;
    private ConfigManager.SlotPosition tempSlotB;

    public GeneralTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempDrawDistance = cfg.drawDistanceBlocks;
        tempShowSelf = cfg.showSelf == null || cfg.showSelf;
        tempEnabled = !ConfigManager.isDisabled();
        tempSeparatorAdaptive = ConfigManager.isSeparatorAdaptive();
        tempShowPeak          = ConfigManager.isShowPeakInNametag();
        tempSlotA             = ConfigManager.getSlotAPosition();
        tempSlotB             = ConfigManager.getSlotBPosition();
    }

    public void init() {
        Layout layout = layout();
        int controlWidth = parent.getControlWidth();
        AdvancedConfigScreen.SettingRowLayout enabledRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout distanceRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING, controlWidth
        );

        enabledButton = ButtonWidget.builder(stateLabel(tempEnabled, "Päällä", "Pois"), button -> {
            tempEnabled = !tempEnabled;
            button.setMessage(stateLabel(tempEnabled, "Päällä", "Pois"));
        }).dimensions(enabledRow.controlX(), enabledRow.controlY(), enabledRow.controlWidth(), enabledRow.controlHeight()).build();
        parent.addChild(enabledButton);

        drawDistanceField = new TextFieldWidget(
                parent.getTextRenderer(),
                distanceRow.controlX(),
                distanceRow.controlY(),
                distanceRow.controlWidth(),
                distanceRow.controlHeight(),
                Text.literal("Piirtoeтäisyys")
        );
        drawDistanceField.setMaxLength(6);
        drawDistanceField.setText(trimmedNumber(tempDrawDistance));
        drawDistanceField.setChangedListener(value -> {
            try {
                double parsed = Double.parseDouble(value);
                if (parsed > 0 && parsed <= 512) {
                    tempDrawDistance = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        });
        parent.addChild(drawDistanceField);

        AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, controlWidth);
        AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, controlWidth);
        AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, controlWidth);
        AdvancedConfigScreen.SettingRowLayout slotBRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 5, controlWidth);

        separatorButton = ButtonWidget.builder(stateLabel(tempSeparatorAdaptive, "Adaptiivinen", "Staattinen"), button -> {
            tempSeparatorAdaptive = !tempSeparatorAdaptive;
            button.setMessage(stateLabel(tempSeparatorAdaptive, "Adaptiivinen", "Staattinen"));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(separatorRow.controlX(), separatorRow.controlY(), separatorRow.controlWidth(), separatorRow.controlHeight()).build();
        parent.addChild(separatorButton);

        peakButton = ButtonWidget.builder(stateLabel(tempShowPeak, "Päällä", "Pois"), button -> {
            tempShowPeak = !tempShowPeak;
            button.setMessage(stateLabel(tempShowPeak, "Päällä", "Pois"));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(peakRow.controlX(), peakRow.controlY(), peakRow.controlWidth(), peakRow.controlHeight()).build();
        parent.addChild(peakButton);

        slotAButton = ButtonWidget.builder(Text.literal(tempSlotA.name()), button -> {
            tempSlotA = cyclePosition(tempSlotA);
            button.setMessage(Text.literal(tempSlotA.name()));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(slotARow.controlX(), slotARow.controlY(), slotARow.controlWidth(), slotARow.controlHeight()).build();
        parent.addChild(slotAButton);

        slotBButton = ButtonWidget.builder(Text.literal(tempSlotB.name()), button -> {
            tempSlotB = cyclePosition(tempSlotB);
            button.setMessage(Text.literal(tempSlotB.name()));
            com.tiertagger.TierTaggerClient.clearNametagCache();
        }).dimensions(slotBRow.controlX(), slotBRow.controlY(), slotBRow.controlWidth(), slotBRow.controlHeight()).build();
        parent.addChild(slotBButton);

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
        AdvancedConfigScreen.SettingRowLayout distanceRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING, parent.getControlWidth()
        );
        AdvancedConfigScreen.SettingRowLayout selfRow = parent.layoutAdaptiveSettingRow(
                layout.secondaryX, layout.secondaryWidth, layout.secondaryY, SECONDARY_ROW_OFFSET, parent.getControlWidth()
        );

        int primaryY = parent.contentY(layout.primaryY);
        int secondaryY = parent.contentY(layout.secondaryY);

        parent.drawCard(context, layout.primaryX, primaryY, layout.primaryWidth, PRIMARY_CARD_HEIGHT, true);
        parent.drawCardTitle(context, "Perusasetukset", "Yleisimmät valinnat samassa paikassa.", layout.primaryX + pad, primaryY + 12);
        context.drawTextWithShadow(parent.getTextRenderer(), "Modin tila", enabledRow.labelX(), enabledRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Ottaa tier-tagit käyttöön tai pois käytöstä.", enabledRow.labelX(), enabledRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Piirtoeтäisyys", distanceRow.labelX(), distanceRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Viimeisin kelvollinen arvo säilyy.", distanceRow.labelX(), distanceRow.helpY());

        AdvancedConfigScreen.SettingRowLayout separatorRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 2, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout peakRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 3, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout slotARow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 4, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout slotBRow = parent.layoutSettingRow(
                layout.primaryX, layout.primaryWidth, layout.primaryY, PRIMARY_ROW_OFFSET + ROW_SPACING * 5, parent.getControlWidth());

        context.drawTextWithShadow(parent.getTextRenderer(), "Erotin väri", separatorRow.labelX(), separatorRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Adaptiivinen = tierväri, Staattinen = harmaa.", separatorRow.labelX(), separatorRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Näytä huipputieri", peakRow.labelX(), peakRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Lisää paras koskaan nähty tieri nimikylttiin.", peakRow.labelX(), peakRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Slot A sijainti", slotARow.labelX(), slotARow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Valitun kitin tieri: LEFT / RIGHT / OFF.", slotARow.labelX(), slotARow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Slot B sijainti", slotBRow.labelX(), slotBRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Paras kokonaistieri: LEFT / RIGHT / OFF.", slotBRow.labelX(), slotBRow.helpY());

        parent.drawCard(context, layout.secondaryX, secondaryY, layout.secondaryWidth, layout.secondaryHeight, false);
        context.drawTextWithShadow(parent.getTextRenderer(), "Näytä oma nimikyltti", selfRow.labelX(), selfRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Vaikuttaa vain omaan näkymääsi.", selfRow.labelX(), selfRow.helpY());
    }

    public void save() {
        var cfg = ConfigManager.get();
        cfg.drawDistanceBlocks = tempDrawDistance;
        cfg.showSelf = tempShowSelf;
        ConfigManager.setDisabled(!tempEnabled);
        ConfigManager.setSeparatorAdaptive(tempSeparatorAdaptive);
        ConfigManager.setShowPeakInNametag(tempShowPeak);
        ConfigManager.setSlotAPosition(tempSlotA);
        ConfigManager.setSlotBPosition(tempSlotB);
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

    private String trimmedNumber(double value) {
        if (value == (long) value) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    private ConfigManager.SlotPosition cyclePosition(ConfigManager.SlotPosition current) {
        return switch (current) {
            case LEFT  -> ConfigManager.SlotPosition.RIGHT;
            case RIGHT -> ConfigManager.SlotPosition.OFF;
            case OFF   -> ConfigManager.SlotPosition.LEFT;
        };
    }

    private record Layout(int primaryX, int primaryY, int primaryWidth, int secondaryX, int secondaryY, int secondaryWidth, int secondaryHeight) {
    }
}
