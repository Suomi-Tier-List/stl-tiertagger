package com.tiertagger.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.wheel.KitPalette;
import com.tiertagger.wheel.KitWheelModel;
import com.tiertagger.wheel.TierChip;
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

/**
 * One player's skin and tiers over the blurred game. Opens while the lookup is still loading and says so when it
 * finds nothing or fails.
 */
public final class SttPlayerLookupScreen extends Screen {
    enum State { LOADING, RANKED, UNRANKED, NOT_FOUND, INVALID_NAME, FAILED }

    private static final List<String> KITS =
            KitWheelModel.KITS.stream().filter(kit -> !KitWheelModel.ALL.equals(kit)).toList();
    private static final int COLUMNS = 3;
    private static final int GAP = 4;
    private static final int FIELD_WIDTH = 106;
    private static final int FIELD_HEIGHT = 18;
    /** Interface size the layout is made for. With more room than this everything is drawn larger. */
    private static final int BASE_WIDTH = 480;
    private static final int BASE_HEIGHT = 270;
    /** Share of the window the content fills. */
    private static final double FILL = 0.85;
    /** Screen pixels per font pixel that stay readable. */
    private static final int MIN_FONT_PIXELS = 2;
    /** On a very wide window the content stays together in the middle instead of drifting to the edges. */
    private static final int MAX_STAGE_WIDTH = 640;
    private static final int MAX_STAGE_HEIGHT = 360;
    private static final int ROOMY_WIDTH = 400;
    private static final int ROOMY_HEIGHT = 256;
    private static final int ROOMY_TILE = 72;
    private static final int MAX_TILE_WIDTH = 104;
    private static final int MAX_TILE_HEIGHT = 60;
    private static final int STALE_NOTE_HEIGHT = 13;
    private static final int PLATE = 0xB30F131B;
    private static final int PEAK_PLATE = 0x990F131B;
    private static final int TILE_ALPHA = 0xE0000000;
    private static final int SHADOW = 0x59000000;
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

    /** How much the player, name and tiles are scaled. Always whole screen pixels, so the letters stay even. */
    private float zoom() {
        int guiScale = Math.max(1, minecraft.getWindow().getGuiScale());
        double room = Math.min(width / (double) BASE_WIDTH, height / (double) BASE_HEIGHT);
        int pixels = Math.max(Math.min(guiScale, MIN_FONT_PIXELS), (int) (room * FILL * guiScale));
        return pixels / (float) guiScale;
    }

    // Everything from here to tileHeight() is measured before zooming.

    private int zoomedWidth() { return (int) (width / zoom()); }
    private int zoomedHeight() { return (int) (height / zoom()); }
    private boolean roomy() { return zoomedWidth() >= ROOMY_WIDTH; }
    private int stageWidth() { return stageSize(zoomedWidth(), BASE_WIDTH, MAX_STAGE_WIDTH); }
    private int stageHeight() { return stageSize(zoomedHeight(), BASE_HEIGHT, MAX_STAGE_HEIGHT); }

    /** Leaves a margin around the content, except in a small window where the tiles need all the room. */
    private static int stageSize(int room, int base, int max) {
        return Math.min(room, Math.clamp((int) (room * FILL), base, max));
    }

    private int stageX() { return (zoomedWidth() - stageWidth()) / 2; }
    private int stageY() { return (zoomedHeight() - stageHeight()) / 2; }
    private int stageBottom() { return stageY() + stageHeight() - (roomy() ? 14 : 8); }
    private int infoRight() { return stageX() + stageWidth() - (roomy() ? 20 : 8); }

    /** Left edge of the name and the tiles. The skin gets everything left of it, as long as the tiles still fit. */
    private int infoX() {
        int smallestTiles = roomy() ? ROOMY_TILE * COLUMNS + GAP * 2 : 206;
        return Math.min(stageX() + stageWidth() * 46 / 100, infoRight() - smallestTiles);
    }

    private int skinWidth() { return infoX() - stageX() - 8; }
    private int skinHeight() { return Math.min(stageHeight() - 40, (infoX() - stageX()) * 2); }
    private int tileWidth() { return Math.min(MAX_TILE_WIDTH, (infoRight() - infoX() - GAP * 2) / COLUMNS); }
    private int nameScale() { return stageHeight() >= ROOMY_HEIGHT ? 4 : 3; }
    private int nameY() { return stageY() + (stageHeight() >= ROOMY_HEIGHT ? 42 : 36); }
    private int rankY() { return nameY() + nameScale() * 8 + 5; }
    private int tilesY() { return rankY() + 24 + (showsStaleNote() ? STALE_NOTE_HEIGHT : 0); }

    private int tileHeight() {
        int rows = (KITS.size() + COLUMNS - 1) / COLUMNS;
        return Math.min(MAX_TILE_HEIGHT, (stageBottom() - tilesY() - GAP * (rows - 1)) / rows);
    }

    private boolean showsPlayer() { return state == State.RANKED || state == State.UNRANKED; }
    private boolean showsStaleNote() { return stale && state == State.RANKED; }

    @Override
    protected void init() {
        if (showsPlayer()) {
            float zoom = zoom();
            ResolvableProfile profile = ResolvableProfile.createUnresolved(playerName);
            PlayerSkinWidget skin = new PlayerSkinWidget(Math.round(skinWidth() * zoom), Math.round(skinHeight() * zoom), minecraft.getEntityModels(),
                    () -> minecraft.playerSkinRenderCache().createLookup(profile).get().playerSkin());
            skin.setPosition(Math.round((stageX() + 4) * zoom), Math.round((stageBottom() - skinHeight()) * zoom));
            addRenderableWidget(skin);
        } else if (state == State.FAILED) {
            addRenderableWidget(new HudButton(width / 2 - 55, height / 2 + 24, 110, 20,
                    Component.translatable("tt.lookup.retry"), null, HudPaint::primary, () -> restart(playerName)));
        }
        addRenderableWidget(new HudButton(width - 24, 8, 20, FIELD_HEIGHT, Component.translatable("tt.action.close"), null,
                (ctx, b, on) -> HudPaint.cross(ctx, b.getX() + 6, b.getY() + 5,
                        b.isHovered() || b.isFocused() ? HudTheme.ICE : HudTheme.MUTED), this::onClose));
        searchBox = new EditBox(font, width - 28 - FIELD_WIDTH + 5, 13, FIELD_WIDTH - 10, 9,
                Component.translatable("tt.drawer.search"));
        searchBox.setBordered(false);
        searchBox.setTextColor(HudTheme.ICE);
        searchBox.setTextShadow(false);
        searchBox.setMaxLength(16);
        searchBox.setHint(Component.translatable("tt.drawer.search").withColor(HudTheme.MUTED & 0xFFFFFF));
        searchBox.setValue(searchText);
        searchBox.setResponder(value -> searchText = value);
        addRenderableWidget(searchBox);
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
        if (minecraft.level == null) {
            super.extractBackground(ctx, mouseX, mouseY, delta);
            return;
        }
        // The game's own menu blur, so its strength follows the player's accessibility setting.
        extractBlurredBackground(ctx);
        HudPaint.scrim(ctx, width, height);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        HudPaint.logo(ctx, 8, 8);
        ctx.fill(searchBox.getX() - 5, 8, searchBox.getRight() + 5, 8 + FIELD_HEIGHT, PLATE);
        ctx.outline(searchBox.getX() - 5, 8, searchBox.getWidth() + 10, FIELD_HEIGHT,
                searchBox.isFocused() ? HudTheme.ICE : HudTheme.LINE_STRONG);
        if (showsPlayer()) {
            var pose = ctx.pose();
            pose.pushMatrix();
            pose.scale(zoom(), zoom());
            paintShadow(ctx);
            paintName(ctx);
            paintKits(ctx);
            pose.popMatrix();
        } else {
            paintMessage(ctx);
        }
        super.extractRenderState(ctx, mouseX, mouseY, delta);
    }

    private void paintMessage(GuiGraphicsExtractor ctx) {
        int plate = Math.min(300, width - 32);
        int textWidth = plate - 24;
        int x = (width - textWidth) / 2;
        int y = height / 2 - 22;
        int bottom = height / 2 + switch (state) {
            case FAILED -> 56;
            case LOADING -> 10;
            default -> 34;
        };
        ctx.fill((width - plate) / 2, y - 14, (width + plate) / 2, bottom, PLATE);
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

    /** Flat ellipse under the feet, so the skin stands on something. */
    private void paintShadow(GuiGraphicsExtractor ctx) {
        int centre = stageX() + 4 + skinWidth() / 2;
        int radiusX = skinHeight() / 4;
        int radiusY = Math.max(3, skinHeight() / 28);
        int y = stageBottom() - radiusY;
        for (int row = -radiusY; row <= radiusY; row++) {
            double part = row / (radiusY + 0.5);
            int half = (int) Math.round(radiusX * Math.sqrt(1 - part * part));
            ctx.fill(centre - half, y + row, centre + half, y + row + 1, SHADOW);
        }
    }

    private void paintName(GuiGraphicsExtractor ctx) {
        int x = infoX();
        int pixels = Math.max(1, Math.round(minecraft.getWindow().getGuiScale() * zoom()));
        // Whole screen pixels only, so a long name shrinks without uneven letters.
        float scale = Math.min(nameScale(),
                (float) ((infoRight() - x) * pixels / Math.max(1, font.width(playerName))) / pixels);
        scaledText(ctx, playerName, x, nameY() + (nameScale() - scale) * 8, scale, HudTheme.ICE);

        RankService.OverallPlacement placement = RankService.getInstance().getOverallPlacementForName(playerName);
        int y = rankY();
        if (placement == null) {
            ctx.text(font, I18n.get("tt.lookup.unranked"), x, y + 4, HudTheme.ICE, false);
        } else {
            String rank = "#" + placement.placement();
            scaledText(ctx, rank, x, y, 2, placementColor(placement.placement()));
            ctx.text(font, I18n.get("tt.lookup.points", placement.points()), x + font.width(rank) * 2 + 8, y + 5, HudTheme.ICE, false);
        }
        if (showsStaleNote()) {
            ctx.text(font, HudPaint.fit(font, I18n.get("tt.lookup.stale"), infoRight() - x), x, y + 21, HudTheme.WARNING, false);
        }
    }

    private void scaledText(GuiGraphicsExtractor ctx, String text, float x, float y, float scale, int color) {
        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        ctx.text(font, text, 0, 0, color, false);
        pose.popMatrix();
    }

    private void paintKits(GuiGraphicsExtractor ctx) {
        RankService ranks = RankService.getInstance();
        Map<String, String> current = ranks.getAllKitTiersForName(playerName);
        Map<String, String> retired = ranks.getAllRetiredKitTiersForName(playerName);
        Map<String, String> peaks = ConfigManager.isShowPeakInNametag() ? ranks.getPeakKitTiersForName(playerName) : Map.of();
        for (int i = 0; i < KITS.size(); i++) {
            String kit = KITS.get(i);
            String tier = current.getOrDefault(kit, retired.get(kit));
            String peak = peaks.get(kit);
            paintTile(ctx, kit, tier, peak == null || peak.equals(tier) ? null : "↑" + peak,
                    infoX() + i % COLUMNS * (tileWidth() + GAP), tilesY() + i / COLUMNS * (tileHeight() + GAP));
        }
    }

    /** Kit colour for any tier, a plain plate for none. Only the tier chip tells a retired tier apart. */
    private void paintTile(GuiGraphicsExtractor ctx, String kit, @Nullable String tier, @Nullable String peak, int x, int y) {
        int w = tileWidth();
        int h = tileHeight();
        boolean ranked = tier != null;
        ctx.fill(x, y, x + w, y + h, ranked ? TILE_ALPHA | KitPalette.tile(kit) & 0xFFFFFF : PLATE);

        int icon = w >= ROOMY_TILE ? 22 : 16;
        int iconY = y + (h - icon) / 2;
        if (ranked) KitIcons.drawShadow(ctx, kit, x + 5, iconY + 1, icon, SHADOW);
        KitIcons.draw(ctx, kit, x + 4, iconY, icon, ranked ? 0xFFFFFFFF : 0x59FFFFFF);

        int textX = x + icon + 7;
        boolean peakBelow = peak != null && tier != null && h >= 40;
        int textY = y + (h - (peakBelow ? 34 : 22) + 1) / 2;
        ctx.text(font, kit, textX, textY, ranked ? HudTheme.ICE : HudTheme.MUTED, false);
        if (!ranked) {
            ctx.text(font, "-", textX, textY + 13, HudTheme.MUTED, false);
            return;
        }
        TierChip.draw(ctx, font, tier, textX, textY + 11, 1f);
        if (peakBelow) {
            ctx.fill(textX, textY + 24, textX + font.width(peak) + 5, textY + 35, PEAK_PLATE);
            ctx.text(font, peak, textX + 3, textY + 26, 0xFF000000 | ConfigManager.colorFor("PEAK_INDICATOR"), false);
        }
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
