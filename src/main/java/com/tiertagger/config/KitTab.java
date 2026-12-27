package com.tiertagger.config;

import com.tiertagger.net.RankService;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.TierUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public class KitTab {
    private static final Identifier ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-md");
    private static final int CARD_PAD_X = 10;
    private static final int CARD_PAD_Y = 9;
    private static final int SECTION_HEADER_OFFSET = 28;
    private static final int FEATURED_HEIGHT = 36;
    private static final int FEATURED_GAP = 8;
    private static final int TILE_HEIGHT = 30;
    private static final int TILE_GAP = 6;

    private final AdvancedConfigScreen parent;
    private final List<String> options = new ArrayList<>();
    private final List<Button> tileButtons = new ArrayList<>();
    private Button featuredButton;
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
        tileButtons.clear();
        Layout layout = layout();

        featuredButton = parent.addThemedButton(
                Component.empty(),
                ignored -> selectKit(0),
                layout.innerX,
                parent.contentY(layout.featuredY),
                layout.innerW,
                FEATURED_HEIGHT,
                AdvancedConfigScreen.ButtonStyle.SECONDARY,
                () -> selectedIndex == 0,
                "kit.All"
        );

        int kitCount = options.size() - 1;
        for (int k = 0; k < kitCount; k++) {
            final int index = k + 1;
            int row = k / layout.columns;
            int col = k % layout.columns;
            int x = layout.innerX + col * (layout.buttonWidth + TILE_GAP);
            int w = (col == layout.columns - 1)
                    ? (layout.innerX + layout.innerW - x)
                    : layout.buttonWidth;
            int y = parent.contentY(layout.gridY + row * (TILE_HEIGHT + TILE_GAP));
            Button btn = parent.addThemedButton(
                    Component.empty(),
                    ignored -> selectKit(index),
                    x, y, w, TILE_HEIGHT,
                    AdvancedConfigScreen.ButtonStyle.TILE,
                    () -> selectedIndex == index,
                    "kit." + options.get(index)
            );
            tileButtons.add(btn);
        }
    }

    private void selectKit(int index) {
        selectedIndex = index;
        parent.markDirty();
        com.tiertagger.TierTaggerClient.clearNametagCache();
    }

    public void render(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        int cardX = parent.getContentX();
        int cardY = parent.contentY(layout.cardY);
        int cardW = parent.getContentWidth();

        StudioTheme.drawSectionCard(context, cardX, cardY, cardW, layout.cardH);
        parent.drawSectionHeader(context, tr("tt.kit.title"), tr("tt.kit.help"),
                layout.innerX, parent.contentY(layout.headerY));

        int divY = parent.contentY(layout.footerY - 9);
        parent.drawSectionDivider(context, layout.innerX, divY, layout.innerW);

        var helpLines = parent.getFont().split(Component.literal(tr("tt.kit.selection_help")), layout.innerW);
        for (int i = 0; i < Math.min(2, helpLines.size()); i++) {
            context.text(parent.getFont(), helpLines.get(i), layout.innerX,
                    parent.contentY(layout.footerY + i * 10), parent.getMutedTextColor(), false);
        }
    }

    public void renderForeground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (featuredButton != null && featuredButton.visible) {
            boolean allSelected = selectedIndex == 0;
            int fx = featuredButton.getX();
            int fy = featuredButton.getY();
            int fw = featuredButton.getWidth();
            int fh = featuredButton.getHeight();
            context.text(parent.getFont(), tr("tt.kit.all"), fx + 10, fy + 7,
                    allSelected ? StudioTheme.TEXT_PRIMARY : StudioTheme.TEXT_SECONDARY, false);
            int maxSubW = Math.max(40, fw - 36);
            var subLines = parent.getFont().split(Component.literal(tr("tt.kit.all_subtitle")), maxSubW);
            if (!subLines.isEmpty()) {
                context.text(parent.getFont(), subLines.get(0), fx + 10, fy + 19,
                        StudioTheme.TEXT_MUTED, false);
            }
            if (allSelected) {
                StudioTheme.drawCheckIcon(context, fx + fw - 14, fy + fh / 2, StudioTheme.ACCENT_HOVER);
            }
        }

        String localName = resolveLocalPlayerName(parent.getClient());
        RankService ranks = RankService.getInstance();
        Map<String, String> directTiers = localName != null ? ranks.getAllKitTiersForName(localName) : Map.of();
        Map<String, String> retiredTiers = localName != null ? ranks.getAllRetiredKitTiersForName(localName) : Map.of();

        for (int k = 0; k < tileButtons.size() && (k + 1) < options.size(); k++) {
            Button btn = tileButtons.get(k);
            if (!btn.visible) {
                continue;
            }
            String kit = options.get(k + 1);
            boolean selected = selectedIndex == (k + 1);
            int bx = btn.getX();
            int by = btn.getY();
            int bw = btn.getWidth();
            int bh = btn.getHeight();

            String tier = directTiers.get(kit);
            if (tier == null || tier.isBlank()) {
                tier = retiredTiers.get(kit);
            }

            int rightReserve = selected ? 14 : 6;
            int badgeW = 0;
            if (tier != null && !tier.isBlank()) {
                badgeW = parent.getFont().width(tier) + 8;
                int badgeH = 14;
                int badgeX = bx + bw - rightReserve - badgeW;
                int badgeY = by + (bh - badgeH) / 2;
                if (badgeX > bx + 36) {
                    String baseTier = tier.startsWith("R") ? tier.substring(1) : tier;
                    int tierRgb = ConfigManager.colorFor(baseTier);
                    int badgeFill = UiMotion.withAlpha(tierRgb, 0x26);
                    int badgeBorder = UiMotion.withAlpha(tierRgb, 0x70);
                    StudioTheme.drawPill(context, badgeX, badgeY, badgeW, badgeH, badgeFill, badgeBorder);
                    context.centeredText(parent.getFont(), tier, badgeX + badgeW / 2,
                            badgeY + (badgeH - parent.getFont().lineHeight) / 2 + 1,
                            0xFF000000 | (tierRgb & 0xFFFFFF));
                    rightReserve += badgeW + 4;
                } else {
                    badgeW = 0;
                }
            }

            String icon = TierTextFormatter.iconForKit(kit);
            int textX = bx + 8;
            if (icon != null) {
                Component iconComp = Component.literal(icon)
                        .setStyle(Style.EMPTY.withFont(new FontDescription.Resource(ICON_FONT)));
                context.text(parent.getFont(), iconComp, textX, by + (bh - parent.getFont().lineHeight) / 2 + 1,
                        StudioTheme.TEXT_PRIMARY, false);
                textX += parent.getFont().width(iconComp) + 6;
            }

            int maxNameW = Math.max(12, bx + bw - rightReserve - textX);
            String label = kit;
            if (parent.getFont().width(label) > maxNameW) {
                String ellipsis = "...";
                int cutW = Math.max(0, maxNameW - parent.getFont().width(ellipsis));
                label = parent.getFont().plainSubstrByWidth(label, cutW) + ellipsis;
            }
            int nameColor = selected ? StudioTheme.TEXT_PRIMARY : StudioTheme.TEXT_SECONDARY;
            context.text(parent.getFont(), label, textX, by + (bh - parent.getFont().lineHeight) / 2 + 1,
                    nameColor, false);
        }
    }

    public String getSelectedKit() {
        if (options.isEmpty() || selectedIndex < 0 || selectedIndex >= options.size()) {
            return "All";
        }
        return options.get(selectedIndex);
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
        int x = parent.getContentX();
        int width = parent.getContentWidth();
        int innerX = x + CARD_PAD_X;
        int innerW = Math.max(100, width - CARD_PAD_X * 2);

        int cardY = 2;
        int headerY = cardY + CARD_PAD_Y;
        int featuredY = headerY + SECTION_HEADER_OFFSET;
        int gridY = featuredY + FEATURED_HEIGHT + FEATURED_GAP;

        int kitCount = Math.max(0, options.size() - 1);
        int columns = innerW >= 320 ? 3 : (innerW >= 190 ? 2 : 1);
        int buttonWidth = (innerW - (columns - 1) * TILE_GAP) / columns;
        int rows = (int) Math.ceil(kitCount / (double) columns);
        int gridBottom = gridY + rows * TILE_HEIGHT + Math.max(0, rows - 1) * TILE_GAP;

        int footerY = gridBottom + 16;
        int helpLineCount = Math.min(2, Math.max(1,
                parent.getFont().split(Component.literal(tr("tt.kit.selection_help")), innerW).size()));
        int cardBottom = footerY + helpLineCount * 10 + CARD_PAD_Y;
        int cardH = cardBottom - cardY;
        int totalHeight = cardY + cardH + 2;
        return new Layout(cardY, headerY, cardH, innerX, innerW, featuredY, columns, buttonWidth, gridY, footerY, totalHeight);
    }

    private void rebuildOptions() {
        options.clear();
        options.add("All");
        for (String kit : new String[]{"Sword", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace", "Spear"}) {
            options.add(kit);
        }
    }

    private static String resolveLocalPlayerName(Minecraft client) {
        if (client != null) {
            if (client.player != null) {
                String n = GameProfileCompat.getName(client.player.getGameProfile());
                if (n != null && !n.isBlank()) {
                    return n;
                }
            }
            if (client.getUser() != null && client.getUser().getName() != null && !client.getUser().getName().isBlank()) {
                return client.getUser().getName();
            }
        }
        return null;
    }

    private static String tr(String key) {
        return I18n.get(key);
    }

    private record Layout(
            int cardY,
            int headerY,
            int cardH,
            int innerX,
            int innerW,
            int featuredY,
            int columns,
            int buttonWidth,
            int gridY,
            int footerY,
            int totalHeight
    ) {}
}
