package com.tiertagger.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.HexColor;
import com.tiertagger.wheel.KitWheelModel;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

/** One player's tiers. Opens while the lookup is still loading and says so when it finds nothing or fails. */
public final class SttPlayerLookupScreen extends Screen {
    enum State { LOADING, RANKED, UNRANKED, NOT_FOUND, INVALID_NAME, FAILED }

    private static final List<String> KITS =
            KitWheelModel.KITS.stream().filter(kit -> !KitWheelModel.ALL.equals(kit)).toList();
    private static final int MAX_WIDTH = 360;
    private static final int PAD = 8;
    private static final int MAX_ROW = 22;
    private static final int MAX_HEIGHT = HudPaint.HEADER_HEIGHT + PAD * 2 + MAX_ROW * 9;
    private static final int SUMMARY_HEIGHT = 48;
    private static final int STALE_NOTE_HEIGHT = 14;
    private static final int FIELD_HEIGHT = 18;
    private static final int GOLD = 0xFFFFD700;
    private static final int SILVER = 0xFFC0C0C0;
    private static final int BRONZE = 0xFFCD7F32;

    private final @Nullable Screen parent;
    private String playerName;
    private State state = State.LOADING;
    /** The server could not be reached, so the tiers shown come from the cache. */
    private boolean stale;
    private boolean started;
    private int request;
    private String searchText = "";
    private EditBox searchBox;

    /** @param parent screen to return to on close, or null for the game */
    public SttPlayerLookupScreen(String playerName, @Nullable Screen parent) {
        super(Component.translatable("tt.lookup.title"));
        this.playerName = playerName;
        this.parent = parent;
    }

    static State stateFor(RankService.LookupOutcome outcome, boolean hasTiers, boolean online) {
        if (outcome == RankService.LookupOutcome.INVALID_NAME) return State.INVALID_NAME;
        if (hasTiers) return State.RANKED;
        if (outcome == RankService.LookupOutcome.FAILED) return State.FAILED;
        // The server only knows ranked players. Someone in this world exists, any other name may be a typo.
        return online ? State.UNRANKED : State.NOT_FOUND;
    }

    private void lookUp(String name) {
        playerName = name;
        state = State.LOADING;
        stale = false;
        int current = ++request;
        RankService.getInstance().refreshPlayerNow(name).thenAccept(outcome -> minecraft.execute(() -> {
            if (current == request) show(outcome);
        }));
    }

    private void show(RankService.LookupOutcome outcome) {
        RankService ranks = RankService.getInstance();
        boolean hasTiers = !ranks.getAllKitTiersForName(playerName).isEmpty()
                || !ranks.getAllRetiredKitTiersForName(playerName).isEmpty();
        state = stateFor(outcome, hasTiers, isOnline(playerName));
        stale = outcome == RankService.LookupOutcome.FAILED;
        rebuildWidgets();
    }

    private boolean isOnline(String name) {
        return minecraft.getConnection() != null && minecraft.getConnection().getOnlinePlayers().stream()
                .anyMatch(entry -> name.equalsIgnoreCase(GameProfileCompat.getName(entry.getProfile())));
    }

    // ---- layout ----

    private int panelWidth() { return Math.min(width - 16, MAX_WIDTH); }
    private int panelHeight() { return Math.min(height - 16, MAX_HEIGHT); }
    private int panelX() { return (width - panelWidth()) / 2; }
    private int panelY() { return (height - panelHeight()) / 2; }
    private int bodyTop() {
        return panelY() + HudPaint.HEADER_HEIGHT + PAD + (showsStaleNote() ? STALE_NOTE_HEIGHT : 0);
    }
    private int bodyBottom() { return panelY() + panelHeight() - PAD; }
    private int columnWidth() { return Math.max(104, panelWidth() * 36 / 100); }
    private boolean showsPlayer() { return state == State.RANKED || state == State.UNRANKED; }
    private boolean showsStaleNote() { return stale && state == State.RANKED; }

    @Override
    protected void init() {
        int right = panelX() + panelWidth();
        int y = panelY() + 6;
        addRenderableWidget(new HudButton(right - 24, y, 20, FIELD_HEIGHT, Component.translatable("tt.action.close"), null,
                (ctx, b, on) -> HudPaint.cross(ctx, b.getX() + 6, b.getY() + 5,
                        b.isHovered() || b.isFocused() ? HudTheme.ICE : HudTheme.MUTED), this::onClose));
        addRenderableWidget(new HudButton(right - 64, y, 36, FIELD_HEIGHT, Component.translatable("tt.action.search"), null,
                HudPaint::secondary, this::search));
        int fieldWidth = Math.min(130, panelWidth() - 184);
        searchBox = new EditBox(font, right - 68 - fieldWidth + 5, y + 5, fieldWidth - 10, 9,
                Component.translatable("tt.drawer.search"));
        searchBox.setBordered(false);
        searchBox.setTextColor(HudTheme.ICE);
        searchBox.setTextShadow(false);
        searchBox.setMaxLength(16);
        searchBox.setHint(Component.translatable("tt.drawer.search").withColor(HudTheme.OFF & 0xFFFFFF));
        searchBox.setValue(searchText);
        searchBox.setResponder(value -> searchText = value);
        addRenderableWidget(searchBox);

        if (showsPlayer()) {
            ResolvableProfile profile = ResolvableProfile.createUnresolved(playerName);
            int skinHeight = bodyBottom() - bodyTop() - SUMMARY_HEIGHT;
            int skinWidth = Math.min(columnWidth() - 8, skinHeight * 6 / 10);
            PlayerSkinWidget skin = new PlayerSkinWidget(skinWidth, skinHeight, minecraft.getEntityModels(),
                    () -> minecraft.playerSkinRenderCache().createLookup(profile).get().playerSkin());
            skin.setPosition(panelX() + PAD + (columnWidth() - skinWidth) / 2, bodyTop());
            addRenderableWidget(skin);
        } else if (state == State.FAILED) {
            addRenderableWidget(new HudButton(width / 2 - 55, (bodyTop() + bodyBottom()) / 2 + 24, 110, 20,
                    Component.translatable("tt.lookup.retry"), null, HudPaint::primary, () -> restart(playerName)));
        }
        if (!started) {
            started = true;
            lookUp(playerName);
        }
    }

    @Override
    protected void setInitialFocus() {
        // The search field takes focus only when clicked, so no key press is swallowed at first.
    }

    // ---- painting ----

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // The scrim below replaces the vanilla blur.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        HudPaint.scrim(ctx, width, height);
        HudPaint.dialog(ctx, font, panelX(), panelY(), panelWidth(), panelHeight(), Component.translatable("tt.lookup.heading"));
        HudPaint.field(ctx, searchBox.getX() - 5, searchBox.getY() - 5, searchBox.getWidth() + 10, FIELD_HEIGHT,
                searchBox.isFocused(), false);
        if (showsStaleNote()) {
            ctx.text(font, HudPaint.fit(font, I18n.get("tt.lookup.stale"), panelWidth() - PAD * 2),
                    panelX() + PAD, bodyTop() - STALE_NOTE_HEIGHT, HudTheme.WARNING, false);
        }
        if (showsPlayer()) {
            paintSummary(ctx);
            paintKits(ctx);
        } else {
            paintMessage(ctx);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void paintMessage(GuiGraphicsExtractor ctx) {
        int textWidth = panelWidth() - 48;
        int x = panelX() + 24;
        int y = (bodyTop() + bodyBottom()) / 2 - 22;
        String key = switch (state) {
            case INVALID_NAME -> "tt.lookup.invalid_name";
            case FAILED -> "tt.lookup.failed";
            case NOT_FOUND -> "tt.lookup.not_found";
            default -> "tt.lookup.loading";
        };
        int color = state == State.FAILED ? HudTheme.DANGER : HudTheme.ICE;
        y = HudPaint.paragraph(ctx, font, Component.translatable(key, playerName), x, y, textWidth, color, true) + 4;
        if (state == State.LOADING) {
            HudPaint.progress(ctx, width / 2 - 60, y + 2, 120);
        } else {
            HudPaint.paragraph(ctx, font, Component.translatable(key + ".help"), x, y, textWidth, HudTheme.MUTED, true);
        }
    }

    private void paintSummary(GuiGraphicsExtractor ctx) {
        RankService ranks = RankService.getInstance();
        int y = bodyBottom() - SUMMARY_HEIGHT + 5;
        centred(ctx, playerName, y, HudTheme.ICE);
        RankService.OverallPlacement placement = ranks.getOverallPlacementForName(playerName);
        if (placement == null) {
            centred(ctx, I18n.get("tt.lookup.unranked"), y + 12, HudTheme.MUTED);
        } else {
            centred(ctx, I18n.get("tt.lookup.position", placement.placement()), y + 12, placementColor(placement.placement()));
            centred(ctx, I18n.get("tt.lookup.points", placement.points()), y + 23, HudTheme.MUTED);
        }
        RankService.OverallBest best = ranks.getOverallBestForName(playerName);
        if (best != null) {
            centred(ctx, I18n.get("tt.lookup.best_tier", best.tierCode, best.kit), y + (placement == null ? 23 : 34), HudTheme.MUTED);
        }
    }

    private void centred(GuiGraphicsExtractor ctx, String text, int y, int color) {
        String fitted = HudPaint.fit(font, text, columnWidth());
        ctx.text(font, fitted, panelX() + PAD + (columnWidth() - font.width(fitted)) / 2, y, color, false);
    }

    private void paintKits(GuiGraphicsExtractor ctx) {
        RankService ranks = RankService.getInstance();
        Map<String, String> current = ranks.getAllKitTiersForName(playerName);
        Map<String, String> retired = ranks.getAllRetiredKitTiersForName(playerName);
        Map<String, String> peaks = ConfigManager.isShowPeakInNametag() ? ranks.getPeakKitTiersForName(playerName) : Map.of();
        int x = panelX() + PAD * 2 + columnWidth();
        int right = panelX() + panelWidth() - PAD;
        int row = (bodyBottom() - bodyTop()) / KITS.size();
        for (int i = 0; i < KITS.size(); i++) {
            String kit = KITS.get(i);
            int y = bodyTop() + i * row;
            if (i > 0) ctx.fill(x, y, right, y + 1, HudTheme.LINE);
            paintKit(ctx, kit, current.getOrDefault(kit, retired.get(kit)), peaks.get(kit), x, y + (row - 8) / 2 + 1, right);
        }
    }

    private void paintKit(GuiGraphicsExtractor ctx, String kit, @Nullable String tier, @Nullable String peak,
                          int x, int textY, int right) {
        KitIcons.draw(ctx, kit, x + 1, textY - 4, 16, tier == null ? 0x59FFFFFF : 0xFFFFFFFF);
        ctx.text(font, kit, x + 23, textY, tier == null ? HudTheme.OFF : HudTheme.ICE, false);
        if (tier == null) {
            ctx.text(font, "-", right - 8, textY, HudTheme.OFF, false);
            return;
        }
        int edge = right - 2 - paintTierChip(ctx, tier, right - 2, textY - 2);
        if (peak != null) {
            String label = "↑" + peak;
            edge -= 6 + font.width(label);
            ctx.text(font, label, edge, textY, 0xFF000000 | ConfigManager.colorFor("PEAK_INDICATOR"), false);
        }
        String note = I18n.get("tt.lookup.retired");
        if (tier.startsWith("R") && edge - 6 - font.width(note) > x + 29 + font.width(kit)) {
            ctx.text(font, note, edge - 6 - font.width(note), textY, HudTheme.OFF, false);
        }
    }

    /** Filled for a current tier, outlined for a retired one, like in the wheel. Returns the width. */
    private int paintTierChip(GuiGraphicsExtractor ctx, String tier, int right, int y) {
        int rgb = ConfigManager.colorFor(TierDisplayResolver.baseTier(tier)) & 0xFFFFFF;
        int w = font.width(tier) + 7;
        boolean retired = tier.startsWith("R");
        if (retired) ctx.outline(right - w, y, w, 12, 0xFF000000 | rgb);
        else ctx.fill(right - w, y, right, y + 12, 0xFF000000 | rgb);
        ctx.text(font, tier, right - w + 4, y + 2, retired ? HudTheme.ICE : HexColor.inkOn(rgb), false);
        return w;
    }

    private static int placementColor(int placement) {
        return switch (placement) {
            case 1 -> GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> HudTheme.ICE;
        };
    }

    // ---- input ----

    private void search() {
        String name = searchBox.getValue().trim();
        if (name.isEmpty()) return;
        searchText = "";
        restart(name);
    }

    private void restart(String name) {
        lookUp(name);
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (getFocused() == searchBox && (event.key() == InputConstants.KEY_RETURN
                || event.key() == InputConstants.KEY_NUMPADENTER)) {
            search();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        // The visible frame is larger than the text area the widget reacts to.
        boolean inFrame = event.x() >= searchBox.getX() - 5 && event.x() < searchBox.getRight() + 5
                && event.y() >= searchBox.getY() - 5 && event.y() < searchBox.getY() - 5 + FIELD_HEIGHT;
        setFocused(inFrame ? searchBox : null);
        return inFrame;
    }

    @Override
    public void removed() {
        request++;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
