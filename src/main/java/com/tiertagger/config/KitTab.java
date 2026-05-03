package com.tiertagger.config;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class KitTab {
    private final AdvancedConfigScreen parent;
    private final List<String> options = new ArrayList<>();
    private final List<ButtonWidget> optionButtons = new ArrayList<>();
    private int selectedIndex = 0;

    public KitTab(AdvancedConfigScreen parent) {
        this.parent = parent;
        reloadFromConfig();
    }

    public void reloadFromConfig() {
        rebuildOptions();
        var cfg = ConfigManager.get();
        String current = cfg.selectedKit != null ? canonicalKitName(cfg.selectedKit) : "All";
        int index = options.indexOf(current);
        selectedIndex = index >= 0 ? index : 0;
    }

    public void init() {
        Layout layout = layout();
        int buttonWidth = layout.buttonWidth;
        int buttonHeight = 20;
        optionButtons.clear();

        for (int i = 0; i < options.size(); i++) {
            int row = i / layout.columns;
            int col = i % layout.columns;
            int x = layout.gridX + col * (buttonWidth + 8);
            int y = parent.contentY(layout.gridY + row * 28);
            final int index = i;

            ButtonWidget button = ButtonWidget.builder(Text.literal(buttonText(i)), ignored -> {
                selectedIndex = index;
                parent.refreshCurrentView();
            }).dimensions(x, y, buttonWidth, buttonHeight).build();
            parent.addChild(button);
            optionButtons.add(button);
        }
    }

    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int cardY = parent.contentY(0);
        int pad = parent.getCardPadding();

        parent.drawCard(context, parent.getContentX(), cardY, parent.getContentWidth(), layout.cardHeight, true);
        parent.drawCardTitle(context, "Kittivalinta", "Valitse, mihin kittiin nimikyltti painottuu.", parent.getContentX() + pad, cardY + 14);

        ButtonWidget selectedButton = getSelectedButton();
        if (selectedButton != null) {
            parent.drawSelectionFrame(context, selectedButton);
        }

        String selected = options.isEmpty() ? "All" : options.get(selectedIndex);
        context.drawTextWithShadow(parent.getTextRenderer(), "Valittu kitti", parent.getContentX() + pad, cardY + 46, parent.getPrimaryTextColor());
        context.drawTextWithShadow(parent.getTextRenderer(), displayOption(selected), parent.getContentX() + pad, cardY + 60, parent.getAccentColor());
        parent.drawMutedText(context, "Kaikki n\u00E4ytt\u00E4\u00E4 parhaan tierin. Yksitt\u00E4inen valinta lukitsee tierin ja ikonin valittuun kittiin.", parent.getContentX() + pad, cardY + layout.cardHeight - 16);
    }

    public void save() {
        if (!options.isEmpty()) {
            ConfigManager.setSelectedKit(options.get(selectedIndex));
        }
    }

    public int getContentHeight() {
        return layout().cardHeight;
    }

    private Layout layout() {
        int width = parent.getContentWidth();
        int columns;
        if (parent.getLayoutTier() == AdvancedConfigScreen.LayoutTier.WIDE) {
            columns = 4;
        } else if (parent.getLayoutTier() == AdvancedConfigScreen.LayoutTier.MEDIUM) {
            columns = 3;
        } else {
            columns = width >= 300 ? 2 : 1;
        }

        int buttonWidth = Math.min(140, (width - parent.getCardPadding() * 2 - (columns - 1) * 8) / columns);
        int rows = (int) Math.ceil(options.size() / (double) columns);
        int gridWidth = columns * buttonWidth + (columns - 1) * 8;
        int gridX = parent.getContentX() + Math.max(0, (width - gridWidth) / 2);
        int gridY = 88;
        int cardHeight = 88 + rows * 28 + 36;
        return new Layout(columns, buttonWidth, gridX, gridY, cardHeight);
    }

    private void rebuildOptions() {
        options.clear();
        options.add("All");

        var cfg = ConfigManager.get();
        for (String tab : cfg.kitTabs) {
            String name = canonicalKitName(tab);
            if (name != null && !options.contains(name)) {
                options.add(name);
            }
        }

        String[] canonical = new String[]{"Sword", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace"};
        for (String kit : canonical) {
            if (!options.contains(kit)) {
                options.add(kit);
            }
        }
    }

    private String buttonText(int index) {
        return displayOption(options.get(index));
    }

    private ButtonWidget getSelectedButton() {
        if (selectedIndex < 0 || selectedIndex >= optionButtons.size()) {
            return null;
        }
        return optionButtons.get(selectedIndex);
    }

    private String displayOption(String value) {
        return "All".equalsIgnoreCase(value) ? "Kaikki" : value;
    }

    private static String canonicalKitName(String value) {
        if (value == null) {
            return null;
        }
        String text = value;
        int i = 0;
        while (i < text.length() && !Character.isLetterOrDigit(text.charAt(i))) {
            i++;
        }
        text = text.substring(i).trim();
        if (text.equalsIgnoreCase("Beast")) {
            return "Sword";
        }
        return text;
    }

    private record Layout(int columns, int buttonWidth, int gridX, int gridY, int cardHeight) {
    }
}
