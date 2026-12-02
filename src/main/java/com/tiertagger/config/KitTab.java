package com.tiertagger.config;

import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.util.TierUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public class KitTab {
    private static final Identifier ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final int TILE_HEIGHT = 28;
    private static final int TILE_GAP = 6;
    private static final int GRID_TOP_OFFSET = 32;

    private final AdvancedConfigScreen parent;
    private final List<String> options = new ArrayList<>();
    private int selectedIndex;

    public KitTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        rebuildOptions();
        var cfg = ConfigManager.get();
        String current = cfg.selectedKit != null ? TierUtils.canonicalKit(cfg.selectedKit) : "All";
        int index = options.indexOf(current);
        selectedIndex = index >= 0 ? index : 0;
    }

    public void init() {
        Layout layout = layout();
        for (int i = 0; i < options.size(); i++) {
            int row = i / layout.columns;
            int col = i % layout.columns;
            int x = layout.gridX + col * (layout.buttonWidth + TILE_GAP);
            int y = parent.contentY(layout.gridY + row * (TILE_HEIGHT + TILE_GAP));
            final int index = i;
            parent.addThemedButton(optionText(options.get(i)), ignored -> {
                selectedIndex = index;
                parent.markDirty();
                com.tiertagger.TierTaggerClient.clearNametagCache();
            }, x, y, layout.buttonWidth, TILE_HEIGHT,
                    AdvancedConfigScreen.ButtonStyle.TILE, () -> selectedIndex == index);
        }
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int x = parent.getContentX();
        int y = parent.contentY(2);
        int width = parent.getContentWidth();

        parent.drawSectionHeader(context, tr("tt.kit.title"), tr("tt.kit.help"), x, y);

        int divY = parent.contentY(layout.footerY - 8);
        parent.drawSectionDivider(context, x, divY, width);

        var helpLines = parent.getFont().split(Component.literal(tr("tt.kit.selection_help")), width);
        for (int i = 0; i < Math.min(2, helpLines.size()); i++) {
            context.text(parent.getFont(), helpLines.get(i), x,
                    parent.contentY(layout.footerY + i * 10), parent.getMutedTextColor(), false);
        }
    }

    public String getSelectedKit() {
        if (options.isEmpty() || selectedIndex < 0 || selectedIndex >= options.size()) {
            return "All";
        }
        return options.get(selectedIndex);
    }

    private Component optionText(String kit) {
        String icon = TierTextFormatter.iconForKit(kit);
        if (icon == null) {
            return Component.literal(displayOption(kit));
        }
        return Component.empty()
                .append(Component.literal(icon).setStyle(Style.EMPTY.withFont(new FontDescription.Resource(ICON_FONT))))
                .append(Component.literal("  " + displayOption(kit)));
    }

    public void save() {
        if (!options.isEmpty()) {
            ConfigManager.setSelectedKit(options.get(selectedIndex));
        }
    }

    public int getContentHeight() {
        return layout().totalHeight;
    }

    private Layout layout() {
        int width = parent.getContentWidth();
        int columns = width >= 360 ? 3 : (width >= 210 ? 2 : 1);
        int buttonWidth = (width - (columns - 1) * TILE_GAP) / columns;
        int rows = (int) Math.ceil(options.size() / (double) columns);
        int gridX = parent.getContentX();
        int gridY = 2 + GRID_TOP_OFFSET;
        int gridBottom = gridY + rows * TILE_HEIGHT + Math.max(0, rows - 1) * TILE_GAP;
        int footerY = gridBottom + 16;
        int totalHeight = footerY + 22;
        return new Layout(columns, buttonWidth, gridX, gridY, footerY, totalHeight);
    }

    private void rebuildOptions() {
        options.clear();
        options.add("All");
        for (String kit : new String[]{"Sword", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace", "Spear"}) {
            options.add(kit);
        }
    }

    private String displayOption(String option) {
        return "All".equals(option) ? tr("tt.kit.all") : option;
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private record Layout(int columns, int buttonWidth, int gridX, int gridY, int footerY, int totalHeight) {}
}
