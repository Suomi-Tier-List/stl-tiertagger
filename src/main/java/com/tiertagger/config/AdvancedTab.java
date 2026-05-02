package com.tiertagger.config;

import com.tiertagger.net.RankService;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

public class AdvancedTab {
    private static final int SETTINGS_CARD_HEIGHT = 168;
    private static final int ACTIONS_CARD_HEIGHT = 188;
    private static final int FIRST_ROW_OFFSET = 50;
    private static final int ROW_SPACING = 38;

    private final AdvancedConfigScreen parent;

    private TextFieldWidget refreshField;
    private ButtonWidget autoUpdateButton;
    private ButtonWidget customDecorationsButton;

    private int tempRefreshMinutes;
    private boolean tempAutoUpdate;
    private boolean tempShowCustomDecorations;

    public AdvancedTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempRefreshMinutes = cfg.refreshMinutes;
        tempAutoUpdate = ConfigManager.isAutoUpdateEnabled();
        tempShowCustomDecorations = ConfigManager.isShowCustomDecorationsEnabled();
    }

    public void init() {
        Layout layout = layout();
        int controlWidth = Math.min(108, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET + ROW_SPACING, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout decorationsRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET + ROW_SPACING * 2, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.refreshNowOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );

        refreshField = new TextFieldWidget(
                parent.getTextRenderer(),
                refreshRow.controlX(),
                refreshRow.controlY(),
                refreshRow.controlWidth(),
                refreshRow.controlHeight(),
                Text.literal("P\u00E4ivitysv\u00E4li")
        );
        refreshField.setMaxLength(4);
        refreshField.setText(Integer.toString(tempRefreshMinutes));
        refreshField.setChangedListener(value -> {
            try {
                int parsed = Integer.parseInt(value);
                if (parsed > 0 && parsed <= 1440) {
                    tempRefreshMinutes = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        });
        parent.addChild(refreshField);

        autoUpdateButton = ButtonWidget.builder(stateLabel(tempAutoUpdate, "P\u00E4\u00E4ll\u00E4", "Pois"), button -> {
            tempAutoUpdate = !tempAutoUpdate;
            button.setMessage(stateLabel(tempAutoUpdate, "P\u00E4\u00E4ll\u00E4", "Pois"));
        }).dimensions(autoRow.controlX(), autoRow.controlY(), autoRow.controlWidth(), autoRow.controlHeight()).build();
        parent.addChild(autoUpdateButton);

        customDecorationsButton = ButtonWidget.builder(stateLabel(tempShowCustomDecorations, "P\u00E4\u00E4ll\u00E4", "Pois"), button -> {
            tempShowCustomDecorations = !tempShowCustomDecorations;
            button.setMessage(stateLabel(tempShowCustomDecorations, "P\u00E4\u00E4ll\u00E4", "Pois"));
        }).dimensions(decorationsRow.controlX(), decorationsRow.controlY(), decorationsRow.controlWidth(), decorationsRow.controlHeight()).build();
        parent.addChild(customDecorationsButton);

        ButtonWidget refreshNow = ButtonWidget.builder(Text.literal("P\u00E4ivit\u00E4"), ignored -> {
            RankService.getInstance().start();
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendMessage(Text.literal("TierTagger: p\u00E4ivitet\u00E4\u00E4n dataa..."), false);
            }
        }).dimensions(
                refreshNowRow.controlX(),
                refreshNowRow.controlY(),
                refreshNowRow.controlWidth(),
                refreshNowRow.controlHeight()
        ).build();
        parent.addChild(refreshNow);

        ButtonWidget reset = ButtonWidget.builder(Text.literal("Palauta"), ignored -> {
            ConfigManager.resetToDefaults();
            parent.reloadAllTabsFromConfig();
        }).dimensions(
                resetRow.controlX(),
                resetRow.controlY(),
                resetRow.controlWidth(),
                resetRow.controlHeight()
        ).build();
        parent.addChild(reset);

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY,
                layout.clearCacheOffset, layout.actionControlWidth
        );
        ButtonWidget clearCache = ButtonWidget.builder(Text.literal("Tyhjennä välimuisti"), ignored -> {
            com.tiertagger.TierTaggerClient.clearNametagCache();
            if (parent.getClient() != null && parent.getClient().player != null)
                parent.getClient().player.sendMessage(
                        net.minecraft.text.Text.literal("TierTagger: nimikylttien välimuisti tyhjennetty"), false);
        }).dimensions(
                clearCacheRow.controlX(), clearCacheRow.controlY(),
                clearCacheRow.controlWidth(), clearCacheRow.controlHeight()
        ).build();
        parent.addChild(clearCache);
    }

    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int controlWidth = Math.min(108, parent.getControlWidth());
        int pad = parent.getCardPadding();
        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET + ROW_SPACING, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout decorationsRow = parent.layoutSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET + ROW_SPACING * 2, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.refreshNowOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );

        int settingsY = parent.contentY(layout.settingsY);
        int actionsY = parent.contentY(layout.actionsY);

        parent.drawCard(context, layout.settingsX, settingsY, layout.settingsWidth, SETTINGS_CARD_HEIGHT, true);
        parent.drawCardTitle(
                context,
                "P\u00E4ivitykset ja n\u00E4kyvyys",
                "S\u00E4\u00E4d\u00E4 p\u00E4ivityksi\u00E4 ja nimen lis\u00E4koristeita.",
                layout.settingsX + pad,
                settingsY + 12
        );
        context.drawTextWithShadow(parent.getTextRenderer(), "P\u00E4ivitysv\u00E4li (min)", refreshRow.labelX(), refreshRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Virheellinen sy\u00F6te ei korvaa nykyist\u00E4 arvoa.", refreshRow.labelX(), refreshRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Automaattiset p\u00E4ivitykset", autoRow.labelX(), autoRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Hakee uudet tiedot taustalla.", autoRow.labelX(), autoRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "N\u00E4yt\u00E4 custom-koristeet", decorationsRow.labelX(), decorationsRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Piilottaa suffixit ja kuvat. Tierit ja ikonit s\u00E4ilyv\u00E4t.", decorationsRow.labelX(), decorationsRow.helpY());

        parent.drawCard(context, layout.actionsX, actionsY, layout.actionsWidth, layout.actionsHeight, false);
        parent.drawCardTitle(context, "Toiminnot", "P\u00E4ivit\u00E4 data tai palauta asetukset.", layout.actionsX + pad, actionsY + 12);
        context.drawTextWithShadow(parent.getTextRenderer(), "P\u00E4ivit\u00E4 tiedot nyt", refreshNowRow.labelX(), refreshNowRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "K\u00E4ynnist\u00E4\u00E4 uuden haun heti.", refreshNowRow.labelX(), refreshNowRow.helpY());
        context.drawTextWithShadow(parent.getTextRenderer(), "Palauta oletukset", resetRow.labelX(), resetRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Palauttaa kaikki asetukset oletusarvoihin.", resetRow.labelX(), resetRow.helpY());

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY,
                layout.clearCacheOffset, layout.actionControlWidth
        );
        context.drawTextWithShadow(parent.getTextRenderer(), "Nimikylttien v\u00E4limuisti",
                clearCacheRow.labelX(), clearCacheRow.labelY(), parent.getPrimaryTextColor());
        parent.drawMutedText(context, "Pakottaa nimitagien uudelleenlaskennan.",
                clearCacheRow.labelX(), clearCacheRow.helpY());

        parent.drawDangerText(context, "Palautus ottaa custom-koristeet takaisin k\u00E4ytt\u00F6\u00F6n.", layout.actionsX + pad, actionsY + layout.dangerOffset);
    }

    public void save() {
        var cfg = ConfigManager.get();
        cfg.refreshMinutes = tempRefreshMinutes;
        cfg.autoUpdate = tempAutoUpdate;
        cfg.showCustomDecorations = tempShowCustomDecorations;
    }

    public int getContentHeight() {
        Layout layout = layout();
        return Math.max(layout.settingsY + SETTINGS_CARD_HEIGHT, layout.actionsY + layout.actionsHeight);
    }

    private Layout layout() {
        int gap = parent.getSectionGap();
        int fullWidth = parent.getContentWidth();

        if (parent.isNarrowLayout()) {
            int actionControlWidth = Math.min(104, Math.max(86, fullWidth - parent.getCardPadding() * 2 - 96));
            int resetOffset = FIRST_ROW_OFFSET + ROW_SPACING;
            return new Layout(
                    parent.getContentX(),
                    0,
                    fullWidth,
                    parent.getContentX(),
                    SETTINGS_CARD_HEIGHT + gap,
                    fullWidth,
                    actionControlWidth,
                    FIRST_ROW_OFFSET,
                    resetOffset,
                    ACTIONS_CARD_HEIGHT,
                    170
            );
        }

        int settingsWidth = Math.max(280, (fullWidth - gap) * 58 / 100);
        int actionsWidth = fullWidth - settingsWidth - gap;
        int actionControlWidth = Math.min(104, Math.max(86, actionsWidth - parent.getCardPadding() * 2 - 96));
        boolean stackedActions = parent.useStackedSettingRowLayout(actionsWidth, actionControlWidth);
        int refreshNowOffset = FIRST_ROW_OFFSET;
        int resetOffset = stackedActions ? refreshNowOffset + parent.getStackedRowHeight() + 10 : FIRST_ROW_OFFSET + ROW_SPACING;
        int clearCacheOffset = stackedActions ? resetOffset + parent.getStackedRowHeight() + 10 : resetOffset + ROW_SPACING;
        int actionsHeight = stackedActions ? clearCacheOffset + parent.getStackedRowHeight() + 40 : ACTIONS_CARD_HEIGHT;
        int dangerOffset = stackedActions ? clearCacheOffset + parent.getStackedRowHeight() + 16 : 170;
        return new Layout(
                parent.getContentX(),
                0,
                settingsWidth,
                parent.getContentX() + settingsWidth + gap,
                0,
                actionsWidth,
                actionControlWidth,
                refreshNowOffset,
                resetOffset,
                clearCacheOffset,
                actionsHeight,
                dangerOffset
        );
    }

    private Text stateLabel(boolean enabled, String onText, String offText) {
        return Text.literal(enabled ? onText : offText);
    }

    private record Layout(
            int settingsX,
            int settingsY,
            int settingsWidth,
            int actionsX,
            int actionsY,
            int actionsWidth,
            int actionControlWidth,
            int refreshNowOffset,
            int resetOffset,
            int clearCacheOffset,
            int actionsHeight,
            int dangerOffset
    ) {
    }
}
