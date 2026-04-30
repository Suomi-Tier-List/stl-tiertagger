package com.tiertagger.config;

import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public class AdvancedConfigScreenBase extends Screen {
    private static final int TOPBAR_HEIGHT = 44;
    private static final int FOOTER_HEIGHT = 40;
    private static final int OUTER_MARGIN = 12;
    private static final int SHELL_INSET = 8;
    private static final int CONTENT_PADDING_WIDE = 16;
    private static final int CONTENT_PADDING_NARROW = 12;
    private static final int SCROLLBAR_WIDTH = 6;
    private static final int SCROLLBAR_GUTTER = 10;
    private static final int SCROLL_STEP = 28;
    private static final int INLINE_CONTROL_GAP = 12;
    private static final int MIN_INLINE_LABEL_WIDTH = 170;
    private static final int STACKED_CONTROL_TOP_GAP = 12;
    private static final int STACKED_ROW_HEIGHT = 50;


    private final Screen parent;
    private final Map<Tab, ButtonWidget> tabButtons = new EnumMap<>(Tab.class);
    private final List<ClickableWidget> contentWidgets = new ArrayList<>();

    private Tab currentTab = Tab.GENERAL;
    private GeneralTab generalTab;
    private KitTab kitTab;
    private ColorsTab colorsTab;
    private AdvancedTab advancedTab;

    private boolean buildingContentWidgets;
    private double contentScroll;
    private boolean draggingScrollbar;

    public enum Tab {
        GENERAL("Yleiset"),
        KIT("Kittivalinta"),
        COLORS("V\u00E4rit"),
        ADVANCED("Lis\u00E4asetukset");

        final String displayName;

        Tab(String displayName) {
            this.displayName = displayName;
        }
    }

    public enum LayoutTier {
        WIDE,
        MEDIUM,
        NARROW
    }

    public AdvancedConfigScreenBase(Screen parent) {
        super(Text.literal("SuomiTierTaggerin asetukset"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        ensureTabs();
        clampScroll();
        rebuildWidgets();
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

    private void rebuildWidgets() {
        clearChildren();
        tabButtons.clear();
        contentWidgets.clear();

        initTabButtons();
        initFooterButtons();

        buildingContentWidgets = true;
        initCurrentTab();
        buildingContentWidgets = false;

        refreshContentWidgetVisibility();
    }

    private void initTabButtons() {
        int count = Tab.values().length;
        int left = getTabStripLeft() + getBarPadding();
        int availableWidth = getTabStripWidth() - getBarPadding() * 2;
        int gap = getTabGap();
        int buttonWidth = Math.max(68, (availableWidth - gap * (count - 1)) / count);
        int totalWidth = buttonWidth * count + gap * (count - 1);
        int startX = left + Math.max(0, (availableWidth - totalWidth) / 2);
        int y = getTabStripTop() + TOPBAR_HEIGHT - 18 - 4;

        for (int i = 0; i < count; i++) {
            Tab tab = Tab.values()[i];
            int x = startX + i * (buttonWidth + gap);
            ButtonWidget button = ButtonWidget.builder(Text.literal(tab.displayName), ignored -> switchTab(tab))
                    .dimensions(x, y, buttonWidth, 22)
                    .build();
            tabButtons.put(tab, addDrawableChild(button));
        }
    }

    private void initFooterButtons() {
        int footerY = getFooterTop() + 13;
        int innerLeft = getFooterLeft() + getBarPadding();
        int innerWidth = getFooterWidth() - getBarPadding() * 2;
        int gap = getLayoutTier() == LayoutTier.NARROW ? 8 : 10;

        int doneWidth = Math.min(110, Math.max(88, innerWidth / 2 - gap / 2));
        int cancelWidth = Math.min(96, Math.max(82, innerWidth - doneWidth - gap));
        int totalWidth = doneWidth + cancelWidth + gap;
        int startX = innerLeft + Math.max(0, innerWidth - totalWidth);

        ButtonWidget cancel = ButtonWidget.builder(Text.literal("Peruuta"),
                ignored -> MinecraftClient.getInstance().setScreen(parent)
        ).dimensions(startX, footerY, cancelWidth, 20).build();
        addDrawableChild(cancel);

        ButtonWidget done = ButtonWidget.builder(Text.literal("Tallenna"), ignored -> {
            saveAllSettings();
            close();
        }).dimensions(startX + cancelWidth + gap, footerY, doneWidth, 20).build();
        addDrawableChild(done);
    }

    private void switchTab(Tab tab) {
        if (tab == currentTab) {
            return;
        }
        currentTab = tab;
        contentScroll = 0;
        draggingScrollbar = false;
        rebuildWidgets();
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
    }

    public void reloadAllTabsFromConfig() {
        ConfigManager.clearCache();
        generalTab.reloadFromConfig();
        kitTab.reloadFromConfig();
        colorsTab.reloadFromConfig();
        advancedTab.reloadFromConfig();
        contentScroll = 0;
        draggingScrollbar = false;
        rebuildWidgets();
    }

    public void refreshCurrentView() {
        clampScroll();
        rebuildWidgets();
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderScrim(context);
        renderShell(context);

        context.enableScissor(getContentViewportLeft(), getContentViewportTop(), getContentViewportRight(), getContentViewportBottom());
        renderCurrentTabBackground(context, mouseX, mouseY, delta);
        context.disableScissor();

        super.render(context, mouseX, mouseY, delta);
        renderScrollbar(context);
    }

    private void renderCurrentTabBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        switch (currentTab) {
            case GENERAL -> generalTab.render(context, mouseX, mouseY, delta);
            case KIT -> kitTab.render(context, mouseX, mouseY, delta);
            case COLORS -> colorsTab.render(context, mouseX, mouseY, delta);
            case ADVANCED -> advancedTab.render(context, mouseX, mouseY, delta);
        }
    }

    private void renderScrim(DrawContext context) {
        OverlayTheme.drawScrim(context, width, height);
    }

    private void renderShell(DrawContext context) {
        OverlayTheme.drawPanel(context, getShellLeft(), getShellTop(), getShellWidth(), getShellHeight(),
                OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);

        int barLeft = getShellLeft() + SHELL_INSET;
        int barTop  = getShellTop() + SHELL_INSET;
        int barW    = getShellWidth() - SHELL_INSET * 2;
        context.fill(barLeft, barTop, barLeft + barW, barTop + TOPBAR_HEIGHT, 0xCC181B1F);
        context.fill(barLeft, barTop + TOPBAR_HEIGHT - 1, barLeft + barW, barTop + TOPBAR_HEIGHT, OverlayTheme.ACCENT_DIM);

        int titleX = barLeft + getBarPadding();
        int titleY = barTop + 8;
        context.drawTextWithShadow(textRenderer, "SuomiTierTagger", titleX, titleY, OverlayTheme.TEXT_PRIMARY);
        context.drawText(textRenderer, currentTab.displayName,
                barLeft + barW - getBarPadding() - textRenderer.getWidth(currentTab.displayName),
                barTop + 10, OverlayTheme.ACCENT, false);

        ButtonWidget activeTab = tabButtons.get(currentTab);
        if (activeTab != null) {
            context.fill(activeTab.getX() - 2, activeTab.getY() + activeTab.getHeight(),
                    activeTab.getX() + activeTab.getWidth() + 2,
                    activeTab.getY() + activeTab.getHeight() + 2, OverlayTheme.ACCENT);
        }

        int footerDivY = getFooterTop();
        context.fill(getFooterLeft(), footerDivY, getFooterLeft() + getFooterWidth(), footerDivY + 1, OverlayTheme.SHELL_EDGE_SOFT);
    }

    private void renderScrollbar(DrawContext context) {
        if (!isScrollable()) {
            return;
        }

        int trackX1 = getScrollbarX();
        int trackX2 = trackX1 + SCROLLBAR_WIDTH;
        int trackY1 = getContentViewportTop();
        int trackY2 = getContentViewportBottom();
        context.fill(trackX1, trackY1, trackX2, trackY2, 0x40101010);

        int thumbHeight = getScrollbarThumbHeight();
        int thumbY = getScrollbarThumbY();
        context.fill(trackX1, thumbY, trackX2, thumbY + thumbHeight, draggingScrollbar ? OverlayTheme.ACCENT : 0xAA8F7A60);
    }

    public void drawCard(DrawContext context, int x, int y, int width, int height, boolean accent) {
        OverlayTheme.drawDivider(context, x, y, width);
    }

    public void drawCardTitle(DrawContext context, String title, String subtitle, int x, int y) {
        context.drawTextWithShadow(textRenderer, title, x, y, OverlayTheme.TEXT_PRIMARY);
        if (subtitle != null && !subtitle.isBlank()) {
            context.drawText(textRenderer, subtitle, x, y + 12, OverlayTheme.TEXT_MUTED, false);
        }
    }

    public void drawMutedText(DrawContext context, String text, int x, int y) {
        context.drawText(textRenderer, text, x, y, OverlayTheme.TEXT_MUTED, false);
    }

    public void drawDangerText(DrawContext context, String text, int x, int y) {
        context.drawText(textRenderer, text, x, y, OverlayTheme.TEXT_DANGER, false);
    }

    public void drawSelectionFrame(DrawContext context, ClickableWidget widget) {
        int x1 = widget.getX() - 3;
        int y1 = widget.getY() - 3;
        int x2 = widget.getX() + widget.getWidth() + 3;
        int y2 = widget.getY() + widget.getHeight() + 3;
        OverlayTheme.drawPanel(context, x1, y1, x2 - x1, y2 - y1, 0xD5303339, OverlayTheme.ACCENT);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (!isPointInsideContent(mouseX, mouseY) || !isScrollable()) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }

        setContentScroll(contentScroll - verticalAmount * SCROLL_STEP);
        return true;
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

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // The custom shell fully replaces the vanilla menu background.
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && isScrollable() && inside(mouseX, mouseY, getScrollbarX() - 2, getContentViewportTop(), SCROLLBAR_WIDTH + 4, getContentViewportHeight())) {
            draggingScrollbar = true;
            updateScrollFromThumb(mouseY);
            return true;
        }

        if (currentTab == Tab.COLORS) {
            return colorsTab.mouseClicked(mouseX, mouseY, button);
        }
        return false;
    }

    private void updateScrollFromThumb(double mouseY) {
        int trackHeight = getContentViewportHeight() - getScrollbarThumbHeight();
        if (trackHeight <= 0) {
            setContentScroll(0);
            return;
        }

        double thumbTop = mouseY - getScrollbarThumbHeight() / 2.0;
        double clampedThumbTop = MathHelper.clamp((int) thumbTop, getContentViewportTop(), getContentViewportBottom() - getScrollbarThumbHeight());
        double progress = (clampedThumbTop - getContentViewportTop()) / (double) trackHeight;
        setContentScroll(progress * getMaxContentScroll());
    }

    private void setContentScroll(double scroll) {
        contentScroll = MathHelper.clamp((int) Math.round(scroll), 0, getMaxContentScroll());
        rebuildWidgets();
    }

    private void clampScroll() {
        contentScroll = MathHelper.clamp((int) Math.round(contentScroll), 0, getMaxContentScroll());
    }

    private void refreshContentWidgetVisibility() {
        int top = getContentViewportTop();
        int bottom = getContentViewportBottom();
        for (ClickableWidget widget : contentWidgets) {
            boolean visible = widget.getY() + widget.getHeight() > top && widget.getY() < bottom;
            widget.visible = visible;
            widget.active = visible;
        }
    }

    public Screen getParent() {
        return parent;
    }

    public int getShellLeft() {
        return (width - getShellWidth()) / 2;
    }

    public int getShellTop() {
        return (height - getShellHeight()) / 2;
    }

    public int getShellWidth() {
        return Math.min(Math.max(280, width - OUTER_MARGIN * 2), 820);
    }

    public int getShellHeight() {
        return Math.min(Math.max(250, height - OUTER_MARGIN * 2), 560);
    }

    public int getShellRight() {
        return getShellLeft() + getShellWidth();
    }

    public int getBarPadding() {
        return getLayoutTier() == LayoutTier.NARROW ? 12 : 18;
    }

    public int getTabStripLeft() {
        return getShellLeft() + SHELL_INSET;
    }

    public int getTabStripTop() {
        return getShellTop() + SHELL_INSET;
    }

    public int getTabStripWidth() {
        return getShellWidth() - SHELL_INSET * 2;
    }

    public int getTabGap() {
        return switch (getLayoutTier()) {
            case WIDE -> 8;
            case MEDIUM -> 6;
            case NARROW -> 4;
        };
    }

    public int getContentBoundsLeft() {
        return getShellLeft() + SHELL_INSET;
    }

    public int getContentBoundsTop() {
        return getShellTop() + SHELL_INSET + TOPBAR_HEIGHT + 4;
    }

    public int getContentBoundsWidth() {
        return getShellWidth() - SHELL_INSET * 2;
    }

    public int getContentBoundsHeight() {
        return getFooterTop() - getContentBoundsTop() - 8;
    }

    public int getContentPadding() {
        return getLayoutTier() == LayoutTier.NARROW ? CONTENT_PADDING_NARROW : CONTENT_PADDING_WIDE;
    }

    public int getContentViewportLeft() {
        return getContentBoundsLeft() + getContentPadding();
    }

    public int getContentViewportTop() {
        return getContentBoundsTop() + getContentPadding();
    }

    public int getContentViewportRight() {
        return getContentViewportLeft() + getContentViewportWidth();
    }

    public int getContentViewportBottom() {
        return getContentViewportTop() + getContentViewportHeight();
    }

    public int getContentViewportWidth() {
        return Math.max(120, getContentBoundsWidth() - getContentPadding() * 2 - SCROLLBAR_GUTTER - SCROLLBAR_WIDTH);
    }

    public int getContentViewportHeight() {
        return Math.max(80, getContentBoundsHeight() - getContentPadding() * 2);
    }

    public int getContentX() {
        return getContentViewportLeft();
    }

    public int getContentWidth() {
        return getContentViewportWidth();
    }

    public int contentY(int logicalY) {
        return getContentViewportTop() + logicalY - (int) contentScroll;
    }

    public int getContentBottomVisible() {
        return getContentViewportBottom();
    }

    public int getContentScroll() {
        return (int) contentScroll;
    }

    public int getCardPadding() {
        return getLayoutTier() == LayoutTier.NARROW ? 12 : 16;
    }

    public int getSectionGap() {
        return switch (getLayoutTier()) {
            case WIDE -> 14;
            case MEDIUM -> 12;
            case NARROW -> 10;
        };
    }

    public int getRowHeight() {
        return 30;
    }

    public int getControlWidth() {
        return switch (getLayoutTier()) {
            case WIDE -> 124;
            case MEDIUM -> 112;
            case NARROW -> 110;
        };
    }

    public int getControlHeight() {
        return 20;
    }

    public SettingRowLayout layoutSettingRow(int cardX, int cardWidth, int cardLogicalY, int rowOffset, int controlWidth) {
        int pad = getCardPadding();
        int labelX = cardX + pad;
        int controlX = cardX + cardWidth - pad - controlWidth;
        int labelY = contentY(cardLogicalY + rowOffset);
        return new SettingRowLayout(labelX, labelY, labelY + 13, controlX, labelY - 4, controlWidth, getControlHeight(), false, getRowHeight());
    }

    public SettingRowLayout layoutAdaptiveSettingRow(int cardX, int cardWidth, int cardLogicalY, int rowOffset, int controlWidth) {
        if (!useStackedSettingRowLayout(cardWidth, controlWidth)) {
            return layoutSettingRow(cardX, cardWidth, cardLogicalY, rowOffset, controlWidth);
        }

        int pad = getCardPadding();
        int labelX = cardX + pad;
        int controlX = labelX;
        int labelY = contentY(cardLogicalY + rowOffset);
        int controlY = labelY + STACKED_CONTROL_TOP_GAP + 14;
        return new SettingRowLayout(labelX, labelY, labelY + 13, controlX, controlY, controlWidth, getControlHeight(), true, STACKED_ROW_HEIGHT);
    }

    public boolean useStackedSettingRowLayout(int cardWidth, int controlWidth) {
        int innerWidth = Math.max(0, cardWidth - getCardPadding() * 2);
        int labelWidth = innerWidth - controlWidth - INLINE_CONTROL_GAP;
        return labelWidth < MIN_INLINE_LABEL_WIDTH;
    }

    public int getStackedRowHeight() {
        return STACKED_ROW_HEIGHT;
    }

    public LayoutTier getLayoutTier() {
        int viewportWidth = Math.max(0, getContentBoundsWidth() - CONTENT_PADDING_WIDE * 2);
        if (viewportWidth >= 620) {
            return LayoutTier.WIDE;
        }
        if (viewportWidth >= 460) {
            return LayoutTier.MEDIUM;
        }
        return LayoutTier.NARROW;
    }

    public boolean isNarrowLayout() {
        return getLayoutTier() == LayoutTier.NARROW;
    }

    public int getFooterLeft() {
        return getShellLeft() + SHELL_INSET;
    }

    public int getFooterTop() {
        return getShellTop() + getShellHeight() - FOOTER_HEIGHT - SHELL_INSET;
    }

    public int getFooterWidth() {
        return getShellWidth() - SHELL_INSET * 2;
    }

    public int getFooterRight() {
        return getFooterLeft() + getFooterWidth();
    }

    public int getPrimaryTextColor() {
        return OverlayTheme.TEXT_PRIMARY;
    }

    public int getMutedTextColor() {
        return OverlayTheme.TEXT_MUTED;
    }

    public int getAccentColor() {
        return OverlayTheme.ACCENT;
    }

    public MinecraftClient getClient() {
        return MinecraftClient.getInstance();
    }

    public TextRenderer getTextRenderer() {
        return textRenderer;
    }

    public int getScreenWidth() {
        return width;
    }

    public int getScreenHeight() {
        return height;
    }

    public int getCurrentTabContentHeight() {
        return switch (currentTab) {
            case GENERAL -> generalTab.getContentHeight();
            case KIT -> kitTab.getContentHeight();
            case COLORS -> colorsTab.getContentHeight();
            case ADVANCED -> advancedTab.getContentHeight();
        };
    }

    public int getMaxContentScroll() {
        return Math.max(0, getCurrentTabContentHeight() - getContentViewportHeight());
    }

    public boolean isScrollable() {
        return getMaxContentScroll() > 0;
    }

    private int getScrollbarX() {
        return getContentBoundsLeft() + getContentBoundsWidth() - getContentPadding() - SCROLLBAR_WIDTH;
    }

    private int getScrollbarThumbHeight() {
        int totalHeight = getCurrentTabContentHeight();
        int viewportHeight = getContentViewportHeight();
        if (totalHeight <= 0) {
            return viewportHeight;
        }
        return Math.max(24, viewportHeight * viewportHeight / totalHeight);
    }

    private int getScrollbarThumbY() {
        int maxScroll = getMaxContentScroll();
        if (maxScroll <= 0) {
            return getContentViewportTop();
        }
        int trackHeight = getContentViewportHeight() - getScrollbarThumbHeight();
        return getContentViewportTop() + (int) Math.round(trackHeight * (contentScroll / maxScroll));
    }

    private boolean isPointInsideContent(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, getContentBoundsLeft(), getContentBoundsTop(), getContentBoundsWidth(), getContentBoundsHeight());
    }

    private boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public <T extends Element & Drawable & Selectable> T addChild(T child) {
        if (buildingContentWidgets && child instanceof ClickableWidget clickable) {
            contentWidgets.add(clickable);
        }
        return addDrawableChild(child);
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
    ) {
    }
}
