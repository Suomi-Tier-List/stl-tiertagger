package com.tiertagger.config;

import com.tiertagger.net.RankService;
import com.tiertagger.ui.StudioTheme;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class AdvancedTab {
    private static final int CARD_PAD_X = 10;
    private static final int CARD_PAD_Y = 9;
    private static final int SECTION_HEADER_OFFSET = 28;
    private static final int SECTION_GAP = 10;
    private static final int STEPPER_WIDTH = 102;
    private static final int STEPPER_BTN_SIZE = 18;
    private static final int TOGGLE_WIDTH = 36;

    private final AdvancedConfigScreen parent;

    private EditBox refreshField;
    private Button resetButton;
    private int tempRefreshMinutes;
    private boolean tempAutoUpdate;
    private float resetArmedTimer;

    public AdvancedTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        tempRefreshMinutes = cfg.refreshMinutes;
        tempAutoUpdate = ConfigManager.isAutoUpdateEnabled();
        resetArmedTimer = 0.0f;
    }

    public void init() {
        Layout layout = layout();
        int innerX = layout.innerX;
        int innerW = layout.innerW;

        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.refreshRowY, 0, STEPPER_WIDTH
        );
        int ctrlX = refreshRow.controlX();
        int ctrlY = refreshRow.controlY();
        parent.addThemedButton(Component.literal("-"), ignored -> stepRefreshMinutes(-1),
                ctrlX, ctrlY + 1, STEPPER_BTN_SIZE, STEPPER_BTN_SIZE,
                AdvancedConfigScreen.ButtonStyle.ICON, () -> false, "advanced.refresh_dec");

        refreshField = new EditBox(
                parent.getFont(),
                ctrlX + STEPPER_BTN_SIZE + 6,
                ctrlY + 5,
                30,
                10,
                Component.translatable("tt.advanced.refresh_interval")
        );
        refreshField.setMaxLength(8);
        refreshField.setValue(Integer.toString(tempRefreshMinutes));
        refreshField.setCentered(true);
        refreshField.setBordered(false);
        refreshField.setResponder(value -> {
            Integer parsed = parseRefreshMinutes(value);
            if (parsed != null) {
                tempRefreshMinutes = parsed;
            } else if (!value.isBlank()) {
                parent.triggerErrorShake("advanced.refresh");
            }
            parent.markDirty();
        });
        parent.addChild(refreshField);

        parent.addThemedButton(Component.literal("+"), ignored -> stepRefreshMinutes(1),
                ctrlX + STEPPER_BTN_SIZE + 42, ctrlY + 1, STEPPER_BTN_SIZE, STEPPER_BTN_SIZE,
                AdvancedConfigScreen.ButtonStyle.ICON, () -> false, "advanced.refresh_inc");

        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.autoRowY, 0, TOGGLE_WIDTH
        );
        Runnable toggleAuto = () -> {
            tempAutoUpdate = !tempAutoUpdate;
            parent.markDirty();
        };
        parent.addAnimatedToggle("advanced.auto_update", () -> tempAutoUpdate, toggleAuto,
                autoRow.controlX(), autoRow.controlY(), autoRow.controlWidth(), autoRow.controlHeight());
        parent.registerToggleRowHitArea(innerX, layout.autoRowY, innerW, layout.autoRowH - 4,
                autoRow.controlX(), autoRow.controlWidth(), toggleAuto);

        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.refreshNowRowY, 0, layout.actionControlWidth
        );
        parent.addThemedButton(Component.translatable("tt.action.refresh"), ignored -> {
            disarmReset();
            RankService.getInstance().refreshNow();
            parent.showToast(tr("tt.toast.refreshing"), false);
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.refreshing"));
            }
        }, refreshNowRow.controlX(), refreshNowRow.controlY(),
                refreshNowRow.controlWidth(), refreshNowRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.clearCacheRowY, 0, layout.actionControlWidth
        );
        parent.addThemedButton(Component.translatable("tt.action.clear_cache"), ignored -> {
            disarmReset();
            com.tiertagger.TierTaggerClient.clearNametagCache();
            parent.showToast(tr("tt.toast.cache_cleared"), false);
            if (parent.getClient() != null && parent.getClient().player != null) {
                parent.getClient().player.sendSystemMessage(Component.translatable("tt.message.cache_cleared"));
            }
        }, clearCacheRow.controlX(), clearCacheRow.controlY(),
                clearCacheRow.controlWidth(), clearCacheRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.resetRowY, 0, layout.actionControlWidth
        );
        resetButton = parent.addThemedButton(
                Component.translatable(resetArmedTimer > 0.0f ? "tt.action.confirm_reset" : "tt.action.reset"),
                button -> {
                    if (resetArmedTimer <= 0.0f) {
                        resetArmedTimer = 3.5f;
                        button.setMessage(Component.translatable("tt.action.confirm_reset"));
                        parent.triggerErrorShake("advanced.reset");
                        return;
                    }
                    resetArmedTimer = 0.0f;
                    ConfigManager.resetToDefaults();
                    RankService.getInstance().reschedule();
                    parent.reloadAllTabsFromConfig();
                    parent.showToast(tr("tt.toast.reset"), false);
                },
                resetRow.controlX(), resetRow.controlY(),
                resetRow.controlWidth(), resetRow.controlHeight(),
                AdvancedConfigScreen.ButtonStyle.DANGER, () -> resetArmedTimer > 0.0f, "advanced.reset");
    }

    private void stepRefreshMinutes(int direction) {
        int current = tempRefreshMinutes;
        int step = direction < 0 ? (current <= 10 ? 1 : 5) : (current < 10 ? 1 : 5);
        int next = Math.max(1, Math.min(1440, current + direction * step));
        tempRefreshMinutes = next;
        if (refreshField != null) {
            refreshField.setValue(Integer.toString(next));
        }
    }

    private void disarmReset() {
        resetArmedTimer = 0.0f;
        if (resetButton != null) {
            resetButton.setMessage(Component.translatable("tt.action.reset"));
        }
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (resetArmedTimer > 0.0f) {
            resetArmedTimer = Math.max(0.0f, resetArmedTimer - parent.getDeltaSeconds());
            if (resetArmedTimer == 0.0f && resetButton != null) {
                resetButton.setMessage(Component.translatable("tt.action.reset"));
            }
        }

        Layout layout = layout();
        int cardX = parent.getContentX();
        int cardW = parent.getContentWidth();
        int innerX = layout.innerX;
        int innerW = layout.innerW;

        // Card 1: Sync & Updates
        StudioTheme.drawSectionCard(context, cardX, parent.contentY(layout.settingsCardY),
                cardW, layout.settingsCardH);
        parent.drawSectionHeader(context, tr("tt.advanced.title"), tr("tt.advanced.help"),
                innerX, parent.contentY(layout.settingsHeaderY));

        AdvancedConfigScreen.SettingRowLayout refreshRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.refreshRowY, 0, STEPPER_WIDTH
        );
        context.text(parent.getFont(), tr("tt.advanced.refresh_minutes"),
                refreshRow.labelX(), refreshRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.refresh_minutes.help"), refreshRow, innerX, innerW);

        boolean validRefresh = parseRefreshMinutes(refreshField != null ? refreshField.getValue() : "") != null;
        int shakeX = parent.getErrorShakeX("advanced.refresh");
        int fx = refreshField.getX() - 4 + shakeX;
        int fy = refreshField.getY() - 4;
        int fw = refreshField.getWidth() + 8;
        int fh = STEPPER_BTN_SIZE;
        int border = !validRefresh ? StudioTheme.TEXT_DANGER
                : (refreshField.isFocused() ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE);
        StudioTheme.drawRoundedPanel(context, fx, fy, fw, fh, 3, StudioTheme.SURFACE_SUBTLE, border);
        if (refreshField.isFocused() && validRefresh) {
            StudioTheme.drawFocusRing(context, fx, fy, fw, fh, 3);
        }
        context.text(parent.getFont(), "min", refreshRow.controlX() + 82,
                refreshRow.controlY() + 6, StudioTheme.TEXT_MUTED, false);

        StudioTheme.drawHairlineH(context, innerX, parent.contentY(layout.refreshRowY + layout.refreshRowH - 5),
                innerW, 0x16FFFFFF);

        AdvancedConfigScreen.SettingRowLayout autoRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.autoRowY, 0, TOGGLE_WIDTH
        );
        context.text(parent.getFont(), tr("tt.advanced.auto_update"),
                autoRow.labelX(), autoRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.auto_update.help"), autoRow, innerX, innerW);

        int statusY = parent.contentY(layout.statusY);
        RankService.SyncStatus status = RankService.getInstance().getSyncStatus();
        String statusText;
        if (status.refreshInProgress()) {
            statusText = tr("tt.advanced.sync_active");
        } else if (status.dataAgeMillis() >= 0L) {
            statusText = I18n.get("tt.advanced.sync_summary_age",
                    status.loadedPlayerCount(), formatCompactAge(status.dataAgeMillis()));
        } else {
            statusText = I18n.get("tt.advanced.sync_summary", status.loadedPlayerCount());
        }
        int dotColor = status.refreshInProgress()
                ? StudioTheme.ACCENT
                : (!status.failedEndpoints().isEmpty() ? StudioTheme.WARNING : StudioTheme.TEXT_SUCCESS);
        StudioTheme.drawRoundedPanel(context, innerX, statusY, innerW, 20, 3,
                StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        context.fill(innerX + 8, statusY + 8, innerX + 12, statusY + 12, dotColor);
        int maxStatusW = Math.max(30, innerW - 24);
        var statusLines = parent.getFont().split(Component.literal(statusText), maxStatusW);
        if (!statusLines.isEmpty()) {
            context.text(parent.getFont(), statusLines.get(0), innerX + 18, statusY + 6,
                    StudioTheme.TEXT_SECONDARY, false);
        }

        // Card 2: Actions
        StudioTheme.drawSectionCard(context, cardX, parent.contentY(layout.actionsCardY),
                cardW, layout.actionsCardH);
        parent.drawSectionHeader(context, tr("tt.advanced.actions"), tr("tt.advanced.actions.help"),
                innerX, parent.contentY(layout.actionsHeaderY));

        AdvancedConfigScreen.SettingRowLayout refreshNowRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.refreshNowRowY, 0, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.refresh_now"),
                refreshNowRow.labelX(), refreshNowRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.refresh_now.help"), refreshNowRow, innerX, innerW);
        StudioTheme.drawHairlineH(context, innerX, parent.contentY(layout.refreshNowRowY + layout.refreshNowRowH - 5),
                innerW, 0x16FFFFFF);

        AdvancedConfigScreen.SettingRowLayout clearCacheRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.clearCacheRowY, 0, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.cache"),
                clearCacheRow.labelX(), clearCacheRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.cache.help"), clearCacheRow, innerX, innerW);

        // Card 3: Danger Zone
        StudioTheme.drawDangerCard(context, cardX, parent.contentY(layout.dangerCardY),
                cardW, layout.dangerCardH);
        int dangerHeaderY = parent.contentY(layout.dangerHeaderY);
        context.fill(innerX, dangerHeaderY, innerX + 2, dangerHeaderY + 9, StudioTheme.TEXT_DANGER);
        context.text(parent.getFont(), tr("tt.advanced.danger_zone"), innerX + 6, dangerHeaderY,
                StudioTheme.TEXT_DANGER, false);

        AdvancedConfigScreen.SettingRowLayout resetRow = parent.layoutAdaptiveSettingRow(
                innerX, innerW, layout.resetRowY, 0, layout.actionControlWidth
        );
        context.text(parent.getFont(), tr("tt.advanced.reset"),
                resetRow.labelX(), resetRow.labelY(), parent.getPrimaryTextColor(), false);
        parent.drawSettingHelp(context, tr("tt.advanced.reset.help"), resetRow, innerX, innerW);

        var dangerLines = parent.getFont().split(Component.literal(tr("tt.advanced.danger_help")), innerW);
        if (!dangerLines.isEmpty()) {
            context.text(parent.getFont(), dangerLines.get(0), innerX,
                    parent.contentY(layout.dangerNoteY), StudioTheme.TEXT_DANGER, false);
        }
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
        int cardX = parent.getContentX();
        int cardW = parent.getContentWidth();
        int innerX = cardX + CARD_PAD_X;
        int innerW = Math.max(100, cardW - CARD_PAD_X * 2);

        int settingsCardY = 2;
        int settingsHeaderY = settingsCardY + CARD_PAD_Y;
        int refreshRowY = settingsHeaderY + SECTION_HEADER_OFFSET;
        int refreshRowH = measureRowHeight(innerW, STEPPER_WIDTH, "tt.advanced.refresh_minutes.help");
        int autoRowY = refreshRowY + refreshRowH;
        int autoRowH = measureRowHeight(innerW, TOGGLE_WIDTH, "tt.advanced.auto_update.help");
        int statusY = autoRowY + autoRowH;
        int settingsCardH = (statusY + 20 + CARD_PAD_Y) - settingsCardY;

        int actionControlWidth = Math.min(126, Math.max(94, innerW / 3));
        int actionsCardY = settingsCardY + settingsCardH + SECTION_GAP;
        int actionsHeaderY = actionsCardY + CARD_PAD_Y;
        int refreshNowRowY = actionsHeaderY + SECTION_HEADER_OFFSET;
        int refreshNowRowH = measureRowHeight(innerW, actionControlWidth, "tt.advanced.refresh_now.help");
        int clearCacheRowY = refreshNowRowY + refreshNowRowH;
        int clearCacheRowH = measureRowHeight(innerW, actionControlWidth, "tt.advanced.cache.help");
        int actionsCardH = (clearCacheRowY + clearCacheRowH - 4 + CARD_PAD_Y) - actionsCardY;

        int dangerCardY = actionsCardY + actionsCardH + SECTION_GAP;
        int dangerHeaderY = dangerCardY + CARD_PAD_Y;
        int resetRowY = dangerHeaderY + 18;
        int resetRowH = measureRowHeight(innerW, actionControlWidth, "tt.advanced.reset.help");
        int dangerNoteY = resetRowY + resetRowH - 2;
        int dangerCardH = (dangerNoteY + 10 + CARD_PAD_Y) - dangerCardY;

        int totalHeight = dangerCardY + dangerCardH + 2;
        return new Layout(
                innerX, innerW,
                settingsCardY, settingsHeaderY, settingsCardH,
                refreshRowY, refreshRowH, autoRowY, autoRowH, statusY,
                actionsCardY, actionsHeaderY, actionsCardH,
                actionControlWidth, refreshNowRowY, refreshNowRowH, clearCacheRowY,
                dangerCardY, dangerHeaderY, dangerCardH, resetRowY, dangerNoteY,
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

    private static String formatCompactAge(long ageMillis) {
        long seconds = Math.max(0L, ageMillis / 1000L);
        if (seconds < 60L) {
            return seconds + "s";
        }
        long minutes = seconds / 60L;
        if (minutes < 60L) {
            return minutes + "min";
        }
        return (minutes / 60L) + "h";
    }

    private static @Nullable Integer parseRefreshMinutes(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.endsWith("min")) {
            s = s.substring(0, s.length() - 3).trim();
        } else if (s.endsWith("m")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        try {
            int parsed = Integer.parseInt(s);
            return (parsed > 0 && parsed <= 1440) ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String tr(String key) {
        return Objects.requireNonNull(I18n.get(key));
    }

    private record Layout(
            int innerX,
            int innerW,
            int settingsCardY,
            int settingsHeaderY,
            int settingsCardH,
            int refreshRowY,
            int refreshRowH,
            int autoRowY,
            int autoRowH,
            int statusY,
            int actionsCardY,
            int actionsHeaderY,
            int actionsCardH,
            int actionControlWidth,
            int refreshNowRowY,
            int refreshNowRowH,
            int clearCacheRowY,
            int dangerCardY,
            int dangerHeaderY,
            int dangerCardH,
            int resetRowY,
            int dangerNoteY,
            int totalHeight
    ) {}
}
