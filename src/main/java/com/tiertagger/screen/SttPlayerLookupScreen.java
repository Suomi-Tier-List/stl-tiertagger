package com.tiertagger.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.ui.OverlayTheme;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.KitType;
import com.tiertagger.util.TierUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.ResolvableProfile;

public class SttPlayerLookupScreen extends Screen {
    private static final int HEADER_HEIGHT = 40;
    private static final int TIER_CHIP_SIZE = 20;
    private static final int TIER_ROW_HEIGHT = 24;
    private static final int TIER_ROW_GAP = 3;
    private static final Identifier KIT_ICON_FONT = Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons");
    private static final int ICON_FONT_HEIGHT = 22;
    private static final int ICON_FONT_ASCENT = 8;
    private static final float ICON_SCALE = 0.72f;
    private static final float ICON_CENTER_X_NUDGE = -1.5f;
    private static final int POSITION_GOLD = 0xFFFFD700;
    private static final int POSITION_SILVER = 0xFFC0C0C0;
    private static final int POSITION_BRONZE = 0xFFCD7F32;

    private ResultData data;
    private final @Nullable Screen parent;
    private PlayerSkinWidget skinWidget;
    private EditBox searchField;
    private Button searchButton;
    private Button closeButton;
    private boolean loading;
    private String loadingName = "";

    /** @param parent screen to return to on close, or null for the game */
    public SttPlayerLookupScreen(ResultData data, @Nullable Screen parent) {
        super(Component.translatable("tt.lookup.title"));
        this.data = java.util.Objects.requireNonNull(data, "data");
        this.parent = parent;
    }

    @Override
    protected void init() {
        clearWidgets();
        Layout layout = layout();

        closeButton = Button.builder(Component.literal("×"), button -> onClose())
                .bounds(layout.panelX() + layout.panelW() - 28, layout.panelY() + 10, 20, 20)
                .build();
        closeButton.setAlpha(0.0F);
        addRenderableWidget(closeButton);

        int searchBtnW = 48;
        int searchFieldW = Math.min(130, Math.max(76, layout.panelW() / 3));
        int searchBtnX = closeButton.getX() - 6 - searchBtnW;
        int searchFieldX = searchBtnX - 6 - searchFieldW;

        searchField = new EditBox(this.font, searchFieldX, layout.panelY() + 11, searchFieldW, 18,
                Component.translatable("tt.lookup.search_placeholder"));
        searchField.setMaxLength(16);
        searchField.setBordered(false);
        searchField.setValue(data.playerName());
        searchField.setHint(Component.translatable("tt.lookup.search_placeholder"));
        addRenderableWidget(searchField);

        searchButton = Button.builder(Component.translatable("tt.action.search"), button -> triggerSearch())
                .bounds(searchBtnX, layout.panelY() + 10, searchBtnW, 20)
                .build();
        searchButton.setAlpha(0.0F);
        addRenderableWidget(searchButton);

        if (minecraft != null && !data.playerName().isBlank()) {
            ResolvableProfile profile = ResolvableProfile.createUnresolved(data.playerName());
            skinWidget = new PlayerSkinWidget(
                    layout.skinW(),
                    layout.skinH(),
                    minecraft.getEntityModels(),
                    () -> minecraft.playerSkinRenderCache().createLookup(profile).get().playerSkin()
            );
            skinWidget.setPosition(layout.skinX(), layout.skinY());
            addRenderableWidget(skinWidget);
        } else {
            skinWidget = null;
        }
    }

    private void triggerSearch() {
        if (searchField == null || minecraft == null) return;
        String query = searchField.getValue().trim();
        if (query.isBlank() || loading) return;
        loading = true;
        loadingName = query;
        RankService.getInstance().refreshPlayerNow(query).whenComplete((ok, err) -> {
            if (minecraft != null) {
                minecraft.execute(() -> {
                    loading = false;
                    this.data = buildResult(minecraft, query);
                    init();
                });
            }
        });
    }

    public static ResultData buildResult(Minecraft client, String rawPlayerName) {
        String playerName = rawPlayerName == null ? "" : rawPlayerName.trim();
        RankService rankService = RankService.getInstance();
        Map<String, String> directKitTiers = rankService.getAllKitTiersForName(playerName);
        RankService.OverallBest overallBest = rankService.getOverallBestForName(playerName);
        Map<String, String> retiredKitTiers = rankService.getAllRetiredKitTiersForName(playerName);
        Map<String, String> peakTiers = rankService.getPeakKitTiersForName(playerName);
        RankService.OverallPlacement overallPlacement = rankService.getOverallPlacementForName(playerName);

        List<KitTierEntry> orderedEntries = new ArrayList<>();
        for (String kit : KitType.canonicalNames()) {
            String tier = firstNonBlank(
                    directKitTiers.get(kit),
                    retiredKitTiers.get(kit),
                    overallBest != null && kit.equals(overallBest.kit) ? overallBest.tierCode : null
            );
            orderedEntries.add(new KitTierEntry(kit, tier));
        }

        String overallTier = overallBest != null ? overallBest.tierCode : null;
        String bestKit = overallBest != null ? overallBest.kit : null;
        if (overallTier == null || bestKit == null) {
            KitTierEntry bestFromKits = findBestKitTier(orderedEntries);
            if (bestFromKits != null) {
                overallTier = bestFromKits.tierCode();
                bestKit = bestFromKits.kit();
            }
        }

        PlayerInfo playerEntry = findPlayerEntry(client, playerName);
        String resolvedPlayerName = playerEntry != null
                ? firstNonBlank(GameProfileCompat.getName(playerEntry.getProfile()), playerName)
                : playerName;
        String displayName = firstNonBlank(resolvedPlayerName, playerName, "");

        boolean notFound = overallTier == null && orderedEntries.stream().noneMatch(KitTierEntry::hasTier);
        return new ResultData(
                displayName,
                notFound,
                overallTier,
                bestKit,
                overallPlacement == null ? null : overallPlacement.placement(),
                overallPlacement == null ? null : overallPlacement.points(),
                List.copyOf(orderedEntries),
                Map.copyOf(peakTiers)
        );
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Custom OverlayTheme scrim replaces vanilla blur.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        Layout layout = layout();
        OverlayTheme.drawScrim(context, this.width, this.height);

        OverlayTheme.drawShadowedPanel(context, layout.panelX(), layout.panelY(), layout.panelW(), layout.panelH(),
                OverlayTheme.SHELL_BG, OverlayTheme.SHELL_EDGE);

        context.fill(layout.panelX() + 1, layout.panelY() + 1,
                layout.panelX() + layout.panelW() - 1, layout.panelY() + HEADER_HEIGHT, OverlayTheme.HEADER_BG);
        context.fill(layout.panelX() + 1, layout.panelY() + HEADER_HEIGHT - 2,
                layout.panelX() + layout.panelW() - 1, layout.panelY() + HEADER_HEIGHT, OverlayTheme.ACCENT_DARK);

        int maxTitleW = Math.max(60, (searchField != null ? searchField.getX() : layout.panelX() + layout.panelW()) - (layout.panelX() + 20));
        Component headerTitle = OverlayTheme.fitText(this.font, this.title, maxTitleW);
        context.text(this.font, headerTitle, layout.panelX() + 14, layout.panelY() + 15, OverlayTheme.TEXT_PRIMARY);

        if (searchField != null) {
            int border = searchField.isFocused() ? OverlayTheme.ACCENT : OverlayTheme.CARD_EDGE;
            OverlayTheme.drawPanel(context, searchField.getX() - 3, searchField.getY() - 2,
                    searchField.getWidth() + 6, searchField.getHeight() + 4, OverlayTheme.CONTROL_BG, border);
        }

        OverlayTheme.drawCard(context, layout.leftCardX(), layout.bodyY(), layout.leftCardW(), layout.bodyH(), true);
        OverlayTheme.drawInset(context, layout.skinX() - 4, layout.skinY() - 4, layout.skinW() + 8, layout.skinH() + 8);
        drawPlayerSummary(context, layout);

        OverlayTheme.drawCard(context, layout.rightCardX(), layout.bodyY(), layout.rightCardW(), layout.bodyH(), false);
        Component hoveredTooltip = null;
        if (loading) {
            context.centeredText(this.font,
                    Component.translatable("tt.lookup.loading", loadingName),
                    layout.rightCardX() + layout.rightCardW() / 2,
                    layout.bodyY() + layout.bodyH() / 2 - 4,
                    OverlayTheme.WARNING);
        } else if (data.notFound()) {
            drawNotFoundState(context, layout);
        } else {
            hoveredTooltip = drawTierRows(context, layout, mouseX, mouseY);
        }

        super.extractRenderState(context, mouseX, mouseY, delta);
        OverlayTheme.drawActionButton(context, this.font, searchButton, true, false);
        OverlayTheme.drawActionButton(context, this.font, closeButton, false, false);

        if (hoveredTooltip != null) {
            OverlayTheme.drawFloatingTooltip(context, this.font, hoveredTooltip, mouseX, mouseY, this.width, this.height);
        }
    }

    private void drawPlayerSummary(GuiGraphicsExtractor context, Layout layout) {
        String name = data.playerName().isBlank() ? I18n.get("tt.lookup.unknown_player") : data.playerName();
        int centerX = layout.leftCardX() + layout.leftCardW() / 2;
        int summaryY = layout.skinY() + layout.skinH() + 12;

        Component fittedName = OverlayTheme.fitText(this.font, Component.literal(name), layout.leftCardW() - 16);
        context.centeredText(this.font, fittedName, centerX, summaryY, OverlayTheme.TEXT_PRIMARY);

        if (data.overallPlacement() != null && data.totalPoints() != null) {
            String position = I18n.get("tt.lookup.position", data.overallPlacement());
            String points = I18n.get("tt.lookup.points", data.totalPoints());
            int totalW = this.font.width(position) + this.font.width(points);
            int startX = centerX - totalW / 2;
            context.text(this.font, position, startX, summaryY + 14, positionColor(data.overallPlacement()));
            context.text(this.font, points, startX + this.font.width(position), summaryY + 14, OverlayTheme.TEXT_MUTED);
        } else {
            context.centeredText(this.font,
                    Component.translatable("tt.lookup.unranked"), centerX, summaryY + 14, OverlayTheme.TEXT_MUTED);
        }

        if (data.overallTierCode() != null && data.bestKit() != null) {
            String bestLabel = I18n.get("tt.lookup.best_tier", data.overallTierCode(), data.bestKit());
            int badgeW = Math.min(layout.leftCardW() - 16, this.font.width(bestLabel) + 12);
            int badgeX = centerX - badgeW / 2;
            int badgeY = summaryY + 29;
            int tierColor = toArgb(ConfigManager.colorFor(stripRetiredPrefix(data.overallTierCode())));
            OverlayTheme.drawPanel(context, badgeX, badgeY, badgeW, 16, OverlayTheme.CONTROL_BG, OverlayTheme.CARD_EDGE);
            context.centeredText(this.font,
                    OverlayTheme.fitText(this.font, Component.literal(bestLabel), badgeW - 8),
                    centerX, badgeY + 4, tierColor);
        }
    }

    private void drawNotFoundState(GuiGraphicsExtractor context, Layout layout) {
        int centerX = layout.rightCardX() + layout.rightCardW() / 2;
        int centerY = layout.bodyY() + layout.bodyH() / 2 - 18;
        context.centeredText(this.font,
                Component.translatable("tt.lookup.not_found_title"), centerX, centerY, OverlayTheme.TEXT_PRIMARY);
        var lines = this.font.split(Component.translatable("tt.lookup.not_found_help"), layout.rightCardW() - 28);
        int lineY = centerY + 16;
        for (var line : lines) {
            context.text(this.font, line, centerX - this.font.width(line) / 2, lineY, OverlayTheme.TEXT_MUTED, false);
            lineY += 11;
        }
    }

    private @Nullable Component drawTierRows(GuiGraphicsExtractor context, Layout layout, int mouseX, int mouseY) {
        List<KitTierEntry> kits = data.kitTiers();
        Component tooltip = null;
        int rowX = layout.rightCardX() + 10;
        int rowW = layout.rightCardW() - 20;
        int startY = layout.bodyY() + 10;

        for (int i = 0; i < kits.size(); i++) {
            int rowY = startY + i * (TIER_ROW_HEIGHT + TIER_ROW_GAP);
            KitTierEntry entry = kits.get(i);
            boolean hovered = mouseX >= rowX && mouseX < rowX + rowW && mouseY >= rowY && mouseY < rowY + TIER_ROW_HEIGHT;
            Component rowTip = drawTierRow(context, rowX, rowY, rowW, entry, hovered);
            if (hovered && rowTip != null) tooltip = rowTip;
        }
        return tooltip;
    }

    private @Nullable Component drawTierRow(GuiGraphicsExtractor context, int x, int y, int width, KitTierEntry entry, boolean hovered) {
        boolean hasTier = entry.hasTier();
        int rowBg = hovered ? OverlayTheme.CONTROL_HOVER : (hasTier ? OverlayTheme.CONTROL_BG : OverlayTheme.CONTROL_DISABLED);
        int rowBorder = hovered ? OverlayTheme.CARD_EDGE : OverlayTheme.SHELL_EDGE_SOFT;
        OverlayTheme.drawPanel(context, x, y, width, TIER_ROW_HEIGHT, rowBg, rowBorder);

        int boxX = x + 3;
        int boxY = y + (TIER_ROW_HEIGHT - TIER_CHIP_SIZE) / 2;
        OverlayTheme.drawPanel(context, boxX, boxY, TIER_CHIP_SIZE, TIER_CHIP_SIZE, 0x66000000, OverlayTheme.CARD_EDGE);
        drawKitGlyphCentered(context, boxX, boxY, TIER_CHIP_SIZE, KitType.glyphForKit(entry.kit()),
                hasTier ? 0xFFFFFFFF : 0xFF7A828F);

        int textY = y + (TIER_ROW_HEIGHT - this.font.lineHeight) / 2;
        int kitNameX = boxX + TIER_CHIP_SIZE + 8;
        context.text(this.font, entry.kit(), kitNameX, textY,
                hasTier ? OverlayTheme.TEXT_PRIMARY : OverlayTheme.TEXT_MUTED);

        String tierText = hasTier ? entry.tierCode() : "—";
        int tierColor = hasTier
                ? toArgb(ConfigManager.colorFor(stripRetiredPrefix(entry.tierCode())))
                : OverlayTheme.TEXT_MUTED;

        String peakLabel = null;
        String rawPeak = null;
        if (hasTier && ConfigManager.isShowPeakInNametag()) {
            String peak = data.peakTiers().get(entry.kit());
            if (peak != null && !peak.isBlank()) {
                String basePeak = stripRetiredPrefix(peak);
                String baseCurrent = stripRetiredPrefix(entry.tierCode());
                if (TierUtils.tierScore(basePeak) < TierUtils.tierScore(baseCurrent)) {
                    rawPeak = peak;
                    peakLabel = "↑" + peak;
                }
            }
        }

        int rightEdge = x + width - 8;
        if (peakLabel != null) {
            int peakW = this.font.width(peakLabel);
            int peakX = rightEdge - peakW;
            context.text(this.font, peakLabel, peakX, textY,
                    toArgb(ConfigManager.colorFor("PEAK_INDICATOR")));
            rightEdge = peakX - 6;
        }
        int tierW = this.font.width(tierText);
        context.text(this.font, tierText, rightEdge - tierW, textY, tierColor);

        if (!hasTier) return null;
        boolean retired = entry.tierCode().startsWith("R");
        if (retired && rawPeak != null) {
            return Component.translatable("tt.lookup.retired_tooltip", entry.tierCode())
                    .append(Component.literal(" • "))
                    .append(Component.translatable("tt.lookup.peak_tooltip", rawPeak));
        }
        if (retired) return Component.translatable("tt.lookup.retired_tooltip", entry.tierCode());
        if (rawPeak != null) return Component.translatable("tt.lookup.peak_tooltip", rawPeak);
        return null;
    }

    private Layout layout() {
        int panelW = Math.min(480, this.width - 16);
        int bodyH = 9 * (TIER_ROW_HEIGHT + TIER_ROW_GAP) - TIER_ROW_GAP + 20;
        int panelH = Math.min(this.height - 16, HEADER_HEIGHT + bodyH + 20);
        int panelX = (this.width - panelW) / 2;
        int panelY = (this.height - panelH) / 2;

        int pad = 10;
        int bodyY = panelY + HEADER_HEIGHT + pad;
        int actualBodyH = panelH - HEADER_HEIGHT - pad * 2;
        int leftCardW = Math.max(132, (panelW - pad * 3) * 38 / 100);
        int rightCardW = panelW - pad * 3 - leftCardW;
        int leftCardX = panelX + pad;
        int rightCardX = leftCardX + leftCardW + pad;

        int skinW = Math.min(118, leftCardW - 24);
        int skinH = Math.max(120, Math.min(180, actualBodyH - 72));
        int skinX = leftCardX + (leftCardW - skinW) / 2;
        int skinY = bodyY + 12;

        return new Layout(panelX, panelY, panelW, panelH, bodyY, actualBodyH,
                leftCardX, leftCardW, rightCardX, rightCardW, skinX, skinY, skinW, skinH);
    }

    private void drawKitGlyphCentered(GuiGraphicsExtractor context, int boxX, int boxY, int boxSize, char glyph, int color) {
        Component iconText = Component.literal(String.valueOf(glyph))
                .setStyle(Style.EMPTY.withFont(new FontDescription.Resource(KIT_ICON_FONT)));
        int glyphWidth = this.font.width(iconText);
        float scaledWidth = glyphWidth * ICON_SCALE;
        float scaledHeight = ICON_FONT_HEIGHT * ICON_SCALE;
        float glyphTopOffset = (7 - ICON_FONT_ASCENT) * ICON_SCALE;
        float iconX = boxX + (boxSize - scaledWidth) / 2.0f + ICON_CENTER_X_NUDGE;
        float iconY = boxY + (boxSize - scaledHeight) / 2.0f - glyphTopOffset;
        var matrices = context.pose();
        matrices.pushMatrix();
        matrices.translate(iconX, iconY);
        matrices.scale(ICON_SCALE, ICON_SCALE);
        context.text(this.font, iconText, 0, 0, color, false);
        matrices.popMatrix();
    }

    private static int toArgb(int rgb) { return 0xFF000000 | (rgb & 0x00FFFFFF); }

    private static int positionColor(int placement) {
        return switch (placement) {
            case 1 -> POSITION_GOLD;
            case 2 -> POSITION_SILVER;
            case 3 -> POSITION_BRONZE;
            default -> OverlayTheme.TEXT_PRIMARY;
        };
    }

    private static String stripRetiredPrefix(String tierCode) {
        if (tierCode == null || tierCode.isBlank()) return tierCode;
        return tierCode.startsWith("R") ? tierCode.substring(1) : tierCode;
    }

    private static @Nullable KitTierEntry findBestKitTier(List<KitTierEntry> entries) {
        KitTierEntry best = null;
        int bestScore = Integer.MAX_VALUE;
        for (KitTierEntry entry : entries) {
            if (!entry.hasTier()) continue;
            int score = TierUtils.tierScore(stripRetiredPrefix(entry.tierCode()));
            if (score < bestScore) {
                best = entry;
                bestScore = score;
            }
        }
        return best;
    }

    private static @Nullable String firstNonBlank(@Nullable String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private static @Nullable PlayerInfo findPlayerEntry(Minecraft client, String playerName) {
        if (client == null || client.getConnection() == null || playerName == null || playerName.isBlank()) {
            return null;
        }
        for (PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
            String profileName = GameProfileCompat.getName(entry.getProfile());
            if (profileName != null && profileName.equalsIgnoreCase(playerName)) return entry;
        }
        return null;
    }

    private record Layout(
            int panelX, int panelY, int panelW, int panelH,
            int bodyY, int bodyH,
            int leftCardX, int leftCardW,
            int rightCardX, int rightCardW,
            int skinX, int skinY, int skinW, int skinH
    ) {}

    public record ResultData(
            String playerName,
            boolean notFound,
            @Nullable String overallTierCode,
            @Nullable String bestKit,
            @Nullable Integer overallPlacement,
            @Nullable Integer totalPoints,
            List<KitTierEntry> kitTiers,
            Map<String, String> peakTiers
    ) {
        public boolean hasAnyTierData() {
            return kitTiers.stream().anyMatch(KitTierEntry::hasTier);
        }
    }

    public record KitTierEntry(String kit, @Nullable String tierCode) {
        public boolean hasTier() {
            return tierCode != null && !tierCode.isBlank();
        }
    }
}
