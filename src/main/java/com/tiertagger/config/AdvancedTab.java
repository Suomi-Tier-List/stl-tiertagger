package com.tiertagger.config;

import com.tiertagger.net.RankService;
import com.tiertagger.ui.StudioTheme;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

public class AdvancedTab {
    private static final int SECTION_HEADER_OFFSET = 28;
    private static final int ROW_SPACING = 34;
    private static final int STACKED_ROW_SPACING = 46;
    private static final int NUMERIC_WIDTH = 64;
    private static final int TOGGLE_WIDTH = 36;

    private final AdvancedConfigScreen parent;

    private EditBox refreshField;
    private int tempRefreshMinutes;
    private boolean tempAutoUpdate;

    public AdvancedTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempRefreshMinutes = cfg.refreshMinutes;
        tempAutoUpdate = ConfigManager.isAutoUpdateEnabled();
    }

    public void init() {
        Layout layout = layout();
        int x = parent.getContentX();
        int width = parent.getContentWidth();

        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.settingsY, SECTION_HEADER_OFFSET, NUMERIC_WIDTH
        );
        refreshField = new EditBox(
                parent.getFont(),
                refreshRow.controlX() + 4,
                refreshRow.controlY() + 3,
                refreshRow.controlWidth() - 8,
                12,
                Component.translatable("tt.advanced.refresh_interval")
        );
        refreshField.setMaxLength(4);
        refreshField.setValue(Integer.toString(tempRefreshMinutes));
        refreshField.setCentered(true);
        refreshField.setBordered(false);
        refreshField.setResponder(value -> {
            try {
                int parsed = Integer.parseInt(value);
                if (parsed > 0 && parsed <= 1440) {
                    tempRefreshMinutes = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
            parent.markDirty();
        });
        parent.addChild(refreshField);

        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.settingsY, layout.autoUpdateOffset, TOGGLE_WIDTH
        );
        parent.addAnimatedToggle("advanced.auto_update", () -> tempAutoUpdate, () -> {
            tempAutoUpdate = !tempAutoUpdate;
            parent.markDirty();
        }, autoRow.controlX(), autoRow.controlY(), autoRow.controlWidth(), autoRow.controlHeight());

        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, SECTION_HEADER_OFFSET, layout.actionControlWidth
        );
        parent.addThemedButton(Component.translatable("tt.action.refresh"), ignored -> {
            RankService.getInstance().refreshNow();
            parent.showToast(tr("tt.toast.refreshing"), false);
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.refreshing"));
            }
        }, refreshNowRow.controlX(), refreshNowRow.controlY(),
                refreshNowRow.controlWidth(), refreshNowRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, layout.clearCacheOffset, layout.actionControlWidth
        );
        parent.addThemedButton(Component.translatable("tt.action.clear_cache"), ignored -> {
            com.tiertagger.TierTaggerClient.clearNametagCache();
            parent.showToast(tr("tt.toast.cache_cleared"), false);
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.cache_cleared"));
            }
        }, clearCacheRow.controlX(), clearCacheRow.controlY(),
                clearCacheRow.controlWidth(), clearCacheRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );
        parent.addThemedButton(Component.translatable("tt.action.reset"), ignored -> {
            ConfigManager.resetToDefaults();
            RankService.getInstance().reschedule();
            parent.reloadAllTabsFromConfig();
            parent.showToast(tr("tt.toast.reset"), false);
        }, resetRow.controlX(), resetRow.controlY(),
                resetRow.controlWidth(), resetRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.DANGER, () -> false);
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int x = parent.getContentX();
        int width = parent.getContentWidth();

        parent.drawSectionHeader(context, tr("tt.advanced.title"), tr("tt.advanced.help"),
                x, parent.contentY(layout.settingsY));

        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.settingsY, SECTION_HEADER_OFFSET, NUMERIC_WIDTH
        );
        context.text(parent.getFont(), tr("tt.advanced.refresh_minutes"),
                refreshRow.labelX(), refreshRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.refresh_minutes.help"), refreshRow, x, width);

        boolean validRefresh = isValidRefreshInput(refreshField != null ? refreshField.getValue() : "");
        parent.drawTextField(context, refreshField, validRefresh);

        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.settingsY, layout.autoUpdateOffset, TOGGLE_WIDTH
        );
        context.text(parent.getFont(), tr("tt.advanced.auto_update"),
                autoRow.labelX(), autoRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.auto_update.help"), autoRow, x, width);

        // Live RankService status pill
        int statusY = parent.contentY(layout.statusY);
        RankService.SyncStatus status = RankService.getInstance().getSyncStatus();
        String statusText = status.refreshInProgress()
                ? tr("tt.advanced.sync_active")
                : I18n.get("tt.advanced.sync_summary", status.loadedPlayerCount());
        int dotColor = status.refreshInProgress() ? StudioTheme.ACCENT : StudioTheme.TEXT_SUCCESS;
        StudioTheme.drawRoundedPanel(context, x, statusY, width, 20, 3, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        context.fill(x + 8, statusY + 8, x + 12, statusY + 12, dotColor);
        context.text(parent.getFont(), statusText, x + 18, statusY + 6, StudioTheme.TEXT_SECONDARY, false);

        parent.drawSectionDivider(context, x, parent.contentY(layout.dividerY), width);

        parent.drawSectionHeader(context, tr("tt.advanced.actions"), tr("tt.advanced.actions.help"),
                x, parent.contentY(layout.actionsY));

        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, SECTION_HEADER_OFFSET, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.refresh_now"),
                refreshNowRow.labelX(), refreshNowRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.refresh_now.help"), refreshNowRow, x, width);

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, layout.clearCacheOffset, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.cache"),
                clearCacheRow.labelX(), clearCacheRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.cache.help"), clearCacheRow, x, width);

        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                x, width, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.reset"),
                resetRow.labelX(), resetRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.reset.help"), resetRow, x, width);

        parent.drawDangerText(context, tr("tt.advanced.danger_help"),
                x, parent.contentY(layout.totalHeight - 12));
    }

    public void save() {
        var cfg = ConfigManager.get();
        boolean refreshIntervalChanged = cfg.refreshMinutes != tempRefreshMinutes;
        cfg.refreshMinutes = tempRefreshMinutes;
        cfg.autoUpdate = tempAutoUpdate;
        if (refreshIntervalChanged) {
            RankService.getInstance().reschedule();
        }
    }

    public int getContentHeight() {
        return layout().totalHeight;
    }

    private Layout layout() {
        int width = parent.getContentWidth();
        int settingsY = 2;
        boolean stackedRefresh = parent.useStackedSettingRowLayout(width, NUMERIC_WIDTH);
        int autoUpdateOffset = SECTION_HEADER_OFFSET + (stackedRefresh ? STACKED_ROW_SPACING : ROW_SPACING);
        int statusY = settingsY + autoUpdateOffset + ROW_SPACING;
        int dividerY = statusY + 28;
        int actionsY = dividerY + 12;

        int actionControlWidth = Math.min(126, Math.max(96, width / 3));
        boolean stackedActions = parent.useStackedSettingRowLayout(width, actionControlWidth);
        int step = stackedActions ? STACKED_ROW_SPACING : ROW_SPACING;
        int clearCacheOffset = SECTION_HEADER_OFFSET + step;
        int resetOffset = clearCacheOffset + step;
        int totalHeight = actionsY + resetOffset + step + 16;
        return new Layout(settingsY, autoUpdateOffset, statusY, dividerY, actionsY,
                actionControlWidth, clearCacheOffset, resetOffset, totalHeight);
    }

    private static boolean isValidRefreshInput(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 && parsed <= 1440;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static String tr(String key) {
        return Objects.requireNonNull(I18n.get(key));
    }

    private record Layout(
            int settingsY,
            int autoUpdateOffset,
            int statusY,
            int dividerY,
            int actionsY,
            int actionControlWidth,
            int clearCacheOffset,
            int resetOffset,
            int totalHeight
    ) {}
}
