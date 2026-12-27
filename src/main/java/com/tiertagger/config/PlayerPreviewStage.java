package com.tiertagger.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.StudioTheme;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.TierUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerSkinWidget;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jetbrains.annotations.Nullable;

public final class PlayerPreviewStage {
    public enum BackdropMode {
        DARK("tt.preview.backdrop.dark"),
        SKY("tt.preview.backdrop.sky"),
        WORLD("tt.preview.backdrop.world");

        final String key;

        BackdropMode(String key) {
            this.key = key;
        }
    }

    public enum PreviewTierMode {
        REAL,
        CUSTOM
    }

    public record LivePreviewState(
            boolean enabled,
            boolean world,
            boolean tab,
            boolean chat,
            boolean showSelf,
            boolean showPeak,
            ConfigManager.SeparatorMode separatorMode,
            ConfigManager.SlotPosition slotPosition,
            String selectedKit,
            ToIntFunction<String> colorResolver,
            @Nullable String focusedColorCode
    ) {}

    private record HitPill(int x, int y, int w, int h, Runnable onClick, boolean active, String label) {}

    private BackdropMode backdrop = BackdropMode.DARK;
    private PreviewTierMode tierMode = PreviewTierMode.REAL;
    private boolean customLowTier = false;
    private boolean customRetired = false;
    private int customNumber = 2;

    private String localPlayerName;
    private String previewPlayerName;
    private boolean usingSelfProfile = true;
    private String loadedProfileKey = "";
    private Supplier<PlayerSkinRenderCache.RenderInfo> skinLookupSupplier;

    private PlayerSkinWidget skinWidget;
    private int lastSkinW = -1;
    private int lastSkinH = -1;
    private EditBox playerNameField;

    private int stageX;
    private int stageY;
    private int stageW;
    private int stageH;
    private boolean visible;
    private boolean hasDraggedSkin;
    private float hintAlpha = 1.0f;

    // Motion state
    private final UiMotion.Spring backdropSlideX = new UiMotion.Spring();
    private final UiMotion.Spring backdropSlideW = new UiMotion.Spring();
    private final UiMotion.Spring testerNumSlideX = new UiMotion.Spring();
    private final UiMotion.Spring testerNumSlideW = new UiMotion.Spring();
    private float skyBlend = 0.0f;
    private float worldBlend = 0.0f;
    private int animatedTierAccent = StudioTheme.ACCENT;

    private final List<HitPill> interactivePills = new ArrayList<>();
    private int mePillX, mePillY, mePillW, mePillH;
    private boolean mePillVisible;
    private int applyPillX, applyPillY, applyPillW, applyPillH;
    private boolean applyPillVisible;

    public void initDefaults(Minecraft client) {
        String resolved = resolveLocalPlayerName(client);
        if (localPlayerName == null || localPlayerName.isBlank()) {
            localPlayerName = resolved;
        }
        if (previewPlayerName == null || previewPlayerName.isBlank()) {
            previewPlayerName = resolved;
            usingSelfProfile = true;
        }
    }

    public void attachWidgets(Minecraft client, Font font, int x, int y, int width, int height,
                              java.util.function.Consumer<AbstractWidget> widgetRegistrar) {
        this.stageX = x;
        this.stageY = y;
        this.stageW = width;
        this.stageH = height;
        this.visible = width >= 170 && height >= 200;
        if (!visible || client == null) {
            return;
        }
        initDefaults(client);
        ensureSkinSupplier(client);

        Layout layout = computeLayout(font);
        if (playerNameField == null) {
            playerNameField = new EditBox(font, layout.inputX, layout.inputY, layout.inputW, layout.inputH,
                    Component.translatable("tt.preview.player_placeholder"));
            playerNameField.setMaxLength(24);
            playerNameField.setBordered(false);
            playerNameField.setHint(Component.translatable("tt.preview.player_placeholder")
                    .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(StudioTheme.TEXT_MUTED))));
            playerNameField.setValue(usingSelfProfile ? "" : previewPlayerName);
        } else {
            playerNameField.setPosition(layout.inputX, layout.inputY);
            playerNameField.setWidth(layout.inputW);
        }
        widgetRegistrar.accept(playerNameField);

        if (client.getEntityModels() != null && client.playerSkinRenderCache() != null) {
            if (skinWidget == null || lastSkinW != layout.skinW || lastSkinH != layout.skinH) {
                skinWidget = new PlayerSkinWidget(
                        layout.skinW,
                        layout.skinH,
                        client.getEntityModels(),
                        () -> {
                            ensureSkinSupplier(client);
                            return skinLookupSupplier.get().playerSkin();
                        }
                );
                lastSkinW = layout.skinW;
                lastSkinH = layout.skinH;
            }
            skinWidget.setPosition(layout.skinX, layout.skinY);
            widgetRegistrar.accept(skinWidget);
        }
    }

    public void hideWidgets() {
        this.visible = false;
    }

    public void renderBackgroundLayer(GuiGraphicsExtractor ctx, Font font, int mouseX, int mouseY, float dt) {
        if (!visible) {
            return;
        }
        Layout layout = computeLayout(font);
        if (playerNameField != null) {
            playerNameField.setPosition(layout.inputX, layout.inputY);
            playerNameField.setWidth(layout.inputW);
        }

        // Stage outer frame with subtle 3D elevation shadow
        StudioTheme.drawElevatedShadow(ctx, stageX, stageY, stageW, stageH, 4, 1);
        StudioTheme.drawRoundedPanel(ctx, stageX, stageY, stageW, stageH, 4,
                StudioTheme.STAGE_BG, StudioTheme.HAIRLINE);

        // Player name input container
        boolean inputFocused = playerNameField != null && playerNameField.isFocused();
        StudioTheme.drawRoundedPanel(ctx, layout.inputBoxX, layout.inputBoxY, layout.inputBoxW, layout.inputBoxH, 3,
                StudioTheme.SURFACE_SUBTLE, inputFocused ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE);
        StudioTheme.drawSearchIcon(ctx, layout.inputBoxX + 9, layout.inputBoxY + layout.inputBoxH / 2,
                inputFocused ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
        if (inputFocused) {
            StudioTheme.drawFocusRing(ctx, layout.inputBoxX, layout.inputBoxY, layout.inputBoxW, layout.inputBoxH, 3);
        }
        if (playerNameField != null && playerNameField.isHovered()) {
            ctx.requestCursor(CursorTypes.IBEAM);
        }

        // Smooth backdrop crossfade weights
        skyBlend = UiMotion.damp(skyBlend, backdrop == BackdropMode.SKY ? 1.0f : 0.0f, 14.0f, dt);
        worldBlend = UiMotion.damp(worldBlend, backdrop == BackdropMode.WORLD ? 1.0f : 0.0f, 14.0f, dt);

        int vx = layout.viewportX;
        int vy = layout.viewportY;
        int vw = layout.viewportW;
        int vh = layout.viewportH;

        int topColor = UiMotion.lerpColor(0xFF171B26, 0xFF6B9FF2, skyBlend);
        int botColor = UiMotion.lerpColor(0xFF0C0E13, 0xFFBFDDFC, skyBlend);
        topColor = UiMotion.lerpColor(topColor, 0x26080A0F, worldBlend);
        botColor = UiMotion.lerpColor(botColor, 0x26080A0F, worldBlend);
        int vpBorder = UiMotion.lerpColor(StudioTheme.HAIRLINE, StudioTheme.HAIRLINE_STRONG, worldBlend);

        StudioTheme.drawRoundedPanel(ctx, vx, vy, vw, vh, 3, topColor, vpBorder);
        ctx.fillGradient(vx + 1, vy + 1, vx + vw - 1, vy + vh - 1, topColor, botColor);

        // Subtle tier-tinted ambient spotlight & grounded soft shadow (Dark mode)
        float darkFactor = Math.max(0.0f, 1.0f - skyBlend - worldBlend);
        if (darkFactor > 0.03f) {
            int glowTop = UiMotion.withAlpha(animatedTierAccent, Math.round(20 * darkFactor));
            ctx.fillGradient(vx + 1, vy + 1, vx + vw - 1, vy + Math.min(vh - 1, vh * 3 / 5), glowTop, 0x00000000);
            int floorY = vy + vh - Math.max(28, vh / 5);
            StudioTheme.drawHairlineH(ctx, vx + 12, floorY, vw - 24, UiMotion.scaleAlpha(0x22FFFFFF, darkFactor));
            int shadowCx = vx + vw / 2;
            int shadowCy = vy + vh - Math.max(25, vh / 7);
            StudioTheme.drawSoftEllipseShadow(ctx, shadowCx, shadowCy, 28, 5, darkFactor);
        }

        // Sky grass horizon band
        if (skyBlend > 0.03f) {
            int horizonY = vy + vh - Math.max(22, vh / 5);
            ctx.fillGradient(vx + 1, horizonY, vx + vw - 1, vy + vh - 1,
                    UiMotion.scaleAlpha(0xFF56854B, skyBlend),
                    UiMotion.scaleAlpha(0xFF3E6336, skyBlend));
            StudioTheme.drawHairlineH(ctx, vx + 1, horizonY, vw - 2, UiMotion.scaleAlpha(0x44FFFFFF, skyBlend));
        }
    }

    public void renderForegroundLayer(GuiGraphicsExtractor ctx, Font font, LivePreviewState state,
                                      int mouseX, int mouseY, float dt) {
        if (!visible) {
            return;
        }
        Layout layout = computeLayout(font);
        interactivePills.clear();

        if (hasDraggedSkin) {
            hintAlpha = UiMotion.damp(hintAlpha, 0.0f, 8.0f, dt);
        }

        // Row 1 action chips: "Hae" (when input has unapplied text) & "Minä" (when viewing another player)
        renderPlayerActionChips(ctx, font, layout, mouseX, mouseY);

        // Resolve live tier display and animate tier specular rim
        ResolvedPreview resolved = resolveDisplay(state);
        int targetAccent = resolved.display() != null
                ? state.colorResolver().applyAsInt(stripRetiredPrefix(resolved.display().tier()))
                : StudioTheme.ACCENT;
        animatedTierAccent = UiMotion.lerpColor(animatedTierAccent, 0xFF000000 | (targetAccent & 0xFFFFFF),
                Math.min(1.0f, dt * 12.0f));
        StudioTheme.drawHairlineH(ctx, layout.viewportX + 3, layout.viewportY + 1, layout.viewportW - 6,
                UiMotion.withAlpha(animatedTierAccent, 0x77));

        // Floating nametag plate over player's head
        Component nametagComponent = buildNametagComponent(state, resolved.display(), resolved.showPeakBadge());
        int nametagCenterX = layout.viewportX + layout.viewportW / 2;
        int nametagY = layout.viewportY + 8;
        StudioTheme.drawNametagPlate(ctx, font, nametagComponent, nametagCenterX, nametagY);

        // Subtle status badge above floating backdrop switcher (bottom-left of viewport)
        String badge = null;
        int badgeColor = StudioTheme.TEXT_MUTED;
        if (!state.enabled() || !state.world() || state.slotPosition() == ConfigManager.SlotPosition.OFF) {
            badge = I18n.get("tt.preview.hidden");
        } else if (usingSelfProfile && !state.showSelf()) {
            badge = I18n.get("tt.preview.self_hidden");
        } else if (state.focusedColorCode() != null && !state.focusedColorCode().isBlank()) {
            badge = I18n.get("tt.preview.focusing", shortFocusLabel(state.focusedColorCode()));
            badgeColor = StudioTheme.TEXT_PRIMARY;
        } else if (resolved.isSample()) {
            badge = I18n.get("tt.preview.sample_badge");
        }

        if (badge != null) {
            int bw = font.width(badge) + 10;
            int bh = 14;
            int bx = layout.viewportX + 6;
            int by = layout.backdropY - bh - 4;
            StudioTheme.drawPill(ctx, bx, by, bw, bh, 0xC40E1015, StudioTheme.HAIRLINE);
            ctx.text(font, badge, bx + 5, by + 3, badgeColor, false);
        }

        if (hintAlpha > 0.04f) {
            String hint = I18n.get("tt.preview.drag_hint");
            int color = UiMotion.scaleAlpha(StudioTheme.TEXT_MUTED, hintAlpha);
            int hx = layout.viewportX + layout.viewportW - font.width(hint) - 7;
            int hy = layout.backdropY - font.lineHeight - 4;
            ctx.text(font, hint, hx, hy, color, false);
        }

        // Overlaid translucent 3-way Backdrop switcher inside bottom of viewport
        renderBackdropPills(ctx, font, layout, mouseX, mouseY, dt);

        // Unified Tier tester strip
        renderTierTesterStrip(ctx, font, layout, mouseX, mouseY, dt);

        // Unified Tab & Chat mini previews
        StudioTheme.drawHairlineH(ctx, stageX + 8, layout.contextTop - 4, stageW - 16, StudioTheme.HAIRLINE);
        boolean tabActive = state.enabled() && state.tab() && state.slotPosition() != ConfigManager.SlotPosition.OFF;
        boolean chatActive = state.enabled() && state.chat();
        renderContextBar(ctx, font, layout.contextX, layout.tabBarY, layout.contextW, layout.contextBarH,
                I18n.get("tt.preview.tab_short"), buildTabComponent(state, resolved.display()),
                0xA812151C, tabActive, true);
        renderContextBar(ctx, font, layout.contextX, layout.chatBarY, layout.contextW, layout.contextBarH,
                I18n.get("tt.preview.chat_short"), buildChatComponent(state, resolved.display()),
                0xA80B0D12, chatActive, false);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible || button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (applyPillVisible && inside(mouseX, mouseY, applyPillX, applyPillY, applyPillW, applyPillH)) {
            applyTypedPlayerName();
            return true;
        }
        if (mePillVisible && inside(mouseX, mouseY, mePillX, mePillY, mePillW, mePillH)) {
            resetToSelf();
            return true;
        }
        for (HitPill pill : interactivePills) {
            if (inside(mouseX, mouseY, pill.x, pill.y, pill.w, pill.h)) {
                pill.onClick.run();
                return true;
            }
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (visible && skinWidget != null
                && inside(mouseX, mouseY, skinWidget.getX(), skinWidget.getY(), skinWidget.getWidth(), skinWidget.getHeight())) {
            hasDraggedSkin = true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode) {
        if (!visible || playerNameField == null || !playerNameField.isFocused()) {
            return false;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            applyTypedPlayerName();
            return true;
        }
        return false;
    }

    public boolean isMouseOverStage(double mouseX, double mouseY) {
        return visible && inside(mouseX, mouseY, stageX, stageY, stageW, stageH);
    }

    private void renderPlayerActionChips(GuiGraphicsExtractor ctx, Font font, Layout layout, int mouseX, int mouseY) {
        int curRight = stageX + stageW - 8;
        mePillVisible = !usingSelfProfile;
        if (mePillVisible) {
            String meLabel = I18n.get("tt.preview.me");
            mePillW = layout.meChipW;
            mePillH = 18;
            mePillX = curRight - mePillW;
            mePillY = layout.inputBoxY;
            curRight = mePillX - 4;
            boolean hover = inside(mouseX, mouseY, mePillX, mePillY, mePillW, mePillH);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            StudioTheme.drawPill(ctx, mePillX, mePillY, mePillW, mePillH,
                    hover ? StudioTheme.SURFACE_HOVER : StudioTheme.SURFACE_SUBTLE,
                    hover ? StudioTheme.HAIRLINE_STRONG : StudioTheme.HAIRLINE);
            ctx.centeredText(font, meLabel, mePillX + mePillW / 2,
                    mePillY + (mePillH - font.lineHeight) / 2 + 1, StudioTheme.TEXT_SECONDARY);
        }

        applyPillVisible = hasPendingPlayerInput();
        if (applyPillVisible) {
            String applyLabel = I18n.get("tt.preview.apply_player");
            applyPillW = layout.applyChipW;
            applyPillH = 18;
            applyPillX = curRight - applyPillW;
            applyPillY = layout.inputBoxY;
            boolean hover = inside(mouseX, mouseY, applyPillX, applyPillY, applyPillW, applyPillH);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            StudioTheme.drawPill(ctx, applyPillX, applyPillY, applyPillW, applyPillH,
                    hover ? StudioTheme.ACCENT_HOVER : StudioTheme.ACCENT_SURFACE,
                    hover ? StudioTheme.ACCENT_HOVER : StudioTheme.ACCENT_BORDER);
            ctx.centeredText(font, applyLabel, applyPillX + applyPillW / 2,
                    applyPillY + (applyPillH - font.lineHeight) / 2 + 1, StudioTheme.TEXT_PRIMARY);
        }
    }

    private boolean hasPendingPlayerInput() {
        if (playerNameField == null) {
            return false;
        }
        String sanitized = sanitizePlayerQuery(playerNameField.getValue());
        if (sanitized.isEmpty()) {
            return false;
        }
        if (usingSelfProfile) {
            return localPlayerName == null || !sanitized.equalsIgnoreCase(localPlayerName);
        }
        return !sanitized.equalsIgnoreCase(previewPlayerName);
    }

    private void applyTypedPlayerName() {
        String typed = sanitizePlayerQuery(playerNameField != null ? playerNameField.getValue() : "");
        if (typed.isEmpty() || (localPlayerName != null && typed.equalsIgnoreCase(localPlayerName))) {
            resetToSelf();
            return;
        }
        usingSelfProfile = false;
        previewPlayerName = typed;
        tierMode = PreviewTierMode.REAL;
        loadedProfileKey = "";
        if (playerNameField != null) {
            playerNameField.setValue(typed);
            playerNameField.setFocused(false);
        }
        RankService.getInstance().refreshPlayerNow(typed);
    }

    private void resetToSelf() {
        Minecraft client = Minecraft.getInstance();
        localPlayerName = resolveLocalPlayerName(client);
        previewPlayerName = localPlayerName;
        usingSelfProfile = true;
        loadedProfileKey = "";
        if (playerNameField != null) {
            playerNameField.setValue("");
            playerNameField.setFocused(false);
        }
    }

    static String sanitizePlayerQuery(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.regionMatches(true, 0, "/stt ", 0, 5)) {
            s = s.substring(5).trim();
        } else if (s.regionMatches(true, 0, "stt ", 0, 4)) {
            s = s.substring(4).trim();
        }
        while (s.startsWith("@") || s.startsWith("/")) {
            s = s.substring(1).trim();
        }
        int spaceIdx = s.indexOf(' ');
        if (spaceIdx > 0) {
            s = s.substring(0, spaceIdx);
        }
        if (s.length() > 16) {
            s = s.substring(0, 16);
        }
        return s;
    }

    private void renderBackdropPills(GuiGraphicsExtractor ctx, Font font, Layout layout, int mouseX, int mouseY, float dt) {
        BackdropMode[] modes = BackdropMode.values();
        int totalW = layout.backdropW;
        int pillW = totalW / modes.length;
        int x = layout.backdropX;
        int y = layout.backdropY;
        int h = layout.backdropH;

        StudioTheme.drawPill(ctx, x, y, totalW, h, 0xCC101319, StudioTheme.HAIRLINE);

        int activeIdx = backdrop.ordinal();
        int targetX = x + activeIdx * pillW + 1;
        int targetW = ((activeIdx == modes.length - 1) ? (x + totalW - (x + activeIdx * pillW)) : pillW) - 2;
        float curX = backdropSlideX.step(targetX, 260.0f, 28.0f, dt);
        float curW = backdropSlideW.step(targetW, 260.0f, 28.0f, dt);
        StudioTheme.drawRoundedPanel(ctx, Math.round(curX), y + 1, Math.max(8, Math.round(curW)), h - 2, 3,
                StudioTheme.SURFACE_ACTIVE, StudioTheme.HAIRLINE_STRONG);

        for (int i = 0; i < modes.length; i++) {
            BackdropMode mode = modes[i];
            int px = x + i * pillW;
            int pw = (i == modes.length - 1) ? (x + totalW - px) : pillW;
            boolean active = backdrop == mode;
            boolean hover = inside(mouseX, mouseY, px, y, pw, h);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            if (!active && hover) {
                StudioTheme.drawRoundedRect(ctx, px + 1, y + 1, pw - 2, h - 2, 2, 0x18FFFFFF);
            }
            String label = I18n.get(mode.key);
            int color = active ? StudioTheme.TEXT_PRIMARY : (hover ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            ctx.centeredText(font, label, px + pw / 2, y + (h - font.lineHeight) / 2 + 1, color);

            interactivePills.add(new HitPill(px, y, pw, h, () -> backdrop = mode, active, label));
        }
    }

    private void renderTierTesterStrip(GuiGraphicsExtractor ctx, Font font, Layout layout, int mouseX, int mouseY, float dt) {
        int y = layout.testerY;
        int h = 20;
        int x = layout.testerX;
        int availW = layout.testerW;

        String realLabel = I18n.get("tt.preview.tier_real");
        int realW = Math.max(30, font.width(realLabel) + 10);
        String htLtLabel = customLowTier ? "LT" : "HT";
        int htLtW = 24;
        int retW = 18;
        int leftTrackW = realW + htLtW + retW;

        int trackGap = 6;
        int remaining = Math.max(75, availW - leftTrackW - trackGap);
        int numW = Math.min(20, Math.max(15, remaining / 5));
        int rightTrackW = numW * 5;

        int totalStripW = leftTrackW + trackGap + rightTrackW;
        int leftTrackX = x + Math.max(0, (availW - totalStripW) / 2);
        int rightTrackX = leftTrackX + leftTrackW + trackGap;

        // Left mode track: Oma | HT/LT | R
        StudioTheme.drawPill(ctx, leftTrackX, y, leftTrackW, h, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        List<HitPill> leftPills = List.of(
                new HitPill(leftTrackX, y, realW, h, () -> tierMode = PreviewTierMode.REAL,
                        tierMode == PreviewTierMode.REAL, realLabel),
                new HitPill(leftTrackX + realW, y, htLtW, h, () -> {
                    if (tierMode == PreviewTierMode.REAL) {
                        tierMode = PreviewTierMode.CUSTOM;
                    } else {
                        customLowTier = !customLowTier;
                    }
                }, tierMode == PreviewTierMode.CUSTOM, htLtLabel),
                new HitPill(leftTrackX + realW + htLtW, y, retW, h, () -> {
                    tierMode = PreviewTierMode.CUSTOM;
                    customRetired = !customRetired;
                }, tierMode == PreviewTierMode.CUSTOM && customRetired, "R")
        );
        for (int i = 0; i < leftPills.size(); i++) {
            HitPill p = leftPills.get(i);
            boolean hover = inside(mouseX, mouseY, p.x, y, p.w, h);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            if (p.active) {
                StudioTheme.drawRoundedPanel(ctx, p.x + 1, y + 1, p.w - 2, h - 2, 3,
                        StudioTheme.ACCENT_SURFACE, StudioTheme.ACCENT_BORDER);
            } else if (hover) {
                StudioTheme.drawRoundedRect(ctx, p.x + 1, y + 1, p.w - 2, h - 2, 3, StudioTheme.SURFACE_HOVER);
            }
            int textColor = p.active
                    ? StudioTheme.TEXT_PRIMARY
                    : (hover ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            ctx.centeredText(font, p.label, p.x + p.w / 2, y + (h - font.lineHeight) / 2 + 1, textColor);
            interactivePills.add(p);
        }

        // Right connected 1..5 segmented track
        StudioTheme.drawPill(ctx, rightTrackX, y, rightTrackW, h, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        if (tierMode == PreviewTierMode.CUSTOM) {
            int activeIdx = Math.max(0, Math.min(4, customNumber - 1));
            int targetX = rightTrackX + activeIdx * numW + 1;
            int targetW = numW - 2;
            float curX = testerNumSlideX.step(targetX, 320.0f, 26.0f, dt);
            float curW = testerNumSlideW.step(targetW, 320.0f, 26.0f, dt);
            StudioTheme.drawRoundedPanel(ctx, Math.round(curX), y + 1, Math.max(8, Math.round(curW)), h - 2, 3,
                    StudioTheme.ACCENT_SURFACE, StudioTheme.ACCENT_BORDER);
        }
        for (int n = 1; n <= 5; n++) {
            final int num = n;
            int px = rightTrackX + (n - 1) * numW;
            boolean active = tierMode == PreviewTierMode.CUSTOM && customNumber == num;
            boolean hover = inside(mouseX, mouseY, px, y, numW, h);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            if (!active && hover) {
                StudioTheme.drawRoundedRect(ctx, px + 1, y + 1, numW - 2, h - 2, 3, StudioTheme.SURFACE_HOVER);
            }
            int textColor = active
                    ? StudioTheme.TEXT_PRIMARY
                    : (hover ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            String label = Integer.toString(num);
            ctx.centeredText(font, label, px + numW / 2, y + (h - font.lineHeight) / 2 + 1, textColor);
            interactivePills.add(new HitPill(px, y, numW, h, () -> {
                tierMode = PreviewTierMode.CUSTOM;
                customNumber = num;
            }, active, label));
        }
    }

    private void renderContextBar(GuiGraphicsExtractor ctx, Font font, int x, int y, int w, int h,
                                  String tag, Component preview, int bgColor, boolean active, boolean isTabBar) {
        int barFill = active ? bgColor : 0x800B0D12;
        int barBorder = active ? StudioTheme.HAIRLINE : 0xFF1A1D24;
        StudioTheme.drawRoundedPanel(ctx, x, y, w, h, 3, barFill, barBorder);

        int tagW = Math.max(34, font.width(tag) + 14);
        int tagX = x + 3;
        int tagY = y + 3;
        int tagH = h - 6;
        StudioTheme.drawRoundedRect(ctx, tagX, tagY, tagW, tagH, 2,
                active ? StudioTheme.SURFACE_ACTIVE : StudioTheme.SURFACE_SUBTLE);
        int dotColor = active ? StudioTheme.TEXT_SUCCESS : StudioTheme.TEXT_MUTED;
        int dotY = y + h / 2 - 1;
        ctx.fill(tagX + 4, dotY, tagX + 7, dotY + 3, dotColor);
        ctx.text(font, tag, tagX + 10, y + (h - font.lineHeight) / 2 + 1,
                active ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED, false);

        int textX = x + tagW + 8;
        if (isTabBar) {
            int headSize = 10;
            int headX = textX;
            int headY = y + (h - headSize) / 2;
            int headBg = active ? 0xFF282D38 : 0xFF191C22;
            int headBorder = active ? 0xFF3E4554 : 0xFF252932;
            StudioTheme.drawRoundedPanel(ctx, headX, headY, headSize, headSize, 2, headBg, headBorder);
            int eyeColor = active ? UiMotion.withAlpha(animatedTierAccent, 0xCC) : StudioTheme.TEXT_MUTED;
            ctx.fill(headX + 2, headY + 4, headX + 4, headY + 6, eyeColor);
            ctx.fill(headX + 6, headY + 4, headX + 8, headY + 6, eyeColor);
            textX += headSize + 5;
        }

        int maxTextW = Math.max(20, x + w - 6 - textX);
        ctx.enableScissor(textX, y, x + w - 4, y + h);
        ctx.text(font, preview, textX, y + (h - font.lineHeight) / 2 + 1, StudioTheme.TEXT_PRIMARY, false);
        ctx.disableScissor();
        if (font.width(preview) > maxTextW) {
            ctx.fillGradient(x + w - 16, y + 1, x + w - 2, y + h - 1, 0x00101216, barFill | 0xFF000000);
        }
    }

    private ResolvedPreview resolveDisplay(LivePreviewState state) {
        String sampleKit = "All".equalsIgnoreCase(state.selectedKit())
                ? TierUtils.KIT_SWORD
                : TierUtils.canonicalKit(state.selectedKit());
        String focus = state.focusedColorCode();
        if (isTierCode(focus)) {
            return new ResolvedPreview(new TierDisplayResolver.TierDisplay(sampleKit, focus), false, false);
        }
        if ("PEAK_INDICATOR".equals(focus)) {
            return new ResolvedPreview(new TierDisplayResolver.TierDisplay(sampleKit, "HT2"), false, true);
        }
        if (tierMode == PreviewTierMode.CUSTOM) {
            String code = (customRetired ? "R" : "") + (customLowTier ? "LT" : "HT") + customNumber;
            return new ResolvedPreview(new TierDisplayResolver.TierDisplay(sampleKit, code), false, false);
        }

        RankService ranks = RankService.getInstance();
        String name = previewPlayerName != null ? previewPlayerName : "Steve";
        TierDisplayResolver.TierDisplay real = TierDisplayResolver.resolve(
                state.selectedKit(),
                ranks.getAllKitTiersForName(name),
                ranks.getAllRetiredKitTiersForName(name),
                ranks.getPeakKitTiersForName(name),
                state.showPeak()
        );
        if (real != null) {
            return new ResolvedPreview(real, false, false);
        }
        return new ResolvedPreview(new TierDisplayResolver.TierDisplay(sampleKit, state.showPeak() ? "HT1" : "HT2"), true, false);
    }

    private Component buildNametagComponent(LivePreviewState state, TierDisplayResolver.TierDisplay display, boolean peakBadge) {
        String name = previewPlayerName != null && !previewPlayerName.isBlank() ? previewPlayerName : "Steve";
        Component playerComp = Component.literal(name)
                .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(StudioTheme.TEXT_PRIMARY)));

        boolean worldVisible = state.enabled()
                && state.world()
                && state.slotPosition() != ConfigManager.SlotPosition.OFF
                && !(usingSelfProfile && !state.showSelf());
        if (!worldVisible || display == null) {
            return playerComp;
        }

        ConfigManager.SeparatorMode effectiveSep = "SEPARATOR_STATIC".equals(state.focusedColorCode())
                ? ConfigManager.SeparatorMode.STATIC
                : state.separatorMode();
        MutableComponent tierPart = TierTextFormatter.formatNametag(
                display, state.slotPosition(), effectiveSep, state.colorResolver());
        if (tierPart == null) {
            return playerComp;
        }

        MutableComponent result = Component.empty();
        if (state.slotPosition() == ConfigManager.SlotPosition.LEFT) {
            result.append(tierPart);
        }
        result.append(playerComp);
        if (state.slotPosition() == ConfigManager.SlotPosition.RIGHT) {
            result.append(tierPart);
        }
        if (peakBadge) {
            result.append(Component.literal(" ↑HT1").setStyle(
                    Style.EMPTY.withColor(TextColor.fromRgb(state.colorResolver().applyAsInt("PEAK_INDICATOR")))));
        }
        return result;
    }

    private Component buildTabComponent(LivePreviewState state, TierDisplayResolver.TierDisplay display) {
        String name = previewPlayerName != null && !previewPlayerName.isBlank() ? previewPlayerName : "Steve";
        if (!state.enabled() || !state.tab() || state.slotPosition() == ConfigManager.SlotPosition.OFF) {
            return Component.literal(name).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(StudioTheme.TEXT_MUTED)));
        }
        MutableComponent tierPart = TierTextFormatter.formatNametag(
                display, state.slotPosition(), state.separatorMode(), state.colorResolver());
        Component playerComp = Component.literal(name)
                .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(StudioTheme.TEXT_PRIMARY)));
        if (tierPart == null) {
            return playerComp;
        }
        MutableComponent result = Component.empty();
        if (state.slotPosition() == ConfigManager.SlotPosition.LEFT) {
            result.append(tierPart);
        }
        result.append(playerComp);
        if (state.slotPosition() == ConfigManager.SlotPosition.RIGHT) {
            result.append(tierPart);
        }
        return result;
    }

    private Component buildChatComponent(LivePreviewState state, TierDisplayResolver.TierDisplay display) {
        String name = previewPlayerName != null && !previewPlayerName.isBlank() ? previewPlayerName : "Steve";
        Component chatBody = Component.literal("<" + name + "> gg")
                .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(
                        state.enabled() && state.chat() ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED)));
        if (!state.enabled() || !state.chat()) {
            return chatBody;
        }
        MutableComponent prefix = TierTextFormatter.formatChat(display, state.colorResolver());
        if (prefix == null) {
            return chatBody;
        }
        return Component.empty().append(prefix).append(Component.literal(" ")).append(chatBody);
    }

    private void ensureSkinSupplier(Minecraft client) {
        if (client == null || client.playerSkinRenderCache() == null) {
            return;
        }
        String key = (usingSelfProfile ? "SELF:" : "NAME:") + (previewPlayerName == null ? "" : previewPlayerName);
        if (Objects.equals(loadedProfileKey, key) && skinLookupSupplier != null) {
            return;
        }
        loadedProfileKey = key;
        ResolvableProfile profile;
        if (usingSelfProfile) {
            if (client.player != null) {
                profile = ResolvableProfile.createResolved(client.player.getGameProfile());
            } else if (client.getGameProfile() != null) {
                profile = ResolvableProfile.createResolved(client.getGameProfile());
            } else {
                profile = ResolvableProfile.createUnresolved(previewPlayerName != null ? previewPlayerName : "Steve");
            }
        } else {
            profile = ResolvableProfile.createUnresolved(previewPlayerName != null ? previewPlayerName : "Steve");
        }
        skinLookupSupplier = client.playerSkinRenderCache().createLookup(profile);
    }

    private Layout computeLayout(Font font) {
        int pad = 8;
        int row1Y = stageY + pad;

        int meChipW = Math.max(30, font.width(I18n.get("tt.preview.me")) + 10);
        int applyChipW = Math.max(28, font.width(I18n.get("tt.preview.apply_player")) + 10);
        int reservedW = (!usingSelfProfile ? (meChipW + 4) : 0) + (hasPendingPlayerInput() ? (applyChipW + 4) : 0);

        int inputBoxX = stageX + pad;
        int inputBoxY = row1Y;
        int inputBoxW = Math.max(54, stageW - pad * 2 - reservedW);
        int inputBoxH = 18;
        int inputX = inputBoxX + 18;
        int inputY = inputBoxY + 5;
        int inputW = Math.max(32, inputBoxW - 24);
        int inputH = 10;

        int contextBarH = 20;
        int contextGap = 4;
        int contextTotalH = contextBarH * 2 + contextGap + 6;
        int testerH = 22;

        int viewportX = stageX + pad;
        int viewportY = row1Y + 22;
        int viewportW = stageW - pad * 2;
        int bottomAreaH = testerH + contextTotalH + 10;
        int viewportH = Math.max(106, stageH - (viewportY - stageY) - bottomAreaH);

        // Overlaid translucent 3-way Backdrop switcher inside bottom of viewport
        int backdropW = Math.min(viewportW - 12, 152);
        int backdropH = 16;
        int backdropX = viewportX + (viewportW - backdropW) / 2;
        int backdropY = viewportY + viewportH - backdropH - 5;

        int skinTopOffset = 22;
        int skinBottomPad = 26;
        int skinH = Math.max(60, viewportH - skinTopOffset - skinBottomPad);
        int skinW = Math.min(viewportW - 16, Math.max(52, Math.round(skinH * 0.66f)));
        int skinX = viewportX + (viewportW - skinW) / 2;
        int skinY = viewportY + skinTopOffset;

        int testerX = viewportX;
        int testerY = viewportY + viewportH + 5;
        int testerW = viewportW;

        int contextTop = testerY + testerH + 5;
        int contextX = viewportX;
        int contextW = viewportW;
        int tabBarY = contextTop;
        int chatBarY = contextTop + contextBarH + contextGap;

        return new Layout(
                inputBoxX, inputBoxY, inputBoxW, inputBoxH,
                inputX, inputY, inputW, inputH,
                meChipW, applyChipW,
                backdropX, backdropY, backdropW, backdropH,
                viewportX, viewportY, viewportW, viewportH,
                skinX, skinY, skinW, skinH,
                testerX, testerY, testerW,
                contextTop, contextX, contextW, contextBarH, tabBarY, chatBarY
        );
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
        return "Steve";
    }

    private static String stripRetiredPrefix(@Nullable String tier) {
        if (tier == null) {
            return "";
        }
        return tier.startsWith("R") ? tier.substring(1) : tier;
    }

    private static boolean isTierCode(@Nullable String code) {
        if (code == null || code.length() != 3) {
            return false;
        }
        String upper = code.toUpperCase(Locale.ROOT);
        return (upper.startsWith("HT") || upper.startsWith("LT"))
                && upper.charAt(2) >= '1' && upper.charAt(2) <= '5';
    }

    private static String shortFocusLabel(String code) {
        if ("SEPARATOR_STATIC".equals(code)) {
            return I18n.get("tt.colors.separator");
        }
        if ("PEAK_INDICATOR".equals(code)) {
            return I18n.get("tt.colors.peak");
        }
        return code;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private record ResolvedPreview(TierDisplayResolver.TierDisplay display, boolean isSample, boolean showPeakBadge) {}

    private record Layout(
            int inputBoxX, int inputBoxY, int inputBoxW, int inputBoxH,
            int inputX, int inputY, int inputW, int inputH,
            int meChipW, int applyChipW,
            int backdropX, int backdropY, int backdropW, int backdropH,
            int viewportX, int viewportY, int viewportW, int viewportH,
            int skinX, int skinY, int skinW, int skinH,
            int testerX, int testerY, int testerW,
            int contextTop, int contextX, int contextW, int contextBarH, int tabBarY, int chatBarY
    ) {}
}
