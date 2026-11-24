package com.tiertagger.config;

import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.OverlayTheme;
import com.tiertagger.util.KitType;
import com.tiertagger.util.TierUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;

import java.util.List;

public class KitTab {
    private static final Identifier ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final int ALL_TILE_HEIGHT = 32;
    private static final int TILE_HEIGHT = 30;
    private static final int TILE_GAP = 7;

    private final AdvancedConfigScreen parent;
    private final List<String> specificKits = KitType.canonicalNames();
    private String selectedKit = "All";

    public KitTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        var cfg = ConfigManager.get();
        String current = cfg.selectedKit != null ? TierUtils.canonicalKit(cfg.selectedKit) : "All";
        selectedKit = ("All".equalsIgnoreCase(current) || !specificKits.contains(current)) ? "All" : current;
    }

    public String getSelectedKit() {
        return selectedKit;
    }

    public void init() {
        Layout layout = layout();

        parent.addThemedButton(Component.translatable("tt.kit.all"), ignored -> {
            selectedKit = "All";
            parent.markDirty(AdvancedConfigScreen.Tab.KIT);
        }, layout.gridX, parent.contentY(layout.allY), layout.gridWidth, ALL_TILE_HEIGHT,
                AdvancedConfigScreen.ButtonStyle.TILE, () -> "All".equals(selectedKit));

        for (int i = 0; i < specificKits.size(); i++) {
            String kit = specificKits.get(i);
            int row = i / layout.columns;
            int col = i % layout.columns;
            int x = layout.gridX + col * (layout.buttonWidth + TILE_GAP);
            int y = parent.contentY(layout.gridY + row * (TILE_HEIGHT + TILE_GAP));
            parent.addThemedButton(optionText(kit), ignored -> {
                selectedKit = kit;
                parent.markDirty(AdvancedConfigScreen.Tab.KIT);
            }, x, y, layout.buttonWidth, TILE_HEIGHT,
                    AdvancedConfigScreen.ButtonStyle.TILE, () -> kit.equals(selectedKit));
        }
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int cardY = parent.contentY(0);
        int pad = parent.getCardPadding();

        parent.drawCard(context, parent.getContentX(), cardY, parent.getContentWidth(), layout.cardHeight, false);
        parent.drawCardTitle(context, tr("tt.kit.title"), tr("tt.kit.help"),
                parent.getContentX() + pad, cardY + 10);

        int previewX = parent.getContentX() + pad;
        int previewY = cardY + 40;
        int previewWidth = parent.getContentWidth() - pad * 2;
        OverlayTheme.drawInset(context, previewX, previewY, previewWidth, 34);
        context.text(parent.getFont(), tr("tt.kit.selected"), previewX + 8, previewY + 4,
                OverlayTheme.TEXT_MUTED, false);
        context.text(parent.getFont(), selectedPreview(selectedKit),
                previewX + 8, previewY + 18, OverlayTheme.TEXT_PRIMARY);

        int allHelpY = parent.contentY(layout.allY + ALL_TILE_HEIGHT + 5);
        context.text(parent.getFont(),
                OverlayTheme.fitText(parent.getFont(), Component.translatable("tt.kit.all_help"), previewWidth),
                previewX, allHelpY, OverlayTheme.TEXT_MUTED, false);

        int specificLabelY = parent.contentY(layout.gridY - 14);
        context.text(parent.getFont(), tr("tt.kit.specific_title"), previewX, specificLabelY,
                OverlayTheme.TEXT_SECONDARY, false);

        int helpWidth = parent.getContentWidth() - pad * 2;
        var helpLines = parent.getFont().split(Component.literal(tr("tt.kit.selection_help")), helpWidth);
        for (int i = 0; i < Math.min(2, helpLines.size()); i++) {
            context.text(parent.getFont(), helpLines.get(i), parent.getContentX() + pad,
                    cardY + layout.cardHeight - 24 + i * 9, OverlayTheme.TEXT_MUTED, false);
        }
    }

    private Component selectedPreview(String kit) {
        MutableComponent result = Component.empty();
        boolean isAll = "All".equals(kit);
        String icon = TierTextFormatter.iconForKit(isAll ? "Sword" : kit);
        if (icon != null) {
            result.append(Component.literal(icon).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(ICON_FONT))));
            result.append(Component.literal("  "));
        }
        String label = isAll ? tr("tt.kit.all_preview_note") : kit;
        result.append(Component.literal(label).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xF4F6F8))));
        result.append(Component.literal("   HT2").setStyle(Style.EMPTY.withColor(TextColor.fromRgb(parent.getPreviewColor("HT2")))));
        return result;
    }

    private Component optionText(String kit) {
        String icon = TierTextFormatter.iconForKit(kit);
        if (icon == null) return Component.literal(kit);
        return Component.empty()
                .append(Component.literal(icon).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(ICON_FONT))))
                .append(Component.literal("  " + kit));
    }

    public void applyTo(ConfigManager.ConfigData data) {
        data.selectedKit = selectedKit;
    }

    public int getContentHeight() {
        return layout().cardHeight;
    }

    private Layout layout() {
        int width = parent.getContentWidth();
        int columns = (parent.getLayoutTier() == AdvancedConfigScreen.LayoutTier.NARROW)
                ? (width >= 260 ? 2 : 1)
                : 3;

        int innerWidth = width - parent.getCardPadding() * 2;
        int buttonWidth = (innerWidth - (columns - 1) * TILE_GAP) / columns;
        int rows = (int) Math.ceil(specificKits.size() / (double) columns);
        int gridWidth = columns * buttonWidth + (columns - 1) * TILE_GAP;
        int gridX = parent.getContentX() + Math.max(parent.getCardPadding(), (width - gridWidth) / 2);
        int allY = 84;
        int gridY = allY + ALL_TILE_HEIGHT + 34;
        int cardHeight = gridY + rows * TILE_HEIGHT + Math.max(0, rows - 1) * TILE_GAP + 32;
        return new Layout(columns, buttonWidth, gridX, gridWidth, allY, gridY, cardHeight);
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private record Layout(int columns, int buttonWidth, int gridX, int gridWidth, int allY, int gridY, int cardHeight) {
    }
}
