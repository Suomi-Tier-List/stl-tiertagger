package com.tiertagger.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

public class AdvancedConfigScreenBase extends Screen {
    private static final int HEADER_HEIGHT = 42;
    private static final int FOOTER_HEIGHT = 38;
    private static final int OUTER_MARGIN = 12;
    private static final int SHELL_INSET = 10;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final int SCROLLBAR_GUTTER = 6;
    private static final int SCROLL_STEP = 28;
    private static final int INLINE_CONTROL_GAP = 10;
    private static final int MIN_INLINE_LABEL_WIDTH = 136;
    private static final int STACKED_CONTROL_TOP_GAP = 8;
    private static final int STACKED_ROW_HEIGHT = 40;
    private static final float TOAST_TOTAL_SECONDS = 2.4f;
    private static final float ERROR_SHAKE_SECONDS = 0.24f;
    private static final Identifier LOGO_TEXTURE = Identifier.fromNamespaceAndPath("suomitiertagger", "icon.png");

    private final Screen parent;
    private final PlayerPreviewStage previewStage = new PlayerPreviewStage();
    private final Map<Tab, Button> tabButtons = new EnumMap<>(Tab.class);
    private final Map<Button, ButtonVisual> themedButtons = new LinkedHashMap<>();
    private final Map<Button, Float> buttonHover = new IdentityHashMap<>();
    private final Map<Button, Float> buttonPress = new IdentityHashMap<>();
    private final Map<String, UiMotion.Spring> toggleSprings = new HashMap<>();
    private final Map<String, UiMotion.Spring> segmentSlideX = new HashMap<>();
    private final Map<String, UiMotion.Spring> segmentSlideW = new HashMap<>();
    private final Map<String, Float> errorShakeTimers = new HashMap<>();
    private final List<AbstractWidget> contentWidgets = new ArrayList<>();
    private final Map<AbstractWidget, Integer> contentWidgetBaseY = new LinkedHashMap<>();
    private final Set<AbstractWidget> hiddenContentWidgets = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<SegmentedGroup> segmentedGroups = new ArrayList<>();
    private final List<ClickableRowHit> toggleRowHits = new ArrayList<>();

    private Tab currentTab = Tab.GENERAL;
    private GeneralTab generalTab;
    private KitTab kitTab;
    private ColorsTab colorsTab;
    private AdvancedTab advancedTab;

    private boolean buildingContentWidgets;
    private double scrollCurrent;
    private double scrollTarget;
    private boolean draggingScrollbar;
    private float scrollbarHoverAmt;
    private boolean dirty;
    private boolean confirmCloseOpen;
    private boolean keyboardNavigation;
    private boolean showStageOnNarrow;

    private Button saveButton;
    private Button revertButton;
    private Button enabledButton;
    private Button narrowStageButton;

    private long lastFrameNanos;
    private float lastDeltaSeconds = 0.016f;
    private float openProgress;
    private float tabProgress = 1.0f;
    private final UiMotion.Spring tabLineSpringX = new UiMotion.Spring();
    private final UiMotion.Spring tabLineSpringW = new UiMotion.Spring();

    private String toastMessage;
    private boolean toastDanger;
    private float toastTimer;

    public enum Tab {
        GENERAL("tt.tab.general", "tt.tab.general.short"),
        KIT("tt.tab.kit", "tt.tab.kit.short"),
        COLORS("tt.tab.colors", "tt.tab.colors.short"),
        ADVANCED("tt.tab.advanced", "tt.tab.advanced.short");

        final String translationKey;
        final String shortTranslationKey;

        Tab(String translationKey, String shortTranslationKey) {
            this.translationKey = translationKey;
            this.shortTranslationKey = shortTranslationKey;
        }
    }

    public enum LayoutTier {
        WIDE,
        MEDIUM,
        NARROW
    }

    public enum ButtonStyle {
        NAVIGATION,
        PRIMARY,
        SECONDARY,
        DANGER,
        TOGGLE,
        SEGMENT,
        TILE,
        ICON
    }

    public record SegmentOption(String labelKey, int value) {}

    private record ButtonVisual(ButtonStyle style, BooleanSupplier selected, boolean content, String animKey) {}

    private record SegmentedGroup(String key, int x, int logicalY, int width, int height, List<Button> buttons,
                                  List<SegmentOption> options, IntSupplier selectedValue) {}

    private record ClickableRowHit(int x, int logicalY, int width, int height,
                                   int controlX, int controlW, Runnable onToggle) {}

    public AdvancedConfigScreenBase(Screen parent) {
        super(Component.translatable("tt.settings.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ensureTabs();
        previewStage.initDefaults(getClient());
        if (lastFrameNanos == 0L) {
            lastFrameNanos = System.nanoTime();
        }
        clampScrollTargets();
        rebuildScreenWidgets();
    }

    private void ensureTabs() {
        if (generalTab == null) {
            generalTab = new GeneralTab((AdvancedConfigScreen) this);
        }
        if (kitTab == null) {
            kitTab = new KitTab((AdvancedConfigScreen) this);
        }
        if (colorsTab == null) {
            colorsTab = new ColorsTab((AdvancedConfigScreen) this);
        }
        if (advancedTab == null) {
            advancedTab = new AdvancedTab((AdvancedConfigScreen) this);
        }
    }

    private void rebuildScreenWidgets() {
        clearWidgets();
        tabButtons.clear();
        themedButtons.clear();
        buttonHover.clear();
        buttonPress.clear();
        contentWidgets.clear();
        contentWidgetBaseY.clear();
        hiddenContentWidgets.clear();
        segmentedGroups.clear();
        toggleRowHits.clear();

        initHeaderControls();
        initTabButtons();
        initFooterButtons();

        if (isContentVisible()) {
            buildingContentWidgets = true;
            initCurrentTab();
            buildingContentWidgets = false;
        }

        if (isStageVisible()) {
            previewStage.attachWidgets(
                    getClient(),
                    font,
                    getStageX(),
                    getStageY(),
                    getStageWidth(),
                    getStageHeight(),
                    this::addRenderableWidget
            );
        } else {
            previewStage.hideWidgets();
        }

        updateContentWidgetPositions();
    }

    private void initHeaderControls() {
        int right = getShellRight() - SHELL_INSET;
        int top = getShellTop() + (HEADER_HEIGHT - 18) / 2;

        int toggleW = 36;
        int toggleX = right - toggleW;
        enabledButton = addFixedThemedButton(
                Component.empty(),
                button -> {
                    generalTab.toggleEnabled();
                    markDirty();
                    if (currentTab == Tab.GENERAL) {
                        refreshCurrentView();
                    }
                },
                toggleX, top, toggleW, 18,
                ButtonStyle.TOGGLE, generalTab::isEnabled, "header.enabled"
        );

        if (isNarrowLayout()) {
            int stageBtnW = 30;
            narrowStageButton = addFixedThemedButton(
                    Component.translatable("tt.preview.toggle_3d"),
                    button -> {
                        showStageOnNarrow = !showStageOnNarrow;
                        rebuildScreenWidgets();
                    },
                    toggleX - stageBtnW - 6, top, stageBtnW, 18,
                    ButtonStyle.SECONDARY, () -> showStageOnNarrow, null
            );
        } else {
            narrowStageButton = null;
        }
    }

    private void initTabButtons() {
        Tab[] tabs = Tab.values();
        int leftLimit = getBrandRightX() + 12;
        int rightLimit = (narrowStageButton != null ? narrowStageButton.getX() : enabledButton.getX()) - 12;
        if (!isNarrowLayout()) {
            String modLabel = I18n.get("tt.general.enabled");
            rightLimit -= font.width(modLabel) + 8;
        }
        int avail = Math.max(120, rightLimit - leftLimit);

        // Measure full labels first; switch to short labels only when full labels exceed available space
        int[] widths = new int[tabs.length];
        int gap = 6;
        int fullTotal = 0;
        for (int i = 0; i < tabs.length; i++) {
            widths[i] = font.width(I18n.get(tabs[i].translationKey)) + 14;
            fullTotal += widths[i];
        }
        fullTotal += gap * (tabs.length - 1);

        boolean useShort = fullTotal > avail;
        int totalW = fullTotal;
        if (useShort) {
            gap = 4;
            totalW = 0;
            for (int i = 0; i < tabs.length; i++) {
                widths[i] = font.width(I18n.get(tabs[i].shortTranslationKey)) + 12;
                totalW += widths[i];
            }
            totalW += gap * (tabs.length - 1);
            if (totalW > avail) {
                int per = Math.max(36, (avail - gap * (tabs.length - 1)) / tabs.length);
                for (int i = 0; i < tabs.length; i++) {
                    widths[i] = per;
                }
                totalW = per * tabs.length + gap * (tabs.length - 1);
            }
        }

        int x = leftLimit + Math.max(0, (avail - totalW) / 2);
        int y = getShellTop() + (HEADER_HEIGHT - 22) / 2;
        for (int i = 0; i < tabs.length; i++) {
            Tab tab = tabs[i];
            String key = useShort ? tab.shortTranslationKey : tab.translationKey;
            Button button = addFixedThemedButton(
                    Component.translatable(key),
                    ignored -> switchTab(tab),
                    x, y, widths[i], 22,
                    ButtonStyle.NAVIGATION, () -> currentTab == tab, null
            );
            tabButtons.put(tab, button);
            x += widths[i] + gap;
        }
    }

    private void initFooterButtons() {
        int footerY = getFooterTop() + (FOOTER_HEIGHT - 20) / 2;
        int right = getFooterRight() - SHELL_INSET;

        if (confirmCloseOpen) {
            saveButton = null;
            revertButton = null;
            int gap = isNarrowLayout() ? 5 : 6;
            Component saveCloseText = Component.translatable("tt.action.save_close");
            Component cancelText = Component.translatable("tt.action.cancel");
            Component discardText = Component.translatable("tt.action.discard");

            int saveCloseW = isNarrowLayout()
                    ? Math.min(104, Math.max(76, font.width(saveCloseText) + 14))
                    : Math.max(98, font.width(saveCloseText) + 18);
            int cancelW = isNarrowLayout()
                    ? Math.min(68, Math.max(52, font.width(cancelText) + 12))
                    : Math.max(70, font.width(cancelText) + 16);
            int discardW = isNarrowLayout()
                    ? Math.min(68, Math.max(52, font.width(discardText) + 12))
                    : Math.max(72, font.width(discardText) + 16);

            int saveCloseX = right - saveCloseW;
            int cancelX = saveCloseX - gap - cancelW;
            int discardX = cancelX - gap - discardW;

            addFixedThemedButton(
                    discardText,
                    ignored -> {
                        com.tiertagger.TierTaggerClient.clearNametagCache();
                        confirmCloseOpen = false;
                        dirty = false;
                        onClose();
                    },
                    discardX, footerY, discardW, 20,
                    ButtonStyle.DANGER, () -> false, null
            );
            addFixedThemedButton(
                    cancelText,
                    ignored -> {
                        confirmCloseOpen = false;
                        rebuildScreenWidgets();
                    },
                    cancelX, footerY, cancelW, 20,
                    ButtonStyle.SECONDARY, () -> false, null
            );
            addFixedThemedButton(
                    saveCloseText,
                    ignored -> {
                        saveAllSettings();
                        confirmCloseOpen = false;
                        onClose();
                    },
                    saveCloseX, footerY, saveCloseW, 20,
                    ButtonStyle.PRIMARY, () -> false, null
            );
            return;
        }

        int btnWidth = isNarrowLayout() ? 68 : 88;
        int gap = 8;

        saveButton = addFixedThemedButton(
                Component.translatable("tt.action.save"),
                ignored -> {
                    saveAllSettings();
                    showToast(I18n.get("tt.toast.saved"), false);
                },
                right - btnWidth, footerY, btnWidth, 20,
                ButtonStyle.PRIMARY, () -> false, null
        );
        saveButton.active = dirty;

        addFixedThemedButton(
                Component.translatable("tt.action.close"),
                ignored -> onClose(),
                right - btnWidth * 2 - gap, footerY, btnWidth, 20,
                ButtonStyle.SECONDARY, () -> false, null
        );

        if (!isNarrowLayout()) {
            revertButton = addFixedThemedButton(
                    Component.translatable("tt.action.revert"),
                    ignored -> {
                        reloadAllTabsFromConfig();
                        setDirty(false);
                        showToast(I18n.get("tt.toast.reverted"), false);
                    },
                    getFooterLeft() + SHELL_INSET, footerY, 112, 20,
                    ButtonStyle.SECONDARY, () -> false, null
            );
            revertButton.active = dirty;
        } else {
            revertButton = null;
        }
    }

    private void switchTab(Tab tab) {
        if (tab == currentTab && !showStageOnNarrow) {
            return;
        }
        if (currentTab == Tab.COLORS) {
            colorsTab.closeColorPicker();
        }
        currentTab = tab;
        showStageOnNarrow = false;
        tabProgress = 0.0f;
        scrollCurrent = 0;
        scrollTarget = 0;
        draggingScrollbar = false;
        rebuildScreenWidgets();
    }

    private void initCurrentTab() {
        switch (currentTab) {
            case GENERAL -> generalTab.init();
            case KIT -> kitTab.init();
            case COLORS -> colorsTab.init();
            case ADVANCED -> advancedTab.init();
        }
    }

    public void saveAllSettings() {
        generalTab.save();
        kitTab.save();
        colorsTab.save();
        advancedTab.save();
        ConfigManager.save();
        setDirty(false);
    }

    public void reloadAllTabsFromConfig() {
        ConfigManager.clearCache();
        generalTab.reloadFromConfig();
        kitTab.reloadFromConfig();
        colorsTab.reloadFromConfig();
        advancedTab.reloadFromConfig();
        scrollCurrent = 0;
        scrollTarget = 0;
        draggingScrollbar = false;
        dirty = false;
        rebuildScreenWidgets();
    }

    public void markDirty() {
        setDirty(true);
    }

    public boolean isDirty() {
        return dirty;
    }

    private void setDirty(boolean value) {
        dirty = value;
        if (!value) {
            confirmCloseOpen = false;
        }
        if (saveButton != null) {
            saveButton.active = value;
        }
        if (revertButton != null) {
            revertButton.active = value;
        }
    }

    public boolean isModEnabled() {
        return generalTab != null && generalTab.isEnabled();
    }

    public boolean isKeyboardNavigation() {
        return keyboardNavigation;
    }

    public void setContentWidgetVisible(AbstractWidget widget, boolean visible) {
        if (widget == null) {
            return;
        }
        if (visible) {
            hiddenContentWidgets.remove(widget);
        } else {
            hiddenContentWidgets.add(widget);
            widget.visible = false;
            widget.active = false;
        }
        updateContentWidgetPositions();
    }

    public void refreshCurrentView() {
        clampScrollTargets();
        rebuildScreenWidgets();
    }

    public void showToast(String message, boolean danger) {
        this.toastMessage = message;
        this.toastDanger = danger;
        this.toastTimer = TOAST_TOTAL_SECONDS;
    }

    public void triggerErrorShake(String key) {
        if (key != null) {
            errorShakeTimers.put(key, ERROR_SHAKE_SECONDS);
        }
    }

    public int getErrorShakeX(String key) {
        Float rem = errorShakeTimers.get(key);
        if (rem == null || rem <= 0.0f) {
            return 0;
        }
        return UiMotion.shakeOffset(rem, ERROR_SHAKE_SECONDS, 4.5f);
    }

    public float getDeltaSeconds() {
        return lastDeltaSeconds;
    }

    public float getTabTransitionAlpha() {
        return UiMotion.easeOutCubic(tabProgress);
    }

    @Override
    public void onClose() {
        if (dirty && !confirmCloseOpen) {
            confirmCloseOpen = true;
            rebuildScreenWidgets();
            return;
        }
        if (colorsTab != null) {
            colorsTab.closeColorPicker();
        }
        Minecraft.getInstance().gui.setScreen(parent);
    }

    @Override
    public void removed() {
        super.removed();
        if (colorsTab != null) {
            colorsTab.releaseResources();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Custom studio scrim replaces the vanilla menu background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        lastDeltaSeconds = dt;

        openProgress = Math.min(1.0f, openProgress + dt / 0.18f);
        tabProgress = Math.min(1.0f, tabProgress + dt / 0.15f);

        tickErrorShakes(dt);
        clampScrollTargets();
        if (Math.abs(scrollTarget - scrollCurrent) > 0.15) {
            scrollCurrent = UiMotion.damp(scrollCurrent, scrollTarget, 18.0, dt);
        } else {
            scrollCurrent = scrollTarget;
        }
        updateContentWidgetPositions();

        if (toastTimer > 0f) {
            toastTimer = Math.max(0f, toastTimer - dt);
        }

        StudioTheme.drawScrim(context, width, height);
        renderShell(context);

        if (isStageVisible()) {
            previewStage.renderBackgroundLayer(context, font, mouseX, mouseY, dt);
        }

        if (isContentVisible()) {
            context.enableScissor(getContentViewportLeft(), getContentViewportTop(),
                    getContentViewportRight(), getContentViewportBottom());
            renderToggleRowHighlights(context, mouseX, mouseY);
            renderCurrentTabBackground(context, mouseX, mouseY, delta);
            renderSegmentedTracks(context, dt);
            renderContentWidgets(context, mouseX, mouseY, delta, dt);
            renderCurrentTabForeground(context, mouseX, mouseY, delta);
            StudioTheme.drawScrollEdgeFades(
                    context,
                    getContentViewportLeft(),
                    getContentViewportTop(),
                    getContentViewportWidth(),
                    getContentViewportHeight(),
                    scrollCurrent > 2.0,
                    scrollCurrent < getMaxContentScroll() - 2.0,
                    StudioTheme.SHELL_BG
            );
            context.disableScissor();
            renderScrollbar(context, mouseX, mouseY, dt);
        }

        // Fixed widgets (header buttons, footer buttons, previewStage PlayerSkinWidget & EditBox)
        super.extractRenderState(context, mouseX, mouseY, delta);
        renderFixedThemedButtons(context, dt);
        renderTabUnderline(context, dt);

        if (isStageVisible()) {
            previewStage.renderForegroundLayer(context, font, buildLivePreviewState(), mouseX, mouseY, dt);
        }

        if (isContentVisible() && currentTab == Tab.COLORS) {
            colorsTab.renderOverlay(context, mouseX, mouseY, dt);
        }

        renderToast(context);
    }

    private void tickErrorShakes(float dt) {
        if (errorShakeTimers.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<String, Float>> it = errorShakeTimers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Float> entry = it.next();
            float next = entry.getValue() - dt;
            if (next <= 0.0f) {
                it.remove();
            } else {
                entry.setValue(next);
            }
        }
    }

    private void renderShell(GuiGraphicsExtractor context) {
        int sx = getShellLeft();
        int sy = getShellTop();
        int sw = getShellWidth();
        int sh = getShellHeight();
        float easedOpen = UiMotion.easeOutCubic(openProgress);

        StudioTheme.drawElevatedShadow(context, sx, sy, sw, sh, 4, 3);
        StudioTheme.drawRoundedPanel(context, sx, sy, sw, sh, 4,
                UiMotion.scaleAlpha(StudioTheme.SHELL_BG, Math.max(0.85f, easedOpen)),
                StudioTheme.SHELL_BORDER);
        StudioTheme.drawTopRoundedRect(context, sx + 1, sy + 1, sw - 2, HEADER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(StudioTheme.HEADER_BG, easedOpen));
        StudioTheme.drawHairlineH(context, sx + 4, sy + 1, sw - 8,
                UiMotion.scaleAlpha(StudioTheme.SHELL_HIGHLIGHT, easedOpen));

        // Header bar
        StudioTheme.drawHairlineH(context, sx + 1, sy + HEADER_HEIGHT, sw - 2, StudioTheme.HAIRLINE);
        int logoX = sx + SHELL_INSET;
        int logoY = sy + (HEADER_HEIGHT - 20) / 2;
        context.blit(RenderPipelines.GUI_TEXTURED, LOGO_TEXTURE,
                logoX, logoY, 0f, 0f, 20, 20, 256, 256, 256, 256);

        int titleX = logoX + 26;
        if (getLayoutTier() == LayoutTier.WIDE) {
            context.text(font, "SuomiTierTagger", titleX, sy + 11, StudioTheme.TEXT_PRIMARY, false);
            context.text(font, versionLabel(), titleX, sy + 23, StudioTheme.TEXT_MUTED, false);
        } else {
            context.text(font, "STT", titleX, sy + (HEADER_HEIGHT - font.lineHeight) / 2 + 1,
                    StudioTheme.TEXT_PRIMARY, false);
        }

        if (!isNarrowLayout() && enabledButton != null) {
            String enabledLabel = I18n.get("tt.general.enabled");
            context.text(font, enabledLabel,
                    enabledButton.getX() - 8 - font.width(enabledLabel),
                    sy + (HEADER_HEIGHT - font.lineHeight) / 2 + 1,
                    StudioTheme.TEXT_MUTED, false);
        }

        // Split pane vertical hairline between settings and 3D stage
        if (!isNarrowLayout()) {
            int divX = getStageX() - 8;
            StudioTheme.drawHairlineV(context, divX, sy + HEADER_HEIGHT + 8,
                    sh - HEADER_HEIGHT - FOOTER_HEIGHT - 16, StudioTheme.HAIRLINE);
        }

        // Footer bar
        int footerTop = getFooterTop();
        int footerFill = confirmCloseOpen ? StudioTheme.DANGER_SURFACE : StudioTheme.FOOTER_BG;
        StudioTheme.drawBottomRoundedRect(context, sx + 1, footerTop + 1, sw - 2, FOOTER_HEIGHT - 1, 3,
                UiMotion.scaleAlpha(footerFill, easedOpen));
        StudioTheme.drawHairlineH(context, sx + 1, footerTop, sw - 2,
                confirmCloseOpen ? StudioTheme.DANGER_BORDER : StudioTheme.HAIRLINE);
        int footerMidY = footerTop + FOOTER_HEIGHT / 2;
        if (confirmCloseOpen) {
            int promptX = getFooterLeft() + SHELL_INSET;
            StudioTheme.drawAlertIcon(context, promptX + 4, footerMidY, StudioTheme.TEXT_DANGER);
            if (!isNarrowLayout()) {
                String prompt = I18n.get("tt.confirm_close.prompt");
                int maxPromptW = Math.max(40, sw - 280);
                if (font.width(prompt) > maxPromptW) {
                    prompt = font.plainSubstrByWidth(prompt, Math.max(0, maxPromptW - font.width("..."))) + "...";
                }
                context.text(font, prompt, promptX + 12, footerTop + (FOOTER_HEIGHT - font.lineHeight) / 2 + 1,
                        StudioTheme.TEXT_PRIMARY, false);
            }
        } else if (!isNarrowLayout()) {
            String status = I18n.get(dirty ? "tt.state.unsaved" : "tt.state.saved");
            int statusColor = dirty ? StudioTheme.ACCENT_HOVER : StudioTheme.TEXT_MUTED;
            int statusX = getFooterLeft() + SHELL_INSET + 122;
            int dotColor = dirty ? StudioTheme.ACCENT : StudioTheme.TEXT_SUCCESS;
            context.fill(statusX, footerMidY - 2, statusX + 4, footerMidY + 2, dotColor);
            context.text(font, status, statusX + 8, footerTop + (FOOTER_HEIGHT - font.lineHeight) / 2 + 1,
                    statusColor, false);
        } else {
            int dotX = getFooterLeft() + SHELL_INSET;
            int dotColor = dirty ? StudioTheme.ACCENT : StudioTheme.TEXT_SUCCESS;
            context.fill(dotX, footerMidY - 2, dotX + 4, footerMidY + 2, dotColor);
        }
    }

    private void renderTabUnderline(GuiGraphicsExtractor context, float dt) {
        Button activeBtn = tabButtons.get(currentTab);
        if (activeBtn == null) {
            return;
        }
        float targetX = activeBtn.getX() + 4;
        float targetW = Math.max(12, activeBtn.getWidth() - 8);
        float curX = tabLineSpringX.step(targetX, 320.0f, 26.0f, dt);
        float curW = tabLineSpringW.step(targetW, 320.0f, 26.0f, dt);
        int lineY = getShellTop() + HEADER_HEIGHT - 1;
        context.fill(Math.round(curX), lineY, Math.round(curX + curW), lineY + 2, StudioTheme.ACCENT);
    }

    private void renderToggleRowHighlights(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!isPointInsideContentViewport(mouseX, mouseY) || (currentTab == Tab.COLORS && colorsTab.isColorPickerOpen())) {
            return;
        }
        int scrollPx = (int) Math.round(scrollCurrent);
        int vpTop = getContentViewportTop();
        for (ClickableRowHit row : toggleRowHits) {
            int ry = vpTop + row.logicalY() - scrollPx;
            if (inside(mouseX, mouseY, row.x(), ry, row.width(), row.height())) {
                context.requestCursor(CursorTypes.POINTING_HAND);
                StudioTheme.drawRoundedRect(context, row.x() - 4, ry - 2, row.width() + 8, row.height() + 4, 3, 0x0CFFFFFF);
            }
        }
    }

    private void renderCurrentTabBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        switch (currentTab) {
            case GENERAL -> generalTab.render(context, mouseX, mouseY, delta);
            case KIT -> kitTab.render(context, mouseX, mouseY, delta);
            case COLORS -> colorsTab.render(context, mouseX, mouseY, delta);
            case ADVANCED -> advancedTab.render(context, mouseX, mouseY, delta);
        }
    }

    private void renderCurrentTabForeground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (currentTab == Tab.KIT) {
            kitTab.renderForeground(context, mouseX, mouseY, delta);
        }
    }

    private void renderSegmentedTracks(GuiGraphicsExtractor context, float dt) {
        int scrollPx = (int) Math.round(scrollCurrent);
        int vpTop = getContentViewportTop();
        int vpBottom = getContentViewportBottom();
        for (SegmentedGroup group : segmentedGroups) {
            int gy = vpTop + group.logicalY() - scrollPx;
            if (gy + group.height() <= vpTop || gy >= vpBottom) {
                continue;
            }
            StudioTheme.drawPill(context, group.x(), gy, group.width(), group.height(),
                    StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);

            int selectedVal = group.selectedValue().getAsInt();
            List<Button> btns = group.buttons();

            // Find active segment target for sliding pill
            Button activeSeg = null;
            for (int i = 0; i < btns.size(); i++) {
                if (group.options().get(i).value() == selectedVal) {
                    activeSeg = btns.get(i);
                    break;
                }
            }
            if (activeSeg != null) {
                UiMotion.Spring sx = segmentSlideX.computeIfAbsent(group.key(), k -> new UiMotion.Spring());
                UiMotion.Spring sw = segmentSlideW.computeIfAbsent(group.key(), k -> new UiMotion.Spring());
                float curX = sx.step(activeSeg.getX() + 1, 320.0f, 26.0f, dt);
                float curW = sw.step(activeSeg.getWidth() - 2, 320.0f, 26.0f, dt);
                StudioTheme.drawRoundedPanel(context, Math.round(curX), gy + 1, Math.max(8, Math.round(curW)),
                        group.height() - 2, 3, StudioTheme.ACCENT_SURFACE, StudioTheme.ACCENT_BORDER);
            }

            for (int i = 0; i < btns.size(); i++) {
                Button btn = btns.get(i);
                SegmentOption opt = group.options().get(i);
                boolean selected = opt.value() == selectedVal;
                boolean hovered = btn.isHovered() && btn.active;
                if (hovered) {
                    context.requestCursor(CursorTypes.POINTING_HAND);
                }
                int bx = btn.getX();
                int by = btn.getY();
                int bw = btn.getWidth();
                int bh = btn.getHeight();
                if (!selected && hovered) {
                    StudioTheme.drawRoundedRect(context, bx + 1, by + 1, bw - 2, bh - 2, 3, StudioTheme.SURFACE_HOVER);
                }
                if (keyboardNavigation && btn.isFocused()) {
                    StudioTheme.drawFocusRing(context, bx + 1, by + 1, bw - 2, bh - 2, 3);
                }
                int color = selected ? StudioTheme.TEXT_PRIMARY
                        : (hovered ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
                Component label = fitButtonLabel(btn.getMessage(), Math.max(8, bw - 6));
                context.centeredText(font, label, bx + bw / 2, by + (bh - font.lineHeight) / 2 + 1, color);
            }
        }
    }

    private void renderContentWidgets(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, float dt) {
        for (AbstractWidget widget : contentWidgets) {
            if (!widget.visible) {
                continue;
            }
            if (widget instanceof Button btn) {
                ButtonVisual visual = themedButtons.get(btn);
                if (visual != null && visual.style() != ButtonStyle.SEGMENT) {
                    renderThemedButton(context, btn, visual, dt);
                }
            } else {
                if (widget instanceof EditBox && widget.isHovered()) {
                    context.requestCursor(CursorTypes.IBEAM);
                }
                widget.extractRenderState(context, mouseX, mouseY, delta);
            }
        }
    }

    private void renderFixedThemedButtons(GuiGraphicsExtractor context, float dt) {
        for (Map.Entry<Button, ButtonVisual> entry : themedButtons.entrySet()) {
            if (!entry.getValue().content()) {
                renderThemedButton(context, entry.getKey(), entry.getValue(), dt);
            }
        }
    }

    private void renderThemedButton(GuiGraphicsExtractor context, Button button, ButtonVisual visual, float dt) {
        if (!button.visible) {
            return;
        }
        boolean selected = visual.selected() != null && visual.selected().getAsBoolean();
        boolean hovered = button.isHovered() && button.active;
        if (hovered) {
            context.requestCursor(CursorTypes.POINTING_HAND);
        }

        float hoverAmt = buttonHover.getOrDefault(button, 0.0f);
        hoverAmt = UiMotion.damp(hoverAmt, hovered ? 1.0f : 0.0f, 18.0f, dt);
        buttonHover.put(button, hoverAmt);

        float pressAmt = buttonPress.getOrDefault(button, 0.0f);
        if (pressAmt > 0.001f) {
            pressAmt = Math.max(0.0f, pressAmt - dt * 10.0f);
            buttonPress.put(button, pressAmt);
        }

        int shakeX = visual.animKey() != null ? getErrorShakeX(visual.animKey()) : 0;
        int x = button.getX() + shakeX;
        int y = button.getY() + (pressAmt > 0.25f ? 1 : 0);
        int w = button.getWidth();
        int h = button.getHeight();

        if (visual.style() == ButtonStyle.TOGGLE) {
            renderAnimatedToggle(context, x, button.getY(), w, h, selected, hovered, button.active,
                    visual.animKey(), dt);
            if (keyboardNavigation && button.isFocused()) {
                int trackX = x + w - Math.min(36, w);
                StudioTheme.drawFocusRing(context, trackX, button.getY(), Math.min(36, w), h, 4);
            }
            return;
        }

        if (visual.style() == ButtonStyle.NAVIGATION) {
            int color = selected ? StudioTheme.TEXT_PRIMARY
                    : UiMotion.lerpColor(StudioTheme.TEXT_MUTED, StudioTheme.TEXT_SECONDARY, hoverAmt);
            if (selected) {
                StudioTheme.drawRoundedRect(context, x, y, w, h, 3, 0x12FFFFFF);
            } else if (hoverAmt > 0.03f) {
                StudioTheme.drawRoundedRect(context, x, y, w, h, 3,
                        UiMotion.scaleAlpha(StudioTheme.SURFACE_SUBTLE, hoverAmt));
            }
            if (keyboardNavigation && button.isFocused()) {
                StudioTheme.drawFocusRing(context, x, y, w, h, 3);
            }
            Component label = fitButtonLabel(button.getMessage(), Math.max(8, w - 6));
            context.centeredText(font, label, x + w / 2, y + (h - font.lineHeight) / 2 + 1, color);
            return;
        }

        int baseFill = StudioTheme.SURFACE_SUBTLE;
        int hoverFill = StudioTheme.SURFACE_HOVER;
        int border = StudioTheme.HAIRLINE;
        int textColor = button.active ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED;

        switch (visual.style()) {
            case PRIMARY -> {
                baseFill = button.active ? StudioTheme.ACCENT : StudioTheme.CONTROL_DISABLED;
                hoverFill = button.active ? StudioTheme.ACCENT_HOVER : StudioTheme.CONTROL_DISABLED;
                border = button.active ? StudioTheme.ACCENT_HOVER : StudioTheme.HAIRLINE;
                textColor = button.active ? 0xFFFFFFFF : StudioTheme.TEXT_MUTED;
            }
            case DANGER -> {
                baseFill = selected ? StudioTheme.ACCENT : StudioTheme.ACCENT_SURFACE;
                hoverFill = selected ? StudioTheme.ACCENT_HOVER : 0xFF3E1C21;
                border = button.active ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE;
                textColor = selected ? 0xFFFFFFFF : (button.active ? StudioTheme.TEXT_DANGER : StudioTheme.TEXT_MUTED);
            }
            case TILE -> {
                baseFill = selected ? StudioTheme.ACCENT_SURFACE : StudioTheme.SURFACE_SUBTLE;
                hoverFill = selected ? 0xFF351B21 : StudioTheme.SURFACE_HOVER;
                border = selected ? StudioTheme.ACCENT_BORDER
                        : (hoverAmt > 0.4f ? StudioTheme.HAIRLINE_STRONG : StudioTheme.HAIRLINE);
                textColor = selected ? StudioTheme.TEXT_PRIMARY
                        : UiMotion.lerpColor(StudioTheme.TEXT_SECONDARY, StudioTheme.TEXT_PRIMARY, hoverAmt);
            }
            case ICON, SECONDARY -> {
                baseFill = selected ? StudioTheme.ACCENT_SURFACE : StudioTheme.SURFACE_SUBTLE;
                hoverFill = selected ? 0xFF351B21 : StudioTheme.SURFACE_HOVER;
                border = selected ? StudioTheme.ACCENT_BORDER
                        : ((keyboardNavigation && button.isFocused()) || hoverAmt > 0.4f
                                ? StudioTheme.HAIRLINE_STRONG
                                : StudioTheme.HAIRLINE);
                textColor = selected ? StudioTheme.TEXT_PRIMARY
                        : (button.active ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            }
            default -> {
            }
        }

        int fill = button.active ? UiMotion.lerpColor(baseFill, hoverFill, hoverAmt) : StudioTheme.CONTROL_DISABLED;
        if (!button.active && visual.style() != ButtonStyle.PRIMARY) {
            border = StudioTheme.HAIRLINE;
            textColor = StudioTheme.TEXT_MUTED;
        }

        StudioTheme.drawRoundedPanel(context, x, y, w, h, 3, fill, border);
        if (button.active && (hoverAmt > 0.05f || visual.style() == ButtonStyle.PRIMARY)) {
            int alpha = visual.style() == ButtonStyle.PRIMARY ? 24 : Math.round(hoverAmt * 18);
            StudioTheme.drawSurfaceSheen(context, x, y, w, h, alpha);
        }
        if (keyboardNavigation && button.isFocused()) {
            StudioTheme.drawFocusRing(context, x, y, w, h, 3);
        }

        if (visual.style() == ButtonStyle.ICON) {
            String raw = button.getMessage().getString();
            if ("↺".equals(raw)) {
                StudioTheme.drawResetIcon(context, x + w / 2, y + h / 2, textColor);
                return;
            }
            if ("×".equals(raw)) {
                StudioTheme.drawCloseIcon(context, x + w / 2, y + h / 2, textColor);
                return;
            }
        }

        if (visual.style() == ButtonStyle.TILE && selected) {
            int dotX = x + w - 9;
            int dotY = y + h / 2 - 2;
            context.fill(dotX, dotY, dotX + 4, dotY + 4, StudioTheme.ACCENT);
        }

        int labelPad = visual.style() == ButtonStyle.TILE && selected ? 14 : 8;
        Component label = fitButtonLabel(button.getMessage(), Math.max(8, w - labelPad));
        context.centeredText(font, label, x + w / 2, y + (h - font.lineHeight) / 2 + 1, textColor);
    }

    private void renderAnimatedToggle(GuiGraphicsExtractor context, int x, int y, int w, int h,
                                      boolean selected, boolean hovered, boolean active,
                                      String animKey, float dt) {
        String key = animKey != null ? animKey : ("toggle:" + x + ":" + y);
        UiMotion.Spring spring = toggleSprings.computeIfAbsent(key,
                k -> new UiMotion.Spring(selected ? 1.0f : 0.0f));
        float progress = spring.step(selected ? 1.0f : 0.0f, 340.0f, 26.0f, dt);
        float clamped = Mth.clamp(progress, 0.0f, 1.0f);

        int trackW = Math.min(36, w);
        int trackH = Math.min(18, h);
        int trackX = x + w - trackW;
        int trackY = y + (h - trackH) / 2;

        int offFill = hovered ? StudioTheme.SURFACE_HOVER : StudioTheme.SURFACE_ACTIVE;
        int onFill = hovered ? StudioTheme.ACCENT_HOVER : StudioTheme.ACCENT;
        int fill = active ? UiMotion.lerpColor(offFill, onFill, clamped) : StudioTheme.CONTROL_DISABLED;
        int border = active
                ? UiMotion.lerpColor(StudioTheme.HAIRLINE_STRONG, StudioTheme.ACCENT_HOVER, clamped)
                : StudioTheme.HAIRLINE;
        StudioTheme.drawPill(context, trackX, trackY, trackW, trackH, fill, border);

        // Volume-preserving squash & stretch mid-flight
        int baseKnob = trackH - 6;
        float midFlight = (float) Math.sin(Math.PI * clamped);
        int stretchW = Math.round(midFlight * 3.0f);
        int knobW = baseKnob + stretchW;
        int knobH = baseKnob - (stretchW >= 2 ? 1 : 0);
        int knobTravel = trackW - 6 - knobW;
        int knobX = trackX + 3 + Math.round(knobTravel * clamped);
        int knobY = trackY + (trackH - knobH) / 2;
        int knobColor = active ? 0xFFF7F8FA : StudioTheme.TEXT_MUTED;
        StudioTheme.drawRoundedRect(context, knobX, knobY, knobW, knobH, 2, knobColor);
    }

    private void renderScrollbar(GuiGraphicsExtractor context, int mouseX, int mouseY, float dt) {
        if (!isScrollable()) {
            scrollbarHoverAmt = 0.0f;
            return;
        }
        int trackX = getScrollbarX();
        int vpTop = getContentViewportTop();
        int vpH = getContentViewportHeight();
        boolean hovered = inside(mouseX, mouseY, trackX - 3, vpTop, SCROLLBAR_WIDTH + 6, vpH);
        if (hovered || draggingScrollbar) {
            context.requestCursor(CursorTypes.POINTING_HAND);
        }
        scrollbarHoverAmt = UiMotion.damp(scrollbarHoverAmt, (hovered || draggingScrollbar) ? 1.0f : 0.0f, 16.0f, dt);

        if (scrollbarHoverAmt > 0.04f) {
            StudioTheme.drawRoundedRect(context, trackX, vpTop, SCROLLBAR_WIDTH, vpH, 2,
                    UiMotion.scaleAlpha(StudioTheme.SURFACE_SUBTLE, scrollbarHoverAmt));
        }

        int thumbH = getScrollbarThumbHeight();
        int thumbY = getScrollbarThumbY();
        int widthPx = (hovered || draggingScrollbar) ? SCROLLBAR_WIDTH : (SCROLLBAR_WIDTH - 1);
        int drawX = trackX + (SCROLLBAR_WIDTH - widthPx);
        int color = draggingScrollbar
                ? StudioTheme.ACCENT_HOVER
                : UiMotion.lerpColor(StudioTheme.HAIRLINE_STRONG, StudioTheme.TEXT_MUTED, scrollbarHoverAmt);
        StudioTheme.drawRoundedRect(context, drawX, thumbY, widthPx, thumbH, 2, color);
    }

    private void renderToast(GuiGraphicsExtractor context) {
        if (toastTimer <= 0f || toastMessage == null || toastMessage.isBlank()) {
            return;
        }
        float elapsed = TOAST_TOTAL_SECONDS - toastTimer;
        float alpha;
        int dx = 0;
        int dy = 0;
        if (elapsed < 0.22f) {
            float tIn = Mth.clamp(elapsed / 0.22f, 0.0f, 1.0f);
            dx = Math.round(-10.0f * (1.0f - UiMotion.easeOutCubic(tIn)));
            dy = Math.round(10.0f * (1.0f - UiMotion.easeInOutCubic(tIn)));
            alpha = UiMotion.easeOutCubic(tIn);
        } else if (toastTimer < 0.18f) {
            float tOut = 1.0f - Mth.clamp(toastTimer / 0.18f, 0.0f, 1.0f);
            dy = Math.round(8.0f * UiMotion.easeInCubic(tOut));
            alpha = 1.0f - UiMotion.easeInCubic(tOut);
        } else {
            alpha = 1.0f;
        }

        int iconSlotW = 14;
        int tw = Math.min(getShellWidth() - 32, iconSlotW + font.width(toastMessage) + 20);
        int th = 22;
        int tx = getShellLeft() + (getShellWidth() - tw) / 2 + dx;
        int ty = getFooterTop() - th - 8 + dy;

        if (alpha > 0.3f) {
            StudioTheme.drawElevatedShadow(context, tx, ty, tw, th, 4, 2);
        }
        int fill = UiMotion.scaleAlpha(toastDanger ? StudioTheme.ACCENT_SURFACE : StudioTheme.SURFACE_ACTIVE, alpha);
        int border = UiMotion.scaleAlpha(toastDanger ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE_STRONG, alpha);
        int glyphColor = UiMotion.scaleAlpha(toastDanger ? StudioTheme.TEXT_DANGER : StudioTheme.TEXT_SUCCESS, alpha);
        int textColor = UiMotion.scaleAlpha(toastDanger ? StudioTheme.TEXT_DANGER : StudioTheme.TEXT_PRIMARY, alpha);

        StudioTheme.drawPill(context, tx, ty, tw, th, fill, border);
        int iconCx = tx + 11;
        int iconCy = ty + th / 2;
        if (toastDanger) {
            StudioTheme.drawAlertIcon(context, iconCx, iconCy, glyphColor);
        } else {
            StudioTheme.drawCheckIcon(context, iconCx, iconCy, glyphColor);
        }
        context.text(font, toastMessage, tx + 8 + iconSlotW, ty + (th - font.lineHeight) / 2 + 1, textColor, false);
    }

    public void drawSectionHeader(GuiGraphicsExtractor context, String title, String subtitle, int x, int y) {
        float alpha = Math.max(0.35f, getTabTransitionAlpha());
        context.fill(x, y, x + 2, y + 9, UiMotion.scaleAlpha(StudioTheme.ACCENT, alpha));
        context.text(font, title, x + 6, y, UiMotion.scaleAlpha(StudioTheme.TEXT_PRIMARY, alpha), false);
        if (subtitle != null && !subtitle.isBlank()) {
            context.text(font, subtitle, x + 6, y + 12, UiMotion.scaleAlpha(StudioTheme.TEXT_MUTED, alpha), false);
        }
    }

    public int measureSettingHelpLines(String text, int sectionWidth, int controlWidth) {
        boolean stacked = useStackedSettingRowLayout(sectionWidth, controlWidth);
        int maxWidth = stacked
                ? Math.max(40, sectionWidth)
                : Math.max(40, sectionWidth - controlWidth - INLINE_CONTROL_GAP);
        int maxLines = stacked ? 1 : 2;
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
        return Math.max(1, Math.min(maxLines, lines.size()));
    }

    public void drawSectionDivider(GuiGraphicsExtractor context, int x, int y, int width) {
        StudioTheme.drawHairlineH(context, x, y, width, StudioTheme.HAIRLINE);
    }

    public void drawMutedText(GuiGraphicsExtractor context, String text, int x, int y) {
        context.text(font, text, x, y, StudioTheme.TEXT_MUTED, false);
    }

    public void drawSettingHelp(GuiGraphicsExtractor context, String text, SettingRowLayout row,
                                int cardX, int cardWidth) {
        int right = row.stacked()
                ? cardX + cardWidth
                : row.controlX() - INLINE_CONTROL_GAP;
        int maxWidth = Math.max(40, right - row.labelX());
        int maxLines = row.stacked() ? 1 : 2;
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            context.text(font, lines.get(i), row.labelX(), row.helpY() + i * 9,
                    StudioTheme.TEXT_MUTED, false);
        }
    }

    public void drawDangerText(GuiGraphicsExtractor context, String text, int x, int y) {
        context.text(font, text, x, y, StudioTheme.TEXT_DANGER, false);
    }

    public void drawTextField(GuiGraphicsExtractor context, EditBox field, boolean valid) {
        int x = field.getX() - 4;
        int y = field.getY() - 3;
        int w = field.getWidth() + 8;
        int h = field.getHeight() + 6;
        int border = !valid ? StudioTheme.TEXT_DANGER
                : (field.isFocused() ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE);
        StudioTheme.drawRoundedPanel(context, x, y, w, h, 3, StudioTheme.SURFACE_SUBTLE, border);
        if (field.isFocused() && valid) {
            StudioTheme.drawFocusRing(context, x, y, w, h, 3);
        }
    }

    public Button addThemedButton(Component message, Consumer<Button> action,
                                  int x, int y, int width, int height,
                                  ButtonStyle style, BooleanSupplier selected) {
        return addThemedButton(message, action, x, y, width, height, style, selected, null);
    }

    public Button addThemedButton(Component message, Consumer<Button> action,
                                  int x, int y, int width, int height,
                                  ButtonStyle style, BooleanSupplier selected, String animKey) {
        Button button = buildThemedButton(message, action, x, y, width, height, style, selected, true, animKey);
        return addChild(button);
    }

    public Button addAnimatedToggle(String animKey, BooleanSupplier state, Runnable onToggle,
                                    int x, int y, int width, int height) {
        Button button = buildThemedButton(
                Component.empty(),
                ignored -> onToggle.run(),
                x, y, width, height,
                ButtonStyle.TOGGLE, state, true, animKey
        );
        return addChild(button);
    }

    public void registerToggleRowHitArea(int x, int logicalY, int width, int height,
                                         int controlX, int controlW, Runnable onToggle) {
        toggleRowHits.add(new ClickableRowHit(x, logicalY, width, height, controlX, controlW, onToggle));
    }

    public void addSegmentedControl(String groupKey, List<SegmentOption> options, IntSupplier selectedValue,
                                    IntConsumer onSelect, int x, int y, int totalWidth, int height) {
        if (options.isEmpty()) {
            return;
        }
        int logicalY = y - getContentViewportTop() + (int) Math.round(scrollCurrent);
        List<Button> buttons = new ArrayList<>(options.size());
        int count = options.size();
        int segW = totalWidth / count;
        int curX = x;
        for (int i = 0; i < count; i++) {
            SegmentOption opt = options.get(i);
            int bw = (i == count - 1) ? (x + totalWidth - curX) : segW;
            Button btn = buildThemedButton(
                    Component.translatable(opt.labelKey()),
                    ignored -> onSelect.accept(opt.value()),
                    curX, y, bw, height,
                    ButtonStyle.SEGMENT, () -> selectedValue.getAsInt() == opt.value(), true, null
            );
            addChild(btn);
            buttons.add(btn);
            curX += bw;
        }
        segmentedGroups.add(new SegmentedGroup(groupKey, x, logicalY, totalWidth, height, buttons, options, selectedValue));
    }

    private Button addFixedThemedButton(Component message, Consumer<Button> action,
                                        int x, int y, int width, int height,
                                        ButtonStyle style, BooleanSupplier selected, String animKey) {
        Button button = buildThemedButton(message, action, x, y, width, height, style, selected, false, animKey);
        return addRenderableWidget(button);
    }

    private Button buildThemedButton(Component message, Consumer<Button> action,
                                     int x, int y, int width, int height,
                                     ButtonStyle style, BooleanSupplier selected, boolean content, String animKey) {
        Button.Builder builder = Button.builder(message, btn -> {
            buttonPress.put(btn, 1.0f);
            action.accept(btn);
        }).bounds(x, y, width, height);
        if (font != null && !message.getString().isEmpty() && font.width(message) > Math.max(8, width - 8)) {
            builder.tooltip(Tooltip.create(message));
        }
        Button button = builder.build();
        button.setAlpha(0.0F);
        themedButtons.put(button, new ButtonVisual(style, selected, content, animKey));
        return button;
    }

    private Component fitButtonLabel(Component message, int maxWidth) {
        if (font.width(message) <= maxWidth) {
            return message;
        }
        String ellipsis = "...";
        int labelWidth = Math.max(0, maxWidth - font.width(ellipsis));
        return Component.literal(font.plainSubstrByWidth(message.getString(), labelWidth) + ellipsis);
    }

    private String versionLabel() {
        return FabricLoader.getInstance().getModContainer("suomitiertagger")
                .map(container -> "v" + container.getMetadata().getVersion().getFriendlyString())
                .orElse("settings");
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean consumed) {
        keyboardNavigation = false;
        if (isContentVisible() && currentTab == Tab.COLORS && colorsTab.isColorPickerOpen()) {
            return colorsTab.handlePickerMouseClicked(click.x(), click.y(), click.button());
        }
        if (handleMouseClicked(click.x(), click.y(), click.button())) {
            return true;
        }
        boolean insideViewport = isPointInsideContentViewport(click.x(), click.y());
        List<AbstractWidget> suppressed = null;
        if (!insideViewport && isContentVisible()) {
            suppressed = new ArrayList<>();
            for (AbstractWidget widget : contentWidgets) {
                if (widget.visible) {
                    widget.visible = false;
                    suppressed.add(widget);
                }
            }
        }
        try {
            return super.mouseClicked(click, consumed);
        } finally {
            if (suppressed != null) {
                for (AbstractWidget widget : suppressed) {
                    widget.visible = true;
                }
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (isContentVisible() && currentTab == Tab.COLORS && colorsTab.isColorPickerOpen()) {
            return true;
        }
        if (!isContentVisible() || !isPointInsideContent(mouseX, mouseY) || !isScrollable()) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        setScrollTarget(scrollTarget - verticalAmount * SCROLL_STEP);
        return true;
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button) {
        if (isContentVisible() && button == InputConstants.MOUSE_BUTTON_LEFT && isScrollable()
                && inside(mouseX, mouseY, getScrollbarX() - 3, getContentViewportTop(),
                        SCROLLBAR_WIDTH + 6, getContentViewportHeight())) {
            draggingScrollbar = true;
            updateScrollFromThumb(mouseY);
            return true;
        }

        if (isStageVisible() && previewStage.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        if (isContentVisible() && isPointInsideContentViewport(mouseX, mouseY)) {
            if (currentTab == Tab.COLORS && colorsTab.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            if (button == InputConstants.MOUSE_BUTTON_LEFT && handleToggleRowClick(mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    private boolean handleToggleRowClick(double mouseX, double mouseY) {
        int scrollPx = (int) Math.round(scrollCurrent);
        int vpTop = getContentViewportTop();
        for (ClickableRowHit row : toggleRowHits) {
            int ry = vpTop + row.logicalY() - scrollPx;
            if (inside(mouseX, mouseY, row.x(), ry, row.width(), row.height())
                    && !inside(mouseX, mouseY, row.controlX(), ry, row.controlW(), row.height())) {
                row.onToggle().run();
                return true;
            }
        }
        return false;
    }

    protected boolean handleMouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (isContentVisible() && currentTab == Tab.COLORS && colorsTab.handlePickerMouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        if (handleScrollbarDragged(mouseY)) {
            return true;
        }
        if (isStageVisible()) {
            previewStage.mouseDragged(mouseX, mouseY, button);
        }
        return false;
    }

    protected void handleMouseReleased(double mouseX, double mouseY, int button) {
        if (currentTab == Tab.COLORS) {
            colorsTab.handlePickerMouseReleased();
        }
        finishScrollbarDrag();
    }

    protected boolean handleKeyPressed(int keyCode) {
        return handleKeyPressed(keyCode, false);
    }

    protected boolean handleKeyPressed(int keyCode, boolean controlDown) {
        if (keyCode == InputConstants.KEY_TAB
                || keyCode == InputConstants.KEY_UP
                || keyCode == InputConstants.KEY_DOWN
                || keyCode == InputConstants.KEY_LEFT
                || keyCode == InputConstants.KEY_RIGHT) {
            keyboardNavigation = true;
        }
        if (isContentVisible() && currentTab == Tab.COLORS && colorsTab.handlePickerKeyPressed(keyCode)) {
            return true;
        }
        if (isStageVisible() && previewStage.keyPressed(keyCode)) {
            return true;
        }
        if (controlDown && keyCode == InputConstants.KEY_S) {
            if (confirmCloseOpen) {
                saveAllSettings();
                confirmCloseOpen = false;
                onClose();
                return true;
            }
            if (dirty) {
                saveAllSettings();
                showToast(I18n.get("tt.toast.saved"), false);
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            if (confirmCloseOpen) {
                confirmCloseOpen = false;
                rebuildScreenWidgets();
                return true;
            }
            for (GuiEventListener child : children()) {
                if (child instanceof EditBox box && box.isFocused()) {
                    box.setFocused(false);
                    return true;
                }
            }
            return false;
        }
        if (!controlDown && !isAnyEditBoxFocused()) {
            switch (keyCode) {
                case InputConstants.KEY_1 -> { switchTab(Tab.GENERAL); return true; }
                case InputConstants.KEY_2 -> { switchTab(Tab.KIT); return true; }
                case InputConstants.KEY_3 -> { switchTab(Tab.COLORS); return true; }
                case InputConstants.KEY_4 -> { switchTab(Tab.ADVANCED); return true; }
                default -> { }
            }
        }
        return false;
    }

    private boolean isAnyEditBoxFocused() {
        for (GuiEventListener child : children()) {
            if (child instanceof EditBox box && box.isFocused()) {
                return true;
            }
        }
        return false;
    }

    protected boolean handleScrollbarDragged(double mouseY) {
        if (!draggingScrollbar) {
            return false;
        }
        updateScrollFromThumb(mouseY);
        return true;
    }

    protected void finishScrollbarDrag() {
        draggingScrollbar = false;
    }

    private void updateScrollFromThumb(double mouseY) {
        int trackHeight = getContentViewportHeight() - getScrollbarThumbHeight();
        if (trackHeight <= 0) {
            setScrollTarget(0);
            return;
        }
        double thumbTop = mouseY - getScrollbarThumbHeight() / 2.0;
        double clamped = Mth.clamp(thumbTop, getContentViewportTop(),
                getContentViewportBottom() - getScrollbarThumbHeight());
        double progress = (clamped - getContentViewportTop()) / (double) trackHeight;
        setScrollTarget(progress * getMaxContentScroll());
    }

    private void setScrollTarget(double target) {
        scrollTarget = Mth.clamp(target, 0.0, getMaxContentScroll());
    }

    private void clampScrollTargets() {
        int max = getMaxContentScroll();
        scrollTarget = Mth.clamp(scrollTarget, 0.0, max);
        scrollCurrent = Mth.clamp(scrollCurrent, 0.0, max);
    }

    private void updateContentWidgetPositions() {
        int vpTop = getContentViewportTop();
        int vpBottom = getContentViewportBottom();
        int scrollPx = (int) Math.round(scrollCurrent);
        for (AbstractWidget widget : contentWidgets) {
            Integer baseY = contentWidgetBaseY.get(widget);
            if (baseY != null) {
                widget.setY(vpTop + baseY - scrollPx);
            }
            boolean visible = isContentVisible()
                    && !hiddenContentWidgets.contains(widget)
                    && widget.getY() + widget.getHeight() > vpTop
                    && widget.getY() < vpBottom;
            widget.visible = visible;
            widget.active = visible;
        }
    }

    private PlayerPreviewStage.LivePreviewState buildLivePreviewState() {
        String focusedColor = (currentTab == Tab.COLORS && isContentVisible())
                ? colorsTab.getHoveredOrEditingCode()
                : null;
        return new PlayerPreviewStage.LivePreviewState(
                generalTab.isEnabled(),
                generalTab.isWorld(),
                generalTab.isTab(),
                generalTab.isChat(),
                generalTab.isSelf(),
                generalTab.isPeak(),
                generalTab.getSeparatorMode(),
                generalTab.getSlotPosition(),
                kitTab.getSelectedKit(),
                code -> colorsTab.currentColor(code),
                focusedColor
        );
    }

    public Screen getParent() { return parent; }
    public int getShellLeft() { return (width - getShellWidth()) / 2; }
    public int getShellTop() { return (height - getShellHeight()) / 2; }
    public int getShellWidth() { return Math.min(Math.max(320, width - OUTER_MARGIN * 2), 840); }
    public int getShellHeight() { return Math.min(Math.max(260, height - OUTER_MARGIN * 2), 460); }
    public int getShellRight() { return getShellLeft() + getShellWidth(); }

    private int getBrandRightX() {
        int logoX = getShellLeft() + SHELL_INSET;
        int titleX = logoX + 26;
        String brandText = getLayoutTier() == LayoutTier.WIDE ? "SuomiTierTagger" : "STT";
        return titleX + font.width(brandText);
    }

    public LayoutTier getLayoutTier() {
        int w = getShellWidth();
        if (w >= 620) {
            return LayoutTier.WIDE;
        }
        if (w >= 520) {
            return LayoutTier.MEDIUM;
        }
        return LayoutTier.NARROW;
    }

    public boolean isNarrowLayout() {
        return getLayoutTier() == LayoutTier.NARROW;
    }

    public boolean isStageVisible() {
        return !isNarrowLayout() || showStageOnNarrow;
    }

    public boolean isContentVisible() {
        return !isNarrowLayout() || !showStageOnNarrow;
    }

    public int getStageWidth() {
        if (isNarrowLayout()) {
            return getShellWidth() - SHELL_INSET * 2;
        }
        if (getLayoutTier() == LayoutTier.MEDIUM) {
            return 216;
        }
        return Mth.clamp(getShellWidth() * 40 / 100, 232, 310);
    }

    public int getStageX() {
        if (isNarrowLayout()) {
            return getShellLeft() + SHELL_INSET;
        }
        return getShellRight() - SHELL_INSET - getStageWidth();
    }

    public int getStageY() {
        return getShellTop() + HEADER_HEIGHT + 8;
    }

    public int getStageHeight() {
        return Math.max(200, getFooterTop() - getStageY() - 8);
    }

    public int getContentBoundsLeft() {
        return getShellLeft() + SHELL_INSET;
    }

    public int getContentBoundsTop() {
        return getShellTop() + HEADER_HEIGHT + 8;
    }

    public int getContentBoundsWidth() {
        if (isNarrowLayout()) {
            return getShellWidth() - SHELL_INSET * 2;
        }
        return getStageX() - 16 - getContentBoundsLeft();
    }

    public int getContentBoundsHeight() {
        return getFooterTop() - getContentBoundsTop() - 8;
    }

    public int getContentViewportLeft() { return getContentBoundsLeft(); }
    public int getContentViewportTop() { return getContentBoundsTop(); }
    public int getContentViewportRight() { return getContentViewportLeft() + getContentViewportWidth(); }
    public int getContentViewportBottom() { return getContentViewportTop() + getContentViewportHeight(); }

    public int getContentViewportWidth() {
        return Math.max(120, getContentBoundsWidth() - SCROLLBAR_GUTTER - SCROLLBAR_WIDTH);
    }

    public int getContentViewportHeight() {
        return Math.max(80, getContentBoundsHeight());
    }

    public int getContentX() { return getContentViewportLeft(); }
    public int getContentWidth() { return getContentViewportWidth(); }

    public int contentY(int logicalY) {
        return getContentViewportTop() + logicalY - (int) Math.round(scrollCurrent);
    }

    public int getContentScroll() { return (int) Math.round(scrollCurrent); }

    public int getSectionGap() { return 14; }
    public int getRowHeight() { return 28; }
    public int getStackedRowHeight() { return STACKED_ROW_HEIGHT; }

    public int getControlWidth() {
        return switch (getLayoutTier()) {
            case WIDE -> 148;
            case MEDIUM -> 124;
            case NARROW -> 112;
        };
    }

    public int getControlHeight() { return 20; }

    public SettingRowLayout layoutAdaptiveSettingRow(int sectionX, int sectionWidth, int sectionLogicalY,
                                                     int rowOffset, int controlWidth) {
        if (!useStackedSettingRowLayout(sectionWidth, controlWidth)) {
            int labelX = sectionX;
            int controlX = sectionX + sectionWidth - controlWidth;
            int labelY = contentY(sectionLogicalY + rowOffset);
            return new SettingRowLayout(labelX, labelY, labelY + 11, controlX, labelY,
                    controlWidth, getControlHeight(), false, getRowHeight());
        }
        int labelX = sectionX;
        int labelY = contentY(sectionLogicalY + rowOffset);
        int controlY = labelY + STACKED_CONTROL_TOP_GAP + 12;
        return new SettingRowLayout(labelX, labelY, labelY + 11, labelX, controlY,
                Math.min(sectionWidth, Math.max(controlWidth, 148)), getControlHeight(), true, STACKED_ROW_HEIGHT);
    }

    public boolean useStackedSettingRowLayout(int sectionWidth, int controlWidth) {
        int labelWidth = sectionWidth - controlWidth - INLINE_CONTROL_GAP;
        return labelWidth < MIN_INLINE_LABEL_WIDTH;
    }

    public int getFooterLeft() { return getShellLeft(); }
    public int getFooterTop() { return getShellTop() + getShellHeight() - FOOTER_HEIGHT; }
    public int getFooterWidth() { return getShellWidth(); }
    public int getFooterRight() { return getFooterLeft() + getFooterWidth(); }

    public int getPrimaryTextColor() { return StudioTheme.TEXT_PRIMARY; }
    public int getMutedTextColor() { return StudioTheme.TEXT_MUTED; }
    public int getAccentColor() { return StudioTheme.ACCENT; }

    public Minecraft getClient() { return Minecraft.getInstance(); }
    public Font getFont() { return font; }

    public int getCurrentTabContentHeight() {
        return switch (currentTab) {
            case GENERAL -> generalTab.getContentHeight();
            case KIT -> kitTab.getContentHeight();
            case COLORS -> colorsTab.getContentHeight();
            case ADVANCED -> advancedTab.getContentHeight();
        };
    }

    public int getMaxContentScroll() {
        return Math.max(0, getCurrentTabContentHeight() - getContentViewportHeight() + 8);
    }

    public boolean isScrollable() {
        return getMaxContentScroll() > 0;
    }

    private int getScrollbarX() {
        return getContentBoundsLeft() + getContentBoundsWidth() - SCROLLBAR_WIDTH;
    }

    private int getScrollbarThumbHeight() {
        int totalHeight = getCurrentTabContentHeight();
        int viewportHeight = getContentViewportHeight();
        if (totalHeight <= 0) {
            return viewportHeight;
        }
        return Math.max(24, viewportHeight * viewportHeight / Math.max(viewportHeight, totalHeight));
    }

    private int getScrollbarThumbY() {
        int maxScroll = getMaxContentScroll();
        if (maxScroll <= 0) {
            return getContentViewportTop();
        }
        int trackHeight = getContentViewportHeight() - getScrollbarThumbHeight();
        return getContentViewportTop() + (int) Math.round(trackHeight * (scrollCurrent / maxScroll));
    }

    private boolean isPointInsideContent(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, getContentBoundsLeft(), getContentBoundsTop(),
                getContentBoundsWidth(), getContentBoundsHeight());
    }

    private boolean isPointInsideContentViewport(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, getContentViewportLeft(), getContentViewportTop(),
                getContentViewportWidth(), getContentViewportHeight());
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public <T extends GuiEventListener & Renderable & NarratableEntry> T addChild(T child) {
        if (buildingContentWidgets && child instanceof AbstractWidget widget) {
            int baseY = widget.getY() - getContentViewportTop() + (int) Math.round(scrollCurrent);
            contentWidgets.add(widget);
            contentWidgetBaseY.put(widget, baseY);
            return addWidget(child);
        }
        return addRenderableWidget(child);
    }

    public record SettingRowLayout(
            int labelX,
            int labelY,
            int helpY,
            int controlX,
            int controlY,
            int controlWidth,
            int controlHeight,
            boolean stacked,
            int rowHeight
    ) {}
}
