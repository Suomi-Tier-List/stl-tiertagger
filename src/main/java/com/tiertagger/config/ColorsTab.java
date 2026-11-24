package com.tiertagger.config;

import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.OverlayTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public class ColorsTab {
    private static final String[] HT_CODES = {"HT1", "HT2", "HT3", "HT4", "HT5"};
    private static final String[] LT_CODES = {"LT1", "LT2", "LT3", "LT4", "LT5"};
    private static final String[] EXTRA_CODES = {"SEPARATOR_STATIC", "PEAK_INDICATOR"};
    private static final String[] EXTRA_LABEL_KEYS = {"tt.colors.separator", "tt.colors.peak"};
    private static final String[] EXTRA_HINT_KEYS = {"tt.colors.separator_hint", "tt.colors.peak_hint"};
    private static final String[] PREVIEW_KITS = {
            "Sword", "Axe", "Crystal", "NethPot", "Mace",
            "UHC", "DiaPot", "SMP", "Spear", "Sword"
    };
    private static final Identifier KIT_ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final int PREVIEW_ICON_SLOT_WIDTH = 12;

    private static final int FIELD_WIDTH = 66;
    private static final int PREVIEW_SIZE = 18;
    private static final int RESET_WIDTH = 18;
    private static final int GROUP_WIDTH = FIELD_WIDTH + 6 + PREVIEW_SIZE + 4 + RESET_WIDTH;

    private static final int PRESET_HEADER_HEIGHT = 38;
    private static final int PRESET_CARD_HEIGHT = 76;
    private static final int PRESET_CARD_HEIGHT_STACKED = 60;
    private static final int PRESET_CARD_GAP = 6;
    private static final int PRESET_FOOTER_HEIGHT = 10;

    private static final int COMPARISON_CARD_HEIGHT = 336;
    private static final int STACKED_CARD_HEIGHT = 448;

    private final AdvancedConfigScreen parent;
    private final Map<String, EditBox> fields = new LinkedHashMap<>();
    private final Map<String, PreviewBounds> previews = new LinkedHashMap<>();
    private final Map<String, String> tempColors = new LinkedHashMap<>();
    private boolean suppressFieldListener;

    public ColorsTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        tempColors.clear();
        var cfg = ConfigManager.get();
        if (cfg.tierColors != null) {
            tempColors.putAll(cfg.tierColors);
        }
        for (String code : HT_CODES) tempColors.putIfAbsent(code, ConfigManager.defaultColorHex(code));
        for (String code : LT_CODES) tempColors.putIfAbsent(code, ConfigManager.defaultColorHex(code));
        for (String code : EXTRA_CODES) tempColors.putIfAbsent(code, ConfigManager.defaultColorHex(code));
    }

    public int getLiveColor(String code) {
        return currentColor(code);
    }

    public void init() {
        fields.clear();
        previews.clear();
        Layout layout = layout();

        int resetAllW = 86;
        int resetAllX = layout.cardX() + layout.cardWidth() - parent.getCardPadding() - resetAllW;
        parent.addThemedButton(Component.translatable("tt.colors.reset_all"), ignored -> resetAllColors(),
                resetAllX, parent.contentY(layout.cardY() + 10), resetAllW, 18,
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        if (layout.stacked()) {
            initStacked(layout);
            return;
        }

        for (int i = 0; i < HT_CODES.length; i++) {
            int logicalY = layout.cardY() + layout.firstRowY() + i * layout.rowGap();
            createField(HT_CODES[i], layout.htFieldX(), parent.contentY(logicalY) - 4);
            createField(LT_CODES[i], layout.ltFieldX(), parent.contentY(logicalY) - 4);
        }
        int extraBaseLogicalY = layout.cardY() + layout.firstRowY() + HT_CODES.length * layout.rowGap() + 26;
        for (int i = 0; i < EXTRA_CODES.length; i++) {
            createField(EXTRA_CODES[i], layout.htFieldX(), parent.contentY(extraBaseLogicalY + i * 32) - 4);
        }
    }

    private void initStacked(Layout layout) {
        for (int i = 0; i < HT_CODES.length; i++) {
            int blockTop = layout.cardY() + layout.firstRowY() + i * layout.rowGap();
            createField(HT_CODES[i], layout.htFieldX(), parent.contentY(blockTop + 12) - 4);
            createField(LT_CODES[i], layout.ltFieldX(), parent.contentY(blockTop + 32) - 4);
        }
        int extraBaseLogicalY = layout.cardY() + layout.firstRowY() + HT_CODES.length * layout.rowGap() + 24;
        for (int i = 0; i < EXTRA_CODES.length; i++) {
            createField(EXTRA_CODES[i], layout.htFieldX(), parent.contentY(extraBaseLogicalY + i * 36) - 4);
        }
    }

    private void createField(String code, int x, int y) {
        EditBox field = new EditBox(parent.getFont(), x, y, FIELD_WIDTH, parent.getControlHeight(), Component.literal(code));
        field.setMaxLength(7);
        field.setValue(tempColors.getOrDefault(code, ConfigManager.defaultColorHex(code)));
        field.setBordered(false);
        field.setResponder(value -> {
            if (suppressFieldListener) return;
            String normalized = normalizeHex(value);
            if (normalized != null) {
                tempColors.put(code, normalized);
            }
            parent.markDirty(AdvancedConfigScreen.Tab.COLORS);
        });
        parent.addChild(field);
        fields.put(code, field);
        int previewX = x + FIELD_WIDTH + 6;
        previews.put(code, new PreviewBounds(previewX, y));
        parent.addThemedButton(Component.literal("↺"), ignored -> resetColor(code),
                previewX + PREVIEW_SIZE + 4, y, RESET_WIDTH, parent.getControlHeight(),
                AdvancedConfigScreen.ButtonStyle.ICON, () -> false,
                Tooltip.create(Component.translatable("tt.colors.reset_tooltip")));
    }

    public void syncScrollPositions() {
        for (Map.Entry<String, EditBox> entry : fields.entrySet()) {
            EditBox field = entry.getValue();
            int previewX = field.getX() + FIELD_WIDTH + 6;
            previews.put(entry.getKey(), new PreviewBounds(previewX, field.getY()));
        }
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int pad = parent.getCardPadding();

        renderPresetCard(context, layout, pad, mouseX, mouseY);

        int renderY = parent.contentY(layout.cardY());
        parent.drawCard(context, layout.cardX(), renderY, layout.cardWidth(), layout.cardHeight(), false);
        parent.drawCardTitle(context, tr("tt.colors.title"), tr("tt.colors.help"), layout.cardX() + pad, renderY + 10);

        int sampleX = layout.cardX() + pad;
        int sampleY = renderY + 38;
        int sampleWidth = layout.cardWidth() - pad * 2;
        OverlayTheme.drawInset(context, sampleX, sampleY, sampleWidth, 32);
        context.text(parent.getFont(), tr("tt.colors.preview"), sampleX + 8, sampleY + 4,
                parent.getMutedTextColor(), false);
        context.text(parent.getFont(),
                OverlayTheme.fitText(parent.getFont(), buildPalettePreview(), sampleWidth - 16),
                sampleX + 8, sampleY + 17, parent.getPrimaryTextColor());

        for (EditBox field : fields.values()) {
            parent.drawTextField(context, field, normalizeHex(field.getValue()) != null);
        }

        if (layout.stacked()) {
            renderStacked(context, layout, renderY, pad, mouseX, mouseY);
        } else {
            renderComparison(context, layout, renderY, pad, mouseX, mouseY);
        }

        parent.drawMutedText(context, tr("tt.colors.input_help"), layout.cardX() + pad, renderY + layout.cardHeight() - 14);
    }

    public void renderOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        String hoveredSwatch = hitPreview(mouseX, mouseY);
        if (hoveredSwatch != null) {
            OverlayTheme.drawFloatingTooltip(context, parent.getFont(),
                    Component.translatable("tt.colors.swatch_tooltip"),
                    mouseX, mouseY, parent.getScreenWidth(), parent.getScreenHeight());
        }
    }

    private Component buildPalettePreview() {
        MutableComponent strip = Component.empty();
        for (int i = 0; i < HT_CODES.length; i++) {
            String code = HT_CODES[i];
            if (i > 0) strip.append(Component.literal(" "));
            strip.append(Component.literal(code).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(currentColor(code)))));
        }
        strip.append(Component.literal(" | ").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(currentColor("SEPARATOR_STATIC")))));
        strip.append(Component.literal("Steve").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xF4F6F8))));
        strip.append(Component.literal(" ↑HT1").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(currentColor("PEAK_INDICATOR")))));
        return strip;
    }

    private void renderPresetCard(GuiGraphicsExtractor context, Layout layout, int pad, int mouseX, int mouseY) {
        int cardY = parent.contentY(0);
        parent.drawCard(context, layout.cardX(), cardY, layout.cardWidth(), layout.presetCardHeight(), true);
        parent.drawCardTitle(context, tr("tt.colors.presets"), tr("tt.colors.presets_help"),
                layout.cardX() + pad, cardY + 10);

        TierColorPreset[] presets = TierColorPreset.values();
        int innerX = layout.cardX() + pad;
        int innerW = layout.cardWidth() - pad * 2;
        int gridTop = cardY + PRESET_HEADER_HEIGHT;

        if (!layout.stacked()) {
            int tileW = (innerW - PRESET_CARD_GAP * (presets.length - 1)) / presets.length;
            for (int i = 0; i < presets.length; i++) {
                int tx = innerX + i * (tileW + PRESET_CARD_GAP);
                drawGridPresetTile(context, presets[i], tx, gridTop, tileW, PRESET_CARD_HEIGHT,
                        inside(mouseX, mouseY, tx, gridTop, tileW, PRESET_CARD_HEIGHT));
            }
        } else {
            for (int i = 0; i < presets.length; i++) {
                int ty = gridTop + i * (PRESET_CARD_HEIGHT_STACKED + PRESET_CARD_GAP);
                drawStackedPresetTile(context, presets[i], innerX, ty, innerW, PRESET_CARD_HEIGHT_STACKED,
                        inside(mouseX, mouseY, innerX, ty, innerW, PRESET_CARD_HEIGHT_STACKED));
            }
        }
    }

    private void drawGridPresetTile(GuiGraphicsExtractor context, TierColorPreset preset, int x, int y, int w, int h, boolean hovered) {
        boolean active = matchesPreset(preset);
        int fill = active ? OverlayTheme.ACCENT_SURFACE : hovered ? OverlayTheme.CONTROL_HOVER : OverlayTheme.CONTROL_BG;
        int border = active ? OverlayTheme.ACCENT : hovered ? OverlayTheme.TEXT_MUTED : OverlayTheme.CARD_EDGE;
        OverlayTheme.drawPanel(context, x, y, w, h, fill, border);
        context.text(parent.getFont(), preset.label(), x + 6, y + 5, OverlayTheme.TEXT_PRIMARY);
        if (active) {
            context.text(parent.getFont(), "✓", x + w - 12, y + 5, OverlayTheme.TEXT_SUCCESS);
        }
        int half = (w - 12) / 2;
        for (int i = 1; i <= 5; i++) {
            int rowY = y + 18 + (i - 1) * 11;
            drawPresetTierSample(context, preset, "HT" + i, x + 6, rowY);
            drawPresetTierSample(context, preset, "LT" + i, x + 6 + half, rowY);
        }
    }

    private void drawStackedPresetTile(GuiGraphicsExtractor context, TierColorPreset preset, int x, int y, int w, int h, boolean hovered) {
        boolean active = matchesPreset(preset);
        int fill = active ? OverlayTheme.ACCENT_SURFACE : hovered ? OverlayTheme.CONTROL_HOVER : OverlayTheme.CONTROL_BG;
        int border = active ? OverlayTheme.ACCENT : hovered ? OverlayTheme.TEXT_MUTED : OverlayTheme.CARD_EDGE;
        OverlayTheme.drawPanel(context, x, y, w, h, fill, border);
        context.text(parent.getFont(), preset.label(), x + 8, y + 6, OverlayTheme.TEXT_PRIMARY);
        if (active) {
            context.text(parent.getFont(), "✓", x + w - 14, y + 6, OverlayTheme.TEXT_SUCCESS);
        }
        int cellW = Math.max(24, (w - 16) / 5);
        for (int i = 0; i < 5; i++) {
            drawPresetTierSample(context, preset, HT_CODES[i], x + 8 + i * cellW, y + 22);
            drawPresetTierSample(context, preset, LT_CODES[i], x + 8 + i * cellW, y + 39);
        }
    }

    private void drawPresetTierSample(GuiGraphicsExtractor context, TierColorPreset preset, String code, int x, int y) {
        int tierIndex = code.charAt(2) - '1';
        int kitIndex = (code.charAt(0) == 'L' ? 5 : 0) + tierIndex;
        String icon = TierTextFormatter.iconForKit(PREVIEW_KITS[kitIndex]);
        if (icon != null) {
            Component iconText = Component.literal(icon).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(KIT_ICON_FONT)));
            int ix = x + (PREVIEW_ICON_SLOT_WIDTH - parent.getFont().width(iconText)) / 2;
            context.text(parent.getFont(), iconText, ix, y, OverlayTheme.TEXT_PRIMARY, false);
        }
        int rgb = parseHex(preset.colors().getOrDefault(code, "#FFFFFF"));
        context.text(parent.getFont(),
                Component.literal(code).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb))),
                x + PREVIEW_ICON_SLOT_WIDTH, y, OverlayTheme.TEXT_SECONDARY, false);
    }

    private void renderComparison(GuiGraphicsExtractor context, Layout layout, int renderY, int pad, int mouseX, int mouseY) {
        int headerY = renderY + 80;
        context.text(parent.getFont(), tr("tt.colors.tier"), layout.tierLabelX(), headerY, parent.getPrimaryTextColor());
        drawGroupHeader(context, "HT", layout.htFieldX(), headerY);
        drawGroupHeader(context, "LT", layout.ltFieldX(), headerY);

        for (int i = 0; i < HT_CODES.length; i++) {
            EditBox htField = fields.get(HT_CODES[i]);
            int rowY = htField.getY() + 5;

            context.text(parent.getFont(), tr("tt.colors.tier_number", i + 1), layout.tierLabelX(), rowY, parent.getPrimaryTextColor());
            drawPreview(context, HT_CODES[i], mouseX, mouseY);
            drawPreview(context, LT_CODES[i], mouseX, mouseY);

            if (i < HT_CODES.length - 1) {
                int dividerY = rowY + 17;
                OverlayTheme.drawDivider(context, layout.cardX() + pad, dividerY, layout.cardWidth() - pad * 2);
            }
        }

        int extraHeaderY = parent.contentY(layout.cardY() + layout.firstRowY() + HT_CODES.length * layout.rowGap() + 8);
        OverlayTheme.drawDivider(context, layout.cardX() + pad, extraHeaderY - 4, layout.cardWidth() - pad * 2);
        context.text(parent.getFont(), tr("tt.colors.extras"), layout.tierLabelX(), extraHeaderY + 1, OverlayTheme.TEXT_MUTED, false);

        for (int i = 0; i < EXTRA_CODES.length; i++) {
            EditBox field = fields.get(EXTRA_CODES[i]);
            int rowY = field.getY() + 1;
            context.text(parent.getFont(), tr(EXTRA_LABEL_KEYS[i]), layout.tierLabelX(), rowY + 4, parent.getPrimaryTextColor());
            drawPreview(context, EXTRA_CODES[i], mouseX, mouseY);
            int hintX = field.getX() + GROUP_WIDTH + 10;
            int hintMaxW = layout.cardX() + layout.cardWidth() - pad - hintX;
            if (hintMaxW >= 60) {
                Component hint = OverlayTheme.fitText(parent.getFont(), Component.translatable(EXTRA_HINT_KEYS[i]), hintMaxW);
                context.text(parent.getFont(), hint, hintX, rowY + 5, OverlayTheme.TEXT_MUTED, false);
            }
        }
    }

    private void renderStacked(GuiGraphicsExtractor context, Layout layout, int renderY, int pad, int mouseX, int mouseY) {
        int labelX = layout.cardX() + pad;

        for (int i = 0; i < HT_CODES.length; i++) {
            EditBox htField = fields.get(HT_CODES[i]);
            EditBox ltField = fields.get(LT_CODES[i]);
            int blockY = htField.getY() - 10;

            context.text(parent.getFont(), tr("tt.colors.tier_number", i + 1), labelX, blockY, parent.getPrimaryTextColor());
            parent.drawMutedText(context, "HT", labelX + 6, htField.getY() + 4);
            parent.drawMutedText(context, "LT", labelX + 6, ltField.getY() + 4);
            drawPreview(context, HT_CODES[i], mouseX, mouseY);
            drawPreview(context, LT_CODES[i], mouseX, mouseY);

            if (i < HT_CODES.length - 1) {
                int dividerY = ltField.getY() + PREVIEW_SIZE + 4;
                OverlayTheme.drawDivider(context, layout.cardX() + pad, dividerY, layout.cardWidth() - pad * 2);
            }
        }

        int extraHeaderY = parent.contentY(layout.cardY() + layout.firstRowY() + HT_CODES.length * layout.rowGap() + 8);
        context.text(parent.getFont(), tr("tt.colors.extras"), labelX, extraHeaderY, OverlayTheme.TEXT_MUTED, false);
        for (int i = 0; i < EXTRA_CODES.length; i++) {
            EditBox field = fields.get(EXTRA_CODES[i]);
            int maxLabelW = Math.max(36, field.getX() - labelX - 6);
            Component label = OverlayTheme.fitText(parent.getFont(), Component.translatable(EXTRA_LABEL_KEYS[i]), maxLabelW);
            context.text(parent.getFont(), label, labelX, field.getY() + 4, parent.getPrimaryTextColor());
            drawPreview(context, EXTRA_CODES[i], mouseX, mouseY);
        }
    }

    private void drawGroupHeader(GuiGraphicsExtractor context, String label, int fieldX, int y) {
        int headerX = fieldX + (GROUP_WIDTH - parent.getFont().width(label)) / 2;
        context.text(parent.getFont(), label, headerX, y, parent.getAccentColor());
    }

    private void drawPreview(GuiGraphicsExtractor context, String code, int mouseX, int mouseY) {
        PreviewBounds preview = previews.get(code);
        EditBox field = fields.get(code);
        if (preview == null || field == null) return;
        String normalized = normalizeHex(field.getValue());
        int rgb = normalized != null ? parseHex(normalized) : parseHex(tempColors.getOrDefault(code, "#FFFFFF"));
        boolean hovered = inside(mouseX, mouseY, preview.x() - 2, preview.y() - 2, PREVIEW_SIZE + 4, PREVIEW_SIZE + 4);
        int border = hovered ? 0xFFFFFFFF : OverlayTheme.CARD_EDGE;
        context.fill(preview.x() - 2, preview.y() - 2, preview.x() + PREVIEW_SIZE + 2, preview.y() + PREVIEW_SIZE + 2, border);
        context.fill(preview.x(), preview.y(), preview.x() + PREVIEW_SIZE, preview.y() + PREVIEW_SIZE, 0xFF000000 | (rgb & 0xFFFFFF));
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;

        TierColorPreset clickedPreset = hitPreset((int) mouseX, (int) mouseY);
        if (clickedPreset != null) {
            applyPreset(clickedPreset);
            return true;
        }

        String hit = hitPreview((int) mouseX, (int) mouseY);
        if (hit == null) return false;

        EditBox field = fields.get(hit);
        if (field == null) return false;
        parent.getClient().gui.setScreen(new ColorPickerScreen(parent, field.getValue(), hex -> {
            suppressFieldListener = true;
            field.setValue(hex);
            suppressFieldListener = false;
            tempColors.put(hit, hex);
            parent.markDirty(AdvancedConfigScreen.Tab.COLORS);
        }));
        return true;
    }

    private TierColorPreset hitPreset(int mouseX, int mouseY) {
        Layout layout = layout();
        int pad = parent.getCardPadding();
        int innerX = layout.cardX() + pad;
        int innerW = layout.cardWidth() - pad * 2;
        int gridTop = parent.contentY(PRESET_HEADER_HEIGHT);
        TierColorPreset[] presets = TierColorPreset.values();

        if (!layout.stacked()) {
            int tileW = (innerW - PRESET_CARD_GAP * (presets.length - 1)) / presets.length;
            for (int i = 0; i < presets.length; i++) {
                int tx = innerX + i * (tileW + PRESET_CARD_GAP);
                if (inside(mouseX, mouseY, tx, gridTop, tileW, PRESET_CARD_HEIGHT)) {
                    return presets[i];
                }
            }
        } else {
            for (int i = 0; i < presets.length; i++) {
                int ty = gridTop + i * (PRESET_CARD_HEIGHT_STACKED + PRESET_CARD_GAP);
                if (inside(mouseX, mouseY, innerX, ty, innerW, PRESET_CARD_HEIGHT_STACKED)) {
                    return presets[i];
                }
            }
        }
        return null;
    }

    private void applyPreset(TierColorPreset preset) {
        suppressFieldListener = true;
        try {
            for (Map.Entry<String, String> entry : preset.colors().entrySet()) {
                tempColors.put(entry.getKey(), entry.getValue());
                EditBox field = fields.get(entry.getKey());
                if (field != null) field.setValue(entry.getValue());
            }
        } finally {
            suppressFieldListener = false;
        }
        parent.markDirty(AdvancedConfigScreen.Tab.COLORS);
    }

    private void resetAllColors() {
        suppressFieldListener = true;
        try {
            for (String code : HT_CODES) setCodeToDefault(code);
            for (String code : LT_CODES) setCodeToDefault(code);
            for (String code : EXTRA_CODES) setCodeToDefault(code);
        } finally {
            suppressFieldListener = false;
        }
        parent.markDirty(AdvancedConfigScreen.Tab.COLORS);
    }

    private void setCodeToDefault(String code) {
        String value = ConfigManager.defaultColorHex(code);
        tempColors.put(code, value);
        EditBox field = fields.get(code);
        if (field != null) field.setValue(value);
    }

    private boolean matchesPreset(TierColorPreset preset) {
        for (Map.Entry<String, String> entry : preset.colors().entrySet()) {
            String cur = tempColors.get(entry.getKey());
            if (cur == null || !cur.equalsIgnoreCase(entry.getValue())) return false;
        }
        return true;
    }

    private String hitPreview(int mouseX, int mouseY) {
        for (Map.Entry<String, PreviewBounds> entry : previews.entrySet()) {
            PreviewBounds preview = entry.getValue();
            if (inside(mouseX, mouseY, preview.x() - 2, preview.y() - 2, PREVIEW_SIZE + 4, PREVIEW_SIZE + 4)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private boolean inside(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public void applyTo(ConfigManager.ConfigData data) {
        Map<String, String> colors = new LinkedHashMap<>(tempColors);
        for (Map.Entry<String, EditBox> entry : fields.entrySet()) {
            String normalized = normalizeHex(entry.getValue().getValue());
            if (normalized != null) {
                colors.put(entry.getKey(), normalized);
            }
        }
        ConfigManager.applyTierColorsNoPersist(data, colors);
    }

    public int getContentHeight() {
        Layout layout = layout();
        return layout.cardY() + layout.cardHeight();
    }

    private Layout layout() {
        int cardX = parent.getContentX();
        int cardWidth = parent.getContentWidth();
        int pad = parent.getCardPadding();
        int gap = parent.getSectionGap();
        boolean stacked = cardWidth < 340;

        int presetCount = TierColorPreset.values().length;
        int presetCardH = stacked
                ? PRESET_HEADER_HEIGHT + presetCount * PRESET_CARD_HEIGHT_STACKED + Math.max(0, presetCount - 1) * PRESET_CARD_GAP + PRESET_FOOTER_HEIGHT
                : PRESET_HEADER_HEIGHT + PRESET_CARD_HEIGHT + PRESET_FOOTER_HEIGHT;
        int colorsCardY = presetCardH + gap;

        if (stacked) {
            int fieldX = cardX + cardWidth - pad - GROUP_WIDTH;
            int tierLabelX = cardX + pad;
            return new Layout(cardX, colorsCardY, cardWidth, STACKED_CARD_HEIGHT, presetCardH, true, tierLabelX, fieldX, fieldX, 88, 52);
        }

        int innerWidth = cardWidth - pad * 2;
        int tierWidth = 48;
        int colGap = parent.getLayoutTier() == AdvancedConfigScreen.LayoutTier.WIDE ? 14 : 10;
        int gridWidth = tierWidth + colGap + GROUP_WIDTH + colGap + GROUP_WIDTH;
        int tierLabelX = cardX + pad + Math.max(0, (innerWidth - gridWidth) / 2);
        int htFieldX = tierLabelX + tierWidth + colGap;
        int ltFieldX = htFieldX + GROUP_WIDTH + colGap;

        return new Layout(cardX, colorsCardY, cardWidth, COMPARISON_CARD_HEIGHT, presetCardH, false, tierLabelX, htFieldX, ltFieldX, 100, 26);
    }

    private void resetColor(String code) {
        String value = ConfigManager.defaultColorHex(code);
        EditBox field = fields.get(code);
        if (field != null) {
            suppressFieldListener = true;
            field.setValue(value);
            suppressFieldListener = false;
        }
        tempColors.put(code, value);
        parent.markDirty(AdvancedConfigScreen.Tab.COLORS);
    }

    private int currentColor(String code) {
        EditBox field = fields.get(code);
        String normalized = field == null ? tempColors.get(code) : normalizeHex(field.getValue());
        return parseHex(normalized == null ? ConfigManager.defaultColorHex(code) : normalized);
    }

    private static String normalizeHex(String value) {
        if (value == null) return null;
        String text = value.trim();
        if (text.startsWith("#")) text = text.substring(1);
        if (text.length() != 6) return null;
        for (int i = 0; i < 6; i++) {
            char c = text.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) return null;
        }
        return "#" + text.toUpperCase(Locale.ROOT);
    }

    private static int parseHex(String hex) {
        String value = hex == null ? "FFFFFF" : hex;
        if (value.startsWith("#")) value = value.substring(1);
        try {
            return Integer.parseInt(value, 16);
        } catch (NumberFormatException ignored) {
            return 0xFFFFFF;
        }
    }

    private static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }

    private record Layout(
            int cardX, int cardY, int cardWidth, int cardHeight, int presetCardHeight,
            boolean stacked, int tierLabelX, int htFieldX, int ltFieldX, int firstRowY, int rowGap
    ) {}

    private record PreviewBounds(int x, int y) {}
}
