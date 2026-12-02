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
import net.minecraft.world.entity.player.PlayerSkin;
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

    private record HitPill(int x, int y, int w, int h, Runnable onClick, boolean active, String label, int accentColor) {}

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

    private final List<HitPill> interactivePills = new ArrayList<>();
    private int mePillX, mePillY, mePillW, mePillH;
    private boolean mePillVisible;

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
            playerNameField.setMaxLength(16);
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

        // Stage outer frame
        StudioTheme.drawRoundedPanel(ctx, stageX, stageY, stageW, stageH, 4,
                StudioTheme.STAGE_BG, StudioTheme.HAIRLINE);

        // Player name input container
        boolean inputFocused = playerNameField != null && playerNameField.isFocused();
        StudioTheme.drawRoundedPanel(ctx, layout.inputBoxX, layout.inputBoxY, layout.inputBoxW, layout.inputBoxH, 3,
                StudioTheme.SURFACE_SUBTLE, inputFocused ? StudioTheme.ACCENT_BORDER : StudioTheme.HAIRLINE);
        if (playerNameField != null && playerNameField.isHovered()) {
            ctx.requestCursor(CursorTypes.IBEAM);
        }

        // Viewport backdrop
        int vx = layout.viewportX;
        int vy = layout.viewportY;
        int vw = layout.viewportW;
        int vh = layout.viewportH;
        switch (backdrop) {
            case DARK -> {
                StudioTheme.drawRoundedPanel(ctx, vx, vy, vw, vh, 4, 0xFF12151D, StudioTheme.HAIRLINE);
                ctx.fillGradient(vx + 1, vy + 1, vx + vw - 1, vy + vh - 1, 0xFF171B26, 0xFF0C0E13);
                int floorY = vy + vh - Math.max(18, vh / 6);
                StudioTheme.drawHairlineH(ctx, vx + 12, floorY, vw - 24, 0x26FFFFFF);
                int shadowCx = vx + vw / 2;
                int shadowCy = vy + vh - Math.max(13, vh / 10);
                ctx.fill(shadowCx - 26, shadowCy - 2, shadowCx + 26, shadowCy + 3, 0x44000000);
                ctx.fill(shadowCx - 18, shadowCy - 3, shadowCx + 18, shadowCy + 4, 0x55000000);
            }
            case SKY -> {
                StudioTheme.drawRoundedPanel(ctx, vx, vy, vw, vh, 4, 0xFF84B5F7, StudioTheme.HAIRLINE);
                int horizonY = vy + vh - Math.max(22, vh / 5);
                ctx.fillGradient(vx + 1, vy + 1, vx + vw - 1, horizonY, 0xFF6B9FF2, 0xFFBFDDFC);
                ctx.fillGradient(vx + 1, horizonY, vx + vw - 1, vy + vh - 1, 0xFF56854B, 0xFF3E6336);
                StudioTheme.drawHairlineH(ctx, vx + 1, horizonY, vw - 2, 0x44FFFFFF);
            }
            case WORLD -> {
                StudioTheme.drawRoundedPanel(ctx, vx, vy, vw, vh, 4, 0x26080A0F, StudioTheme.HAIRLINE_STRONG);
            }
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

        // Top bar: optional "Minä" reset chip + 3-way Backdrop pills
        mePillVisible = !usingSelfProfile;
        if (mePillVisible) {
            String meLabel = I18n.get("tt.preview.me");
            mePillW = Math.max(28, font.width(meLabel) + 10);
            mePillH = 16;
            mePillX = layout.inputBoxX + layout.inputBoxW + 4;
            mePillY = layout.inputBoxY + 1;
            boolean meHover = inside(mouseX, mouseY, mePillX, mePillY, mePillW, mePillH);
            if (meHover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            StudioTheme.drawPill(ctx, mePillX, mePillY, mePillW, mePillH,
                    meHover ? StudioTheme.SURFACE_HOVER : StudioTheme.SURFACE_SUBTLE,
                    meHover ? StudioTheme.HAIRLINE_STRONG : StudioTheme.HAIRLINE);
            ctx.centeredText(font, meLabel, mePillX + mePillW / 2, mePillY + (mePillH - font.lineHeight) / 2 + 1,
                    StudioTheme.TEXT_SECONDARY);
        }

        renderBackdropPills(ctx, font, layout, mouseX, mouseY);

        // Resolve live tier display
        ResolvedPreview resolved = resolveDisplay(state);
        Component nametagComponent = buildNametagComponent(state, resolved.display(), resolved.showPeakBadge());

        // Floating nametag plate over player's head
        int nametagCenterX = layout.viewportX + layout.viewportW / 2;
        int nametagY = layout.viewportY + 7;
        StudioTheme.drawNametagPlate(ctx, font, nametagComponent, nametagCenterX, nametagY);

        // Subtle status badge in bottom-left of viewport (sample / hidden / focusing)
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
            int by = layout.viewportY + layout.viewportH - bh - 5;
            StudioTheme.drawPill(ctx, bx, by, bw, bh, 0xB80E1015, StudioTheme.HAIRLINE);
            ctx.text(font, badge, bx + 5, by + 3, badgeColor, false);
        }

        if (hintAlpha > 0.04f) {
            String hint = I18n.get("tt.preview.drag_hint");
            int color = UiMotion.scaleAlpha(StudioTheme.TEXT_MUTED, hintAlpha);
            int hx = layout.viewportX + layout.viewportW - font.width(hint) - 7;
            int hy = layout.viewportY + layout.viewportH - font.lineHeight - 6;
            ctx.text(font, hint, hx, hy, color, false);
        }

        // Tier tester strip
        renderTierTesterStrip(ctx, font, layout, mouseX, mouseY);

        // Unified Tab & Chat mini previews
        StudioTheme.drawHairlineH(ctx, stageX + 8, layout.contextTop - 4, stageW - 16, StudioTheme.HAIRLINE);
        renderContextBar(ctx, font, layout.contextX, layout.tabBarY, layout.contextW, layout.contextBarH,
                I18n.get("tt.preview.tab_short"), buildTabComponent(state, resolved.display()),
                0xA812151C);
        renderContextBar(ctx, font, layout.contextX, layout.chatBarY, layout.contextW, layout.contextBarH,
                I18n.get("tt.preview.chat_short"), buildChatComponent(state, resolved.display()),
                0xA80B0D12);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible || button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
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

    private void applyTypedPlayerName() {
        String typed = playerNameField.getValue().trim();
        if (typed.isEmpty() || (localPlayerName != null && typed.equalsIgnoreCase(localPlayerName))) {
            resetToSelf();
            return;
        }
        usingSelfProfile = false;
        previewPlayerName = typed;
        tierMode = PreviewTierMode.REAL;
        loadedProfileKey = "";
        playerNameField.setFocused(false);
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

    private void renderBackdropPills(GuiGraphicsExtractor ctx, Font font, Layout layout, int mouseX, int mouseY) {
        BackdropMode[] modes = BackdropMode.values();
        int totalW = layout.backdropW;
        int pillW = totalW / modes.length;
        int x = layout.backdropX;
        int y = layout.backdropY;
        int h = layout.backdropH;

        StudioTheme.drawRoundedPanel(ctx, x, y, totalW, h, 3, StudioTheme.SURFACE_SUBTLE, StudioTheme.HAIRLINE);
        for (int i = 0; i < modes.length; i++) {
            BackdropMode mode = modes[i];
            int px = x + i * pillW;
            int pw = (i == modes.length - 1) ? (x + totalW - px) : pillW;
            boolean active = backdrop == mode;
            boolean hover = inside(mouseX, mouseY, px, y, pw, h);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            if (active) {
                StudioTheme.drawRoundedPanel(ctx, px + 1, y + 1, pw - 2, h - 2, 2,
                        StudioTheme.SURFACE_ACTIVE, StudioTheme.HAIRLINE_STRONG);
            } else if (hover) {
                StudioTheme.drawRoundedRect(ctx, px + 1, y + 1, pw - 2, h - 2, 2, StudioTheme.SURFACE_HOVER);
            }
            String label = I18n.get(mode.key);
            int color = active ? StudioTheme.TEXT_PRIMARY : (hover ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            ctx.centeredText(font, label, px + pw / 2, y + (h - font.lineHeight) / 2 + 1, color);

            interactivePills.add(new HitPill(px, y, pw, h, () -> backdrop = mode, active, label, StudioTheme.ACCENT));
        }
    }

    private void renderTierTesterStrip(GuiGraphicsExtractor ctx, Font font, Layout layout, int mouseX, int mouseY) {
        int y = layout.testerY;
        int h = 18;
        int x = layout.testerX;
        int availW = layout.testerW;

        List<HitPill> planned = new ArrayList<>();
        String realLabel = I18n.get("tt.preview.tier_real");
        int realW = Math.max(30, font.width(realLabel) + 10);
        planned.add(new HitPill(0, y, realW, h, () -> tierMode = PreviewTierMode.REAL,
                tierMode == PreviewTierMode.REAL, realLabel, StudioTheme.ACCENT));

        String htLtLabel = customLowTier ? "LT" : "HT";
        int htLtW = 24;
        planned.add(new HitPill(0, y, htLtW, h, () -> {
            if (tierMode == PreviewTierMode.REAL) {
                tierMode = PreviewTierMode.CUSTOM;
            } else {
                customLowTier = !customLowTier;
            }
        }, tierMode == PreviewTierMode.CUSTOM, htLtLabel, StudioTheme.ACCENT));

        int retW = 16;
        planned.add(new HitPill(0, y, retW, h, () -> {
            tierMode = PreviewTierMode.CUSTOM;
            customRetired = !customRetired;
        }, tierMode == PreviewTierMode.CUSTOM && customRetired, "R", StudioTheme.ACCENT));

        int fixedUsed = realW + htLtW + retW + 3 * 3 + 4;
        int remaining = Math.max(70, availW - fixedUsed);
        int numW = Math.min(20, Math.max(14, (remaining - 8) / 5));

        for (int n = 1; n <= 5; n++) {
            final int num = n;
            planned.add(new HitPill(0, y, numW, h, () -> {
                tierMode = PreviewTierMode.CUSTOM;
                customNumber = num;
            }, tierMode == PreviewTierMode.CUSTOM && customNumber == num, Integer.toString(num), StudioTheme.ACCENT));
        }

        int totalStripW = fixedUsed + 5 * numW + 8;
        int curX = x + Math.max(0, (availW - totalStripW) / 2);

        for (int i = 0; i < planned.size(); i++) {
            HitPill p = planned.get(i);
            int gap = (i == 0 || i == 2) ? 5 : 2;
            boolean hover = inside(mouseX, mouseY, curX, y, p.w, h);
            if (hover) {
                ctx.requestCursor(CursorTypes.POINTING_HAND);
            }
            int fill = p.active
                    ? StudioTheme.ACCENT_SURFACE
                    : (hover ? StudioTheme.SURFACE_HOVER : StudioTheme.SURFACE_SUBTLE);
            int border = p.active
                    ? StudioTheme.ACCENT_BORDER
                    : (hover ? StudioTheme.HAIRLINE_STRONG : StudioTheme.HAIRLINE);
            int textColor = p.active
                    ? StudioTheme.TEXT_PRIMARY
                    : (hover ? StudioTheme.TEXT_SECONDARY : StudioTheme.TEXT_MUTED);
            StudioTheme.drawPill(ctx, curX, y, p.w, h, fill, border);
            ctx.centeredText(font, p.label, curX + p.w / 2, y + (h - font.lineHeight) / 2 + 1, textColor);

            interactivePills.add(new HitPill(curX, y, p.w, h, p.onClick, p.active, p.label, p.accentColor));
            curX += p.w + gap;
        }
    }

    private void renderContextBar(GuiGraphicsExtractor ctx, Font font, int x, int y, int w, int h,
                                  String tag, Component preview, int bgColor) {
        StudioTheme.drawRoundedPanel(ctx, x, y, w, h, 3, bgColor, StudioTheme.HAIRLINE);
        int tagW = Math.max(28, font.width(tag) + 8);
        StudioTheme.drawRoundedRect(ctx, x + 3, y + 3, tagW, h - 6, 2, StudioTheme.SURFACE_ACTIVE);
        ctx.centeredText(font, tag, x + 3 + tagW / 2, y + (h - font.lineHeight) / 2 + 1, StudioTheme.TEXT_MUTED);

        int textX = x + tagW + 8;
        int maxTextW = Math.max(20, x + w - 6 - textX);
        ctx.enableScissor(textX, y, x + w - 4, y + h);
        ctx.text(font, preview, textX, y + (h - font.lineHeight) / 2 + 1, StudioTheme.TEXT_PRIMARY, false);
        ctx.disableScissor();
        if (font.width(preview) > maxTextW) {
            ctx.fillGradient(x + w - 16, y + 1, x + w - 2, y + h - 1, 0x00101216, bgColor | 0xFF000000);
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
        int topY = stageY + pad;
        int backdropH = 18;
        int backdropW = Math.min(124, Math.max(96, stageW - 110));
        if (stageW < 235) {
            backdropW = 92;
        }
        int backdropX = stageX + stageW - pad - backdropW;
        int backdropY = topY;

        int meReserve = usingSelfProfile ? 0 : (Math.max(28, font.width(I18n.get("tt.preview.me")) + 10) + 4);
        int inputBoxX = stageX + pad;
        int inputBoxY = topY;
        int inputBoxW = Math.max(52, backdropX - inputBoxX - 6 - meReserve);
        int inputBoxH = 18;
        int inputX = inputBoxX + 5;
        int inputY = inputBoxY + 5;
        int inputW = Math.max(36, inputBoxW - 10);
        int inputH = 10;

        int contextBarH = 20;
        int contextGap = 4;
        int contextTotalH = contextBarH * 2 + contextGap + 6;
        int testerH = 20;

        int viewportX = stageX + pad;
        int viewportY = topY + 24;
        int viewportW = stageW - pad * 2;
        int bottomAreaH = testerH + contextTotalH + 10;
        int viewportH = Math.max(104, stageH - (viewportY - stageY) - bottomAreaH);

        int skinTopOffset = 23;
        int skinBottomPad = 8;
        int skinH = Math.max(72, viewportH - skinTopOffset - skinBottomPad);
        int skinW = Math.min(viewportW - 16, Math.max(56, Math.round(skinH * 0.66f)));
        int skinX = viewportX + (viewportW - skinW) / 2;
        int skinY = viewportY + skinTopOffset;

        int testerX = viewportX;
        int testerY = viewportY + viewportH + 6;
        int testerW = viewportW;

        int contextTop = testerY + testerH + 6;
        int contextX = viewportX;
        int contextW = viewportW;
        int tabBarY = contextTop;
        int chatBarY = contextTop + contextBarH + contextGap;

        return new Layout(
                inputBoxX, inputBoxY, inputBoxW, inputBoxH,
                inputX, inputY, inputW, inputH,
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
            int backdropX, int backdropY, int backdropW, int backdropH,
            int viewportX, int viewportY, int viewportW, int viewportH,
            int skinX, int skinY, int skinW, int skinH,
            int testerX, int testerY, int testerW,
            int contextTop, int contextX, int contextW, int contextBarH, int tabBarY, int chatBarY
    ) {}
}
