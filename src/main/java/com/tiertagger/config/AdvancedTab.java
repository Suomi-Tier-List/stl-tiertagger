package com.tiertagger.config;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.net.RankService;
import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

public class AdvancedTab {
    private static final int SETTINGS_CARD_HEIGHT = 136;
    private static final int SYNC_STATUS_CARD_HEIGHT = 92;
    private static final int ACTIONS_CARD_HEIGHT = 178;
    private static final int FIRST_ROW_OFFSET = 42;
    private static final int ROW_SPACING = 38;
    private static final long RESET_CONFIRM_WINDOW_MS = 4500L;

    private final AdvancedConfigScreen parent;

    private EditBox refreshField;
    private Button resetButton;

    private int tempRefreshMinutes;
    private boolean tempAutoUpdate;
    private boolean refreshInputValid = true;
    private long resetConfirmUntilMs;

    public AdvancedTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempRefreshMinutes = cfg.refreshMinutes;
        tempAutoUpdate = ConfigManager.isAutoUpdateEnabled();
        refreshInputValid = true;
        resetConfirmUntilMs = 0L;
    }

    public boolean willChangeRefreshInterval() {
        return ConfigManager.get().refreshMinutes != tempRefreshMinutes;
    }

    public void init() {
        Layout layout = layout();
        int controlWidth = Math.min(84, parent.getControlWidth());
        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, layout.autoUpdateOffset, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.refreshNowOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.clearCacheOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );

        refreshField = new EditBox(
                parent.getFont(),
                refreshRow.controlX(),
                refreshRow.controlY(),
                refreshRow.controlWidth(),
                refreshRow.controlHeight(),
                Component.translatable("tt.advanced.refresh_interval")
        );
        refreshField.setMaxLength(4);
        refreshField.setBordered(false);
        refreshField.setValue(Integer.toString(tempRefreshMinutes));
        refreshField.setCentered(true);
        refreshField.setResponder(value -> {
            refreshInputValid = false;
            try {
                int parsed = Integer.parseInt(value.trim());
                if (parsed >= 1 && parsed <= 1440) {
                    tempRefreshMinutes = parsed;
                    refreshInputValid = true;
                }
            } catch (NumberFormatException ignored) {
            }
            parent.markDirty(AdvancedConfigScreen.Tab.ADVANCED);
        });
        parent.addChild(refreshField);

        parent.addThemedButton(stateLabel(tempAutoUpdate), button -> {
            tempAutoUpdate = !tempAutoUpdate;
            button.setMessage(stateLabel(tempAutoUpdate));
            parent.markDirty(AdvancedConfigScreen.Tab.ADVANCED);
        }, autoRow.controlX(), autoRow.controlY(), autoRow.controlWidth(), autoRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.TOGGLE, () -> tempAutoUpdate);

        parent.addThemedButton(Component.translatable("tt.action.refresh"), ignored -> {
            resetConfirmUntilMs = 0L;
            RankService.getInstance().refreshNow();
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.refreshing"));
            }
        },
                refreshNowRow.controlX(), refreshNowRow.controlY(),
                refreshNowRow.controlWidth(), refreshNowRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        parent.addThemedButton(Component.translatable("tt.action.clear_cache"), ignored -> {
            resetConfirmUntilMs = 0L;
            TierTaggerClient.clearNametagCache();
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.cache_cleared"));
            }
        },
                clearCacheRow.controlX(), clearCacheRow.controlY(),
                clearCacheRow.controlWidth(), clearCacheRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        resetButton = parent.addThemedButton(Component.translatable("tt.action.reset"), button -> {
            long now = System.currentTimeMillis();
            if (now < resetConfirmUntilMs) {
                resetConfirmUntilMs = 0L;
                ConfigManager.resetToDefaults();
                RankService.getInstance().reschedule();
                TierTaggerClient.clearNametagCache();
                parent.reloadAllTabsFromConfig();
            } else {
                resetConfirmUntilMs = now + RESET_CONFIRM_WINDOW_MS;
                button.setMessage(Component.translatable("tt.action.reset_confirm"));
            }
        },
                resetRow.controlX(), resetRow.controlY(),
                resetRow.controlWidth(), resetRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.DANGER, () -> false);
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (resetButton != null && resetConfirmUntilMs > 0L && System.currentTimeMillis() >= resetConfirmUntilMs) {
            resetConfirmUntilMs = 0L;
            resetButton.setMessage(Component.translatable("tt.action.reset"));
        }

        Layout layout = layout();
        int controlWidth = Math.min(84, parent.getControlWidth());
        int pad = parent.getCardPadding();
        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, FIRST_ROW_OFFSET, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                layout.settingsX, layout.settingsWidth, layout.settingsY, layout.autoUpdateOffset, controlWidth
        );
        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.refreshNowOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.clearCacheOffset, layout.actionControlWidth
        );
        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                layout.actionsX, layout.actionsWidth, layout.actionsY, layout.resetOffset, layout.actionControlWidth
        );

        int settingsY = parent.contentY(layout.settingsY);
        int statusY = parent.contentY(layout.statusY);
        int actionsY = parent.contentY(layout.actionsY);

        parent.drawCard(context, layout.settingsX, settingsY, layout.settingsWidth, layout.settingsHeight, false);
        parent.drawCardTitle(context, tr("tt.advanced.title"), tr("tt.advanced.help"),
                layout.settingsX + pad, settingsY + 10);

        context.text(parent.getFont(), tr("tt.advanced.refresh_minutes"),
                refreshRow.labelX(), refreshRow.labelY(), parent.getPrimaryTextColor());
        if (refreshInputValid) {
            parent.drawSettingHelp(context, tr("tt.advanced.refresh_minutes.help"), refreshRow,
                    layout.settingsX, layout.settingsWidth);
        } else {
            context.text(parent.getFont(), tr("tt.advanced.refresh_invalid"),
                    refreshRow.labelX(), refreshRow.helpY(), OverlayTheme.TEXT_DANGER, false);
        }
        if (refreshField != null) {
            parent.drawTextField(context, refreshField, refreshInputValid);
        }

        context.text(parent.getFont(), tr("tt.advanced.auto_update"),
                autoRow.labelX(), autoRow.labelY(), parent.getPrimaryTextColor());
        parent.drawSettingHelp(context, tr("tt.advanced.auto_update.help"), autoRow,
                layout.settingsX, layout.settingsWidth);

        drawSyncStatusCard(context, layout.statusX, statusY, layout.statusWidth, SYNC_STATUS_CARD_HEIGHT, pad);

        parent.drawCard(context, layout.actionsX, actionsY, layout.actionsWidth, layout.actionsHeight, false);
        parent.drawCardTitle(context, tr("tt.advanced.actions"), tr("tt.advanced.actions.help"),
                layout.actionsX + pad, actionsY + 10);

        context.text(parent.getFont(), tr("tt.advanced.refresh_now"),
                refreshNowRow.labelX(), refreshNowRow.labelY(), parent.getPrimaryTextColor());
        parent.drawSettingHelp(context, tr("tt.advanced.refresh_now.help"), refreshNowRow,
                layout.actionsX, layout.actionsWidth);

        context.text(parent.getFont(), tr("tt.advanced.cache"),
                clearCacheRow.labelX(), clearCacheRow.labelY(), parent.getPrimaryTextColor());
        parent.drawSettingHelp(context, tr("tt.advanced.cache.help"), clearCacheRow,
                layout.actionsX, layout.actionsWidth);

        context.text(parent.getFont(), tr("tt.advanced.reset"),
                resetRow.labelX(), resetRow.labelY(), parent.getPrimaryTextColor());
        parent.drawSettingHelp(context, tr("tt.advanced.reset.help"), resetRow,
                layout.actionsX, layout.actionsWidth);

        parent.drawDangerText(context, tr("tt.advanced.danger_help"),
                layout.actionsX + pad, actionsY + layout.actionsHeight - 15);
    }

    private void drawSyncStatusCard(GuiGraphicsExtractor context, int x, int y, int width, int height, int pad) {
        parent.drawCard(context, x, y, width, height, true);
        parent.drawCardTitle(context, tr("tt.advanced.sync_status"), tr("tt.advanced.sync_status.help"),
                x + pad, y + 10);

        RankService.SyncStatus status = RankService.getInstance().getSyncStatus();
        int dotColor;
        String stateText;
        if (status.refreshInProgress()) {
            dotColor = OverlayTheme.WARNING;
            stateText = tr("tt.advanced.sync_state.syncing");
        } else if (!status.failedEndpoints().isEmpty()) {
            dotColor = OverlayTheme.TEXT_DANGER;
            stateText = tr("tt.advanced.sync_state.error");
        } else if (status.lastSuccessfulUpdateMillis() > 0) {
            dotColor = OverlayTheme.TEXT_SUCCESS;
            stateText = tr("tt.advanced.sync_state.synced");
        } else {
            dotColor = OverlayTheme.TEXT_MUTED;
            stateText = tr("tt.advanced.sync_state.idle");
        }

        int badgeW = parent.getFont().width(stateText) + 18;
        int badgeX = x + width - pad - badgeW;
        OverlayTheme.drawPanel(context, badgeX, y + 9, badgeW, 14, OverlayTheme.CONTROL_BG, OverlayTheme.SHELL_EDGE_SOFT);
        OverlayTheme.drawStatusDot(context, badgeX + 5, y + 13, dotColor);
        context.text(parent.getFont(), stateText, badgeX + 14, y + 12, dotColor, false);

        int insetX = x + pad;
        int insetY = y + 38;
        int insetW = width - pad * 2;
        OverlayTheme.drawInset(context, insetX, insetY, insetW, 42);

        String playersLine = I18n.get("tt.advanced.sync_players", status.loadedPlayerCount(), status.activePlayerCount());
        context.text(parent.getFont(), playersLine, insetX + 8, insetY + 7, OverlayTheme.TEXT_PRIMARY);

        String ageLine = status.dataAgeMillis() < 0
                ? tr("tt.advanced.sync_never")
                : I18n.get("tt.advanced.sync_updated", formatDuration(status.dataAgeMillis()));
        long now = System.currentTimeMillis();
        String nextLine = status.nextRefreshMillis() > now
                ? " • " + I18n.get("tt.advanced.sync_next", formatDuration(status.nextRefreshMillis() - now))
                : "";
        Component meta = OverlayTheme.fitText(parent.getFont(), Component.literal(ageLine + nextLine), insetW - 16);
        context.text(parent.getFont(), meta, insetX + 8, insetY + 23, OverlayTheme.TEXT_MUTED, false);
    }

    private static String formatDuration(long millis) {
        long seconds = Math.max(0, millis / 1_000);
        long hours = seconds / 3_600;
        long minutes = (seconds % 3_600) / 60;
        long remSeconds = seconds % 60;
        if (hours > 0) return I18n.get("tt.duration.hours_minutes", hours, minutes);
        if (minutes > 0) return I18n.get("tt.duration.minutes_seconds", minutes, remSeconds);
        return I18n.get("tt.duration.seconds", remSeconds);
    }

    public void applyTo(ConfigManager.ConfigData data) {
        data.refreshMinutes = tempRefreshMinutes;
        data.autoUpdate = tempAutoUpdate;
    }

    public int getContentHeight() {
        Layout layout = layout();
        return Math.max(
                Math.max(layout.settingsY + layout.settingsHeight, layout.statusY + SYNC_STATUS_CARD_HEIGHT),
                layout.actionsY + layout.actionsHeight
        );
    }

    private Layout layout() {
        int gap = parent.getSectionGap();
        int fullWidth = parent.getContentWidth();
        int x = parent.getContentX();

        if (parent.isNarrowLayout()) {
            int controlWidth = Math.min(84, parent.getControlWidth());
            boolean stackedSettings = parent.useStackedSettingRowLayout(fullWidth, controlWidth);
            int autoUpdateOffset = stackedSettings
                    ? FIRST_ROW_OFFSET + parent.getStackedRowHeight() + 8
                    : FIRST_ROW_OFFSET + ROW_SPACING;
            int settingsHeight = stackedSettings ? autoUpdateOffset + parent.getStackedRowHeight() + 20 : SETTINGS_CARD_HEIGHT;
            int statusY = settingsHeight + gap;
            int actionsY = statusY + SYNC_STATUS_CARD_HEIGHT + gap;

            int actionControlWidth = Math.min(116, Math.max(96, fullWidth - parent.getCardPadding() * 2 - 60));
            boolean stackedActions = parent.useStackedSettingRowLayout(fullWidth, actionControlWidth);
            int clearCacheOffset = stackedActions ? FIRST_ROW_OFFSET + parent.getStackedRowHeight() + 8 : FIRST_ROW_OFFSET + ROW_SPACING;
            int resetOffset = stackedActions ? clearCacheOffset + parent.getStackedRowHeight() + 8 : clearCacheOffset + ROW_SPACING;
            int actionsHeight = stackedActions ? resetOffset + parent.getStackedRowHeight() + 28 : ACTIONS_CARD_HEIGHT;

            return new Layout(x, 0, fullWidth, settingsHeight, autoUpdateOffset,
                    x, statusY, fullWidth,
                    x, actionsY, fullWidth, actionControlWidth,
                    FIRST_ROW_OFFSET, clearCacheOffset, resetOffset, actionsHeight);
        }

        int leftWidth = Math.max(255, (fullWidth - gap) * 53 / 100);
        int rightWidth = fullWidth - leftWidth - gap;
        int controlWidth = Math.min(84, parent.getControlWidth());
        boolean stackedSettings = parent.useStackedSettingRowLayout(leftWidth, controlWidth);
        int autoUpdateOffset = stackedSettings
                ? FIRST_ROW_OFFSET + parent.getStackedRowHeight() + 8
                : FIRST_ROW_OFFSET + ROW_SPACING;
        int settingsHeight = stackedSettings ? autoUpdateOffset + parent.getStackedRowHeight() + 20 : SETTINGS_CARD_HEIGHT;
        int statusY = settingsHeight + gap;

        int actionControlWidth = Math.min(112, Math.max(92, rightWidth - parent.getCardPadding() * 2 - 60));
        boolean stackedActions = parent.useStackedSettingRowLayout(rightWidth, actionControlWidth);
        int clearCacheOffset = stackedActions ? FIRST_ROW_OFFSET + parent.getStackedRowHeight() + 8 : FIRST_ROW_OFFSET + ROW_SPACING;
        int resetOffset = stackedActions ? clearCacheOffset + parent.getStackedRowHeight() + 8 : clearCacheOffset + ROW_SPACING;
        int actionsHeight = stackedActions ? resetOffset + parent.getStackedRowHeight() + 28 : ACTIONS_CARD_HEIGHT;

        return new Layout(x, 0, leftWidth, settingsHeight, autoUpdateOffset,
                x, statusY, leftWidth,
                x + leftWidth + gap, 0, rightWidth, actionControlWidth,
                FIRST_ROW_OFFSET, clearCacheOffset, resetOffset, actionsHeight);
    }

    private Component stateLabel(boolean enabled) {
        return Component.translatable(enabled ? "tt.state.on" : "tt.state.off");
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private record Layout(
            int settingsX, int settingsY, int settingsWidth, int settingsHeight, int autoUpdateOffset,
            int statusX, int statusY, int statusWidth,
            int actionsX, int actionsY, int actionsWidth, int actionControlWidth,
            int refreshNowOffset, int clearCacheOffset, int resetOffset, int actionsHeight
    ) {}
}
