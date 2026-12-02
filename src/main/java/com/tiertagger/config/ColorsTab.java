package com.tiertagger.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.tiertagger.ui.StudioTheme;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class ColorsTab {
    private static final String[] HT_CODES = {"HT1", "HT2", "HT3", "HT4", "HT5"};
    private static final String[] LT_CODES = {"LT1", "LT2", "LT3", "LT4", "LT5"};
    private static final String[] EXTRA_CODES = {"SEPARATOR_STATIC", "PEAK_INDICATOR"};
    private static final String[] EXTRA_LABEL_KEYS = {"tt.colors.separator", "tt.colors.peak"};

    private static final int FIELD_WIDTH = 56;
    private static final int SWATCH_SIZE = 16;
    private static final int RESET_WIDTH = 16;
    private static final int GROUP_WIDTH = SWATCH_SIZE + 5 + FIELD_WIDTH + 4 + RESET_WIDTH;

    private static final int PRESET_PILL_H = 38;
    private static final int PRESET_GAP = 6;
    private static final int ROW_GAP = 24;
    private static final int STACKED_ROW_GAP = 46;

    private final AdvancedConfigScreen parent;
    private final InlineColorPicker inlinePicker = new InlineColorPicker();
    private final Map<String, EditBox> fields = new LinkedHashMap<>();
    private final Map<String, SwatchLogicalBounds> swatchBounds = new LinkedHashMap<>();
    private final Map<String, String> tempColors = new LinkedHashMap<>();
    private @Nullable String hoveredCode;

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
        for (String code : HT_CODES) {
            tempColors.putIfAbsent(code, defaultColor(code));
        }
        for (String code : LT_CODES) {
            tempColors.putIfAbsent(code, defaultColor(code));
        }
        for (String code : EXTRA_CODES) {
            tempColors.putIfAbsent(code, defaultColor(code));
        }
        inlinePicker.close();
    }

    public void init() {
        fields.clear();
        swatchBounds.clear();
        Layout layout = layout();

        // Copy / Import palette code action pills
        String copyText = tr("tt.colors.copy_code");
        String importText = tr("tt.colors.import_code");
        int copyW = Math.max(46, parent.getFont().width(copyText) + 12);
        int importW = Math.max(40, parent.getFont().width(importText) + 12);
        int actionY = parent.contentY(2);
        int right = layout.x + layout.width;

        parent.addThemedButton(Component.literal(importText), ignored -> importPaletteCode(),
                right - importW, actionY, importW, 16,
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);
        parent.addThemedButton(Component.literal(copyText), ignored -> copyPaletteCode(),
                right - importW - 4 - copyW, actionY, copyW, 16,
                AdvancedConfigScreen.ButtonStyle.SECONDARY, () -> false);

        if (layout.stacked) {
            for (int i = 0; i < HT_CODES.length; i++) {
                int blockTop = layout.rowsStartY + i * STACKED_ROW_GAP;
                createGroup(HT_CODES[i], layout.htGroupX, blockTop + 12);
                createGroup(LT_CODES[i], layout.ltGroupX, blockTop + 30);
            }
        } else {
            for (int i = 0; i < HT_CODES.length; i++) {
                int rowY = layout.rowsStartY + i * ROW_GAP;
                createGroup(HT_CODES[i], layout.htGroupX, rowY);
                createGroup(LT_CODES[i], layout.ltGroupX, rowY);
            }
        }

        int extraStartY = layout.extraStartY;
        for (int i = 0; i < EXTRA_CODES.length; i++) {
            createGroup(EXTRA_CODES[i], layout.htGroupX, extraStartY + i * ROW_GAP);
        }
    }

    private void createGroup(String code, int groupX, int logicalY) {
        swatchBounds.put(code, new SwatchLogicalBounds(groupX, logicalY));

        int fieldX = groupX + SWATCH_SIZE + 5;
        int fieldScreenY = parent.contentY(logicalY + 3);
        EditBox field = new EditBox(parent.getFont(), fieldX, fieldScreenY, FIELD_WIDTH, 12, Component.literal(code));
        field.setMaxLength(7);
        field.setValue(tempColors.getOrDefault(code, defaultColor(code)));
        field.setBordered(false);
        field.setResponder(value -> {
            String normalized = normalizeHex(value);
            if (normalized != null) {
                tempColors.put(code, normalized);
            }
            parent.markDirty();
            com.tiertagger.TierTaggerClient.clearNametagCache();
        });
        parent.addChild(field);
        fields.put(code, field);

        int resetX = fieldX + FIELD_WIDTH + 4;
        parent.addThemedButton(Component.literal("↺"), ignored -> resetColor(code),
                resetX, parent.contentY(logicalY), RESET_WIDTH, SWATCH_SIZE,
                AdvancedConfigScreen.ButtonStyle.ICON, () -> false);
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        hoveredCode = detectHoveredCode(mouseX, mouseY);

        parent.drawSectionHeader(context, tr("tt.colors.presets"), null, layout.x, parent.contentY(4));
        renderPresets(context, layout, mouseX, mouseY);

        parent.drawSectionDivider(context, layout.x, parent.contentY(layout.divider1Y), layout.width);
        parent.drawSectionHeader(context, tr("tt.colors.title"), tr("tt.colors.help"),
                layout.x, parent.contentY(layout.colorsHeaderY));

        if (!layout.stacked) {
            int colHeaderY = parent.contentY(layout.rowsStartY - 12);
            context.text(parent.getFont(), tr("tt.colors.tier"), layout.x, colHeaderY, parent.getMutedTextColor(), false);
            drawGroupHeader(context, "HT", layout.htGroupX, colHeaderY);
            drawGroupHeader(context, "LT", layout.ltGroupX, colHeaderY);
        }

        for (Map.Entry<String, EditBox> entry : fields.entrySet()) {
            EditBox field = entry.getValue();
            if (!field.visible) {
                continue;
            }
            boolean valid = normalizeHex(field.getValue()) != null;
            int fx = field.getX() - 3;
            int fy = field.getY() - 3;
            int fw = field.getWidth() + 6;
            int fh = SWATCH_SIZE;
            int border = !valid ? StudioTheme.TEXT_DANGER
                    : (field.isFocused() ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE);
            StudioTheme.drawRoundedPanel(context, fx, fy, fw, fh, 3, StudioTheme.SURFACE_SUBTLE, border);
        }

        if (layout.stacked) {
            renderStackedRows(context, layout);
        } else {
            renderMatrixRows(context, layout);
        }

        parent.drawSectionDivider(context, layout.x, parent.contentY(layout.extraStartY - 8), layout.width);
        for (int i = 0; i < EXTRA_CODES.length; i++) {
            int rowY = parent.contentY(layout.extraStartY + i * ROW_GAP);
            context.text(parent.getFont(), tr(EXTRA_LABEL_KEYS[i]), layout.x, rowY + 4,
                    parent.getPrimaryTextColor(), false);
            drawSwatch(context, EXTRA_CODES[i], mouseX, mouseY);
        }

        parent.drawMutedText(context, tr("tt.colors.input_help"),
                layout.x, parent.contentY(layout.totalHeight - 12));
    }

    public void renderOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (inlinePicker.isOpen()) {
            inlinePicker.render(context, parent.getFont(), mouseX, mouseY);
        }
    }

    private void renderMatrixRows(GuiGraphicsExtractor context, Layout layout) {
        for (int i = 0; i < HT_CODES.length; i++) {
            int rowY = parent.contentY(layout.rowsStartY + i * ROW_GAP);
            context.text(parent.getFont(), tr("tt.colors.tier_number", i + 1), layout.x, rowY + 4,
                    parent.getPrimaryTextColor(), false);
            drawSwatch(context, HT_CODES[i], 0, 0);
            drawSwatch(context, LT_CODES[i], 0, 0);
            if (i < HT_CODES.length - 1) {
                StudioTheme.drawHairlineH(context, layout.x, rowY + ROW_GAP - 4, layout.width, StudioTheme.HAIRLINE);
            }
        }
    }

    private void renderStackedRows(GuiGraphicsExtractor context, Layout layout) {
        for (int i = 0; i < HT_CODES.length; i++) {
            int blockY = parent.contentY(layout.rowsStartY + i * STACKED_ROW_GAP);
            context.text(parent.getFont(), tr("tt.colors.tier_number", i + 1), layout.x, blockY,
                    parent.getPrimaryTextColor(), false);
            parent.drawMutedText(context, "HT", layout.x, blockY + 16);
            parent.drawMutedText(context, "LT", layout.x, blockY + 34);
            drawSwatch(context, HT_CODES[i], 0, 0);
            drawSwatch(context, LT_CODES[i], 0, 0);
            if (i < HT_CODES.length - 1) {
                StudioTheme.drawHairlineH(context, layout.x, blockY + STACKED_ROW_GAP - 4, layout.width, StudioTheme.HAIRLINE);
            }
        }
    }

    private void drawSwatch(GuiGraphicsExtractor context, String code, int ignoredMx, int ignoredMy) {
        SwatchLogicalBounds bounds = swatchBounds.get(code);
        if (bounds == null) {
            return;
        }
        int sx = bounds.x;
        int sy = parent.contentY(bounds.logicalY);
        int rgb = currentColor(code);
        boolean active = code.equals(inlinePicker.getTargetCode()) || code.equals(hoveredCode);
        int border = active ? StudioTheme.TEXT_PRIMARY : StudioTheme.HAIRLINE_STRONG;
        StudioTheme.drawRoundedPanel(context, sx, sy, SWATCH_SIZE, SWATCH_SIZE, 3,
                0xFF000000 | (rgb & 0xFFFFFF), border);
        if (code.equals(hoveredCode)) {
            context.requestCursor(CursorTypes.POINTING_HAND);
        }
    }

    private void renderPresets(GuiGraphicsExtractor context, Layout layout, int mouseX, int mouseY) {
        TierColorPreset[] presets = TierColorPreset.values();
        int y = parent.contentY(layout.presetY);
        int pillW = (layout.width - PRESET_GAP * (presets.length - 1)) / presets.length;

        for (int i = 0; i < presets.length; i++) {
            TierColorPreset preset = presets[i];
            int px = layout.x + i * (pillW + PRESET_GAP);
            int pw = (i == presets.length - 1) ? (layout.x + layout.width - px) : pillW;
            boolean selected = isPresetSelected(preset);
            boolean hover = inside(mouseX, mouseY, px, y, pw, PRESET_PILL_H);
            if (hover) {
                context.requestCursor(CursorTypes.POINTING_HAND);
            }

            int fill = selected ? StudioTheme.ACCENT_SURFACE
                    : (hover ? StudioTheme.SURFACE_HOVER : StudioTheme.SURFACE_SUBTLE);
            int border = selected ? StudioTheme.ACCENT_BORDER
                    : (hover ? StudioTheme.HAIRLINE_STRONG : StudioTheme.HAIRLINE);
            StudioTheme.drawRoundedPanel(context, px, y, pw, PRESET_PILL_H, 4, fill, border);

            context.text(parent.getFont(), preset.label(), px + 8, y + 7,
                    selected ? StudioTheme.TEXT_PRIMARY : StudioTheme.TEXT_SECONDARY, false);
            if (selected) {
                context.text(parent.getFont(), "✓", px + pw - 14, y + 7, StudioTheme.TEXT_SUCCESS, false);
            }

            // Sleek 5-dot preview bar (HT1..HT5)
            int dotsX = px + 8;
            int dotsY = y + 22;
            int dotW = Math.max(6, (pw - 16 - 4 * 3) / 5);
            for (int t = 0; t < HT_CODES.length; t++) {
                int rgb = parseHex(preset.colors().get(HT_CODES[t]));
                StudioTheme.drawRoundedRect(context, dotsX + t * (dotW + 3), dotsY, dotW, 6, 1,
                        0xFF000000 | (rgb & 0xFFFFFF));
            }
        }
    }

    private void drawGroupHeader(GuiGraphicsExtractor context, String label, int groupX, int y) {
        int headerX = groupX + (GROUP_WIDTH - parent.getFont().width(label)) / 2;
        context.text(parent.getFont(), label, headerX, y, StudioTheme.TEXT_MUTED, false);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        TierColorPreset preset = hitPreset((int) mouseX, (int) mouseY);
        if (preset != null) {
            applyPreset(preset);
            return true;
        }
        String hit = hitSwatch((int) mouseX, (int) mouseY);
        if (hit == null) {
            return false;
        }
        SwatchLogicalBounds bounds = swatchBounds.get(hit);
        int anchorX = bounds.x + SWATCH_SIZE + 6;
        int anchorY = parent.contentY(bounds.logicalY);
        String currentHex = tempColors.getOrDefault(hit, defaultColor(hit));
        inlinePicker.open(
                hit,
                currentHex,
                anchorX,
                anchorY,
                parent.getContentViewportLeft() + 2,
                parent.getContentViewportTop() + 2,
                parent.getContentViewportRight() - 2,
                parent.getContentViewportBottom() - 2,
                hex -> {
                    tempColors.put(hit, hex);
                    EditBox field = fields.get(hit);
                    if (field != null) {
                        field.setValue(hex);
                    }
                    parent.markDirty();
                    com.tiertagger.TierTaggerClient.clearNametagCache();
                }
        );
        return true;
    }

    public boolean isColorPickerOpen() {
        return inlinePicker.isOpen();
    }

    public void closeColorPicker() {
        inlinePicker.close();
    }

    public boolean handlePickerMouseClicked(double mouseX, double mouseY, int button) {
        return inlinePicker.mouseClicked(mouseX, mouseY, button);
    }

    public boolean handlePickerMouseDragged(double mouseX, double mouseY, int button) {
        return inlinePicker.mouseDragged(mouseX, mouseY, button);
    }

    public void handlePickerMouseReleased() {
        inlinePicker.mouseReleased();
    }

    public boolean handlePickerKeyPressed(int keyCode) {
        return inlinePicker.keyPressed(keyCode);
    }

    public void releaseResources() {
        inlinePicker.close();
        inlinePicker.releaseTextures();
    }

    public @Nullable String getHoveredOrEditingCode() {
        String editing = inlinePicker.getTargetCode();
        return editing != null ? editing : hoveredCode;
    }

    public int currentColor(String code) {
        EditBox field = fields.get(code);
        String normalized = field == null ? tempColors.get(code) : normalizeHex(field.getValue());
        return parseHex(normalized == null ? tempColors.getOrDefault(code, defaultColor(code)) : normalized);
    }

    private void copyPaletteCode() {
        Minecraft client = parent.getClient();
        if (client != null && client.keyboardHandler != null) {
            client.keyboardHandler.setClipboard(PaletteCode.encode(tempColors));
            parent.showToast(tr("tt.colors.copied"), false);
        }
    }

    private void importPaletteCode() {
        Minecraft client = parent.getClient();
        if (client == null || client.keyboardHandler == null) {
            return;
        }
        String clipboard = client.keyboardHandler.getClipboard();
        Optional<Map<String, String>> decoded = PaletteCode.decode(clipboard);
        if (decoded.isEmpty()) {
            parent.showToast(tr("tt.colors.import_invalid"), true);
            return;
        }
        for (Map.Entry<String, String> entry : decoded.get().entrySet()) {
            tempColors.put(entry.getKey(), entry.getValue());
            EditBox field = fields.get(entry.getKey());
            if (field != null) {
                field.setValue(entry.getValue());
            }
        }
        parent.markDirty();
        com.tiertagger.TierTaggerClient.clearNametagCache();
        parent.showToast(tr("tt.colors.imported"), false);
    }

    private @Nullable String detectHoveredCode(int mouseX, int mouseY) {
        if (!inside(mouseX, mouseY, parent.getContentViewportLeft(), parent.getContentViewportTop(),
                parent.getContentViewportWidth(), parent.getContentViewportHeight())) {
            return null;
        }
        for (Map.Entry<String, SwatchLogicalBounds> entry : swatchBounds.entrySet()) {
            SwatchLogicalBounds b = entry.getValue();
            int sy = parent.contentY(b.logicalY);
            if (inside(mouseX, mouseY, b.x - 2, sy - 2, GROUP_WIDTH + 4, SWATCH_SIZE + 4)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private @Nullable String hitSwatch(int mouseX, int mouseY) {
        for (Map.Entry<String, SwatchLogicalBounds> entry : swatchBounds.entrySet()) {
            SwatchLogicalBounds b = entry.getValue();
            int sy = parent.contentY(b.logicalY);
            if (inside(mouseX, mouseY, b.x - 2, sy - 2, SWATCH_SIZE + 4, SWATCH_SIZE + 4)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private @Nullable TierColorPreset hitPreset(int mouseX, int mouseY) {
        Layout layout = layout();
        TierColorPreset[] presets = TierColorPreset.values();
        int y = parent.contentY(layout.presetY);
        int pillW = (layout.width - PRESET_GAP * (presets.length - 1)) / presets.length;
        for (int i = 0; i < presets.length; i++) {
            int px = layout.x + i * (pillW + PRESET_GAP);
            int pw = (i == presets.length - 1) ? (layout.x + layout.width - px) : pillW;
            if (inside(mouseX, mouseY, px, y, pw, PRESET_PILL_H)) {
                return presets[i];
            }
        }
        return null;
    }

    private void applyPreset(TierColorPreset preset) {
        inlinePicker.close();
        for (Map.Entry<String, String> entry : preset.colors().entrySet()) {
            String color = entry.getValue();
            tempColors.put(entry.getKey(), color);
            EditBox field = fields.get(entry.getKey());
            if (field != null) {
                field.setValue(color);
            }
        }
        parent.markDirty();
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    private boolean isPresetSelected(TierColorPreset preset) {
        for (Map.Entry<String, String> entry : preset.colors().entrySet()) {
            EditBox field = fields.get(entry.getKey());
            String value = field == null ? tempColors.get(entry.getKey()) : normalizeHex(field.getValue());
            if (!entry.getValue().equals(value)) {
                return false;
            }
        }
        return true;
    }

    private void resetColor(String code) {
        String value = defaultColor(code);
        EditBox field = fields.get(code);
        if (field != null) {
            field.setValue(value);
        }
        tempColors.put(code, value);
        parent.markDirty();
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    public void save() {
        Map<String, String> colors = new LinkedHashMap<>(tempColors);
        for (Map.Entry<String, EditBox> entry : fields.entrySet()) {
            String normalized = normalizeHex(entry.getValue().getValue());
            if (normalized != null) {
                colors.put(entry.getKey(), normalized);
            }
        }
        ConfigManager.setTierColors(colors);
    }

    public int getContentHeight() {
        return layout().totalHeight;
    }

    private Layout layout() {
        int x = parent.getContentX();
        int width = parent.getContentWidth();
        int presetY = 24;
        int divider1Y = presetY + PRESET_PILL_H + 10;
        int colorsHeaderY = divider1Y + 10;

        boolean stacked = width < 290;
        int rowsStartY = colorsHeaderY + (stacked ? 30 : 42);
        int extraStartY = rowsStartY + HT_CODES.length * (stacked ? STACKED_ROW_GAP : ROW_GAP) + 12;
        int totalHeight = extraStartY + EXTRA_CODES.length * ROW_GAP + 18;

        int htGroupX;
        int ltGroupX;
        if (stacked) {
            htGroupX = x + width - GROUP_WIDTH;
            ltGroupX = htGroupX;
        } else {
            int gap = width >= 380 ? 14 : 8;
            int totalGroupsW = GROUP_WIDTH * 2 + gap;
            htGroupX = x + width - totalGroupsW;
            ltGroupX = htGroupX + GROUP_WIDTH + gap;
        }
        return new Layout(x, width, presetY, divider1Y, colorsHeaderY, rowsStartY, extraStartY,
                totalHeight, stacked, htGroupX, ltGroupX);
    }

    private static boolean inside(double mx, double my, int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private static String defaultColor(String code) {
        return switch (code) {
            case "HT1", "LT1" -> "#990000";
            case "HT2", "LT2" -> "#FF0000";
            case "HT3", "LT3" -> "#FF9900";
            case "HT4", "LT4" -> "#FFCC00";
            case "HT5", "LT5" -> "#FFFF00";
            case "SEPARATOR_STATIC" -> "#555555";
            case "PEAK_INDICATOR" -> "#AAAAAA";
            default -> "#FFFFFF";
        };
    }

    private static @Nullable String normalizeHex(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        if (text.length() != 6) {
            return null;
        }
        for (int i = 0; i < 6; i++) {
            char c = text.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) {
                return null;
            }
        }
        return "#" + text.toUpperCase(Locale.ROOT);
    }

    private static int parseHex(String hex) {
        String value = hex;
        if (value != null && value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value == null) {
            return 0xFFFFFF;
        }
        try {
            return Integer.parseInt(value, 16);
        } catch (NumberFormatException ignored) {
            return 0xFFFFFF;
        }
    }

    private static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }

    private record SwatchLogicalBounds(int x, int logicalY) {}

    private record Layout(
            int x,
            int width,
            int presetY,
            int divider1Y,
            int colorsHeaderY,
            int rowsStartY,
            int extraStartY,
            int totalHeight,
            boolean stacked,
            int htGroupX,
            int ltGroupX
    ) {}
}
