package com.tiertagger.wheel;

import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.HexColor;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Hold-to-open kit picker drawn on the HUD.
 *
 * <p>It is deliberately not a Screen: opening one releases every movement key. Here only the mouse is
 * redirected, so the player keeps walking and sprinting while choosing.
 */
public final class KitWheelOverlay {
    private static final KitWheelOverlay INSTANCE = new KitWheelOverlay();

    /** Mouse travel, in window pixels, before a slice is chosen and where the pointer stops. */
    private static final double DEAD_ZONE = 28.0;
    private static final double MAX_REACH = 90.0;
    private static final float OPEN_SECONDS = 0.12f;

    private final KitWheelTextures textures = new KitWheelTextures();
    private final float[] glow = new float[KitWheelModel.KITS.size()];
    private boolean open;
    private int savedSlice;
    private int aimedSlice = KitWheelModel.NONE;
    private double pointerX;
    private double pointerY;
    private float openProgress;
    private long lastFrameNanos;

    private KitWheelOverlay() {}

    public static KitWheelOverlay getInstance() {
        return INSTANCE;
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        if (open) return;
        ConfigManager.beginDraft();
        savedSlice = KitWheelModel.indexOf(
                TierDisplayResolver.canonicalSelectedKit(ConfigManager.get().selectedKit));
        aimedSlice = KitWheelModel.NONE;
        pointerX = 0;
        pointerY = 0;
        openProgress = 0f;
        lastFrameNanos = 0L;
        Arrays.fill(glow, 0f);
        open = true;
    }

    /** Keeps the aimed kit. Letting go in the middle changes nothing. */
    public void release() {
        if (!open) return;
        open = false;
        if (aimedSlice == KitWheelModel.NONE || aimedSlice == savedSlice) {
            ConfigManager.discardDraft();
        } else {
            ConfigManager.commitDraft();
        }
    }

    public void cancel() {
        if (!open) return;
        open = false;
        ConfigManager.discardDraft();
    }

    public void moveBy(double dx, double dy) {
        if (!open) return;
        pointerX += dx;
        pointerY += dy;
        double reach = Math.hypot(pointerX, pointerY);
        if (reach > MAX_REACH) {
            pointerX *= MAX_REACH / reach;
            pointerY *= MAX_REACH / reach;
        }
        int slice = KitWheelModel.sliceAt(pointerX, pointerY, DEAD_ZONE);
        if (slice == aimedSlice) return;
        aimedSlice = slice;
        // The draft is what nametags, tab list and chat read, so the world previews the aimed kit.
        ConfigManager.setSelectedKit(KitWheelModel.KITS.get(slice == KitWheelModel.NONE ? savedSlice : slice));
    }

    public void render(GuiGraphicsExtractor ctx) {
        if (!open) return;
        Font font = Minecraft.getInstance().font;
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        openProgress = Math.min(1f, openProgress + dt / OPEN_SECONDS);
        float eased = UiMotion.easeOutCubic(openProgress);

        int outer = Math.clamp((Math.min(ctx.guiWidth(), ctx.guiHeight()) - 40) / 2, 84, 131);
        int inner = Math.round(outer * 0.49f);
        int cx = ctx.guiWidth() / 2;
        int cy = ctx.guiHeight() / 2;
        textures.resize(outer, inner);

        var pose = ctx.pose();
        pose.pushMatrix();
        float scale = 0.92f + 0.08f * eased;
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        pose.translate(-cx, -cy);

        textures.drawRing(ctx, cx, cy, eased);
        for (int i = 0; i < glow.length; i++) {
            glow[i] = UiMotion.damp(glow[i], i == aimedSlice ? 1f : 0f, 30f, dt);
            if (glow[i] > 0.02f) textures.drawHighlight(ctx, i, cx, cy, glow[i] * eased);
        }
        renderSlices(ctx, font, cx, cy, (inner + outer) / 2, outer >= 110 ? 24 : 18, eased);
        renderHub(ctx, font, cx, cy, inner - KitWheelTextures.HUB_GAP, eased);
        pose.popMatrix();
    }

    private void renderSlices(GuiGraphicsExtractor ctx, Font font, int cx, int cy, int radius, int icon, float alpha) {
        int blockHeight = icon + 3 + 8;
        for (int i = 0; i < KitWheelModel.KITS.size(); i++) {
            double angle = KitWheelModel.centreAngle(i);
            int x = cx + (int) Math.round(Math.sin(angle) * radius);
            int y = cy - (int) Math.round(Math.cos(angle) * radius) - blockHeight / 2;
            int ink = UiMotion.scaleAlpha(UiMotion.lerpColor(HudTheme.ICE, HudTheme.INK, glow[i]), alpha);
            String kit = KitWheelModel.KITS.get(i);
            KitIcons.draw(ctx, kit, x - icon / 2, y, icon, ink);
            String label = label(kit);
            int width = font.width(label);
            ctx.text(font, label, x - width / 2, y + icon + 3, ink, false);
            if (i == savedSlice) {
                int mark = UiMotion.lerpColor(HudTheme.ON, HudTheme.INK, glow[i]);
                ctx.fill(x - width / 2, y + icon + 13, x - width / 2 + width - 1, y + icon + 14,
                        UiMotion.scaleAlpha(mark, alpha));
            }
        }
    }

    private void renderHub(GuiGraphicsExtractor ctx, Font font, int cx, int cy, int radius, float alpha) {
        boolean aiming = aimedSlice != KitWheelModel.NONE;
        String kit = KitWheelModel.KITS.get(aiming ? aimedSlice : savedSlice);
        int ice = UiMotion.scaleAlpha(HudTheme.ICE, alpha);
        int icon = radius >= 50 ? 28 : 18;
        int y = cy - (icon + 32) / 2;
        KitIcons.draw(ctx, kit, cx - icon / 2, y, icon, ice);
        ctx.text(font, label(kit), cx - font.width(label(kit)) / 2, y + icon + 5, ice, false);
        int footY = y + icon + 18;

        if (ConfigManager.isDisabled()) {
            centredLines(ctx, font, I18n.get("tt.wheel.disabled"), cx, footY, radius,
                    UiMotion.scaleAlpha(HudTheme.WARNING, alpha));
        } else if (!aiming) {
            centredLines(ctx, font, I18n.get("tt.wheel.hint"), cx, footY, radius,
                    UiMotion.scaleAlpha(HudTheme.MUTED, alpha));
        } else {
            TierDisplayResolver.TierDisplay own = ownTier(kit);
            if (own == null) {
                centredLines(ctx, font, I18n.get("tt.wheel.no_tier"), cx, footY, radius,
                        UiMotion.scaleAlpha(HudTheme.MUTED, alpha));
            } else {
                drawTierChip(ctx, font, own.tier(), cx, footY - 2, alpha);
            }
        }
    }

    private static void centredLines(GuiGraphicsExtractor ctx, Font font, String text, int cx, int y, int radius, int argb) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), Math.round(radius * 1.6f));
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.text(font, lines.get(i), cx - font.width(lines.get(i)) / 2, y + i * 10, argb, false);
        }
    }

    /** Tier on a solid block, because the darkest tier colours are unreadable as text on the hub. */
    private static void drawTierChip(GuiGraphicsExtractor ctx, Font font, String tier, int cx, int y, float alpha) {
        int rgb = ConfigManager.colorFor(TierDisplayResolver.baseTier(tier));
        int width = font.width(tier) + 9;
        int x = cx - width / 2;
        ctx.fill(x, y, x + width, y + 13, UiMotion.scaleAlpha(0xFF000000 | rgb, alpha));
        ctx.text(font, tier, x + 5, y + 3, UiMotion.scaleAlpha(HexColor.inkOn(rgb), alpha), false);
    }

    private static TierDisplayResolver.TierDisplay ownTier(String kit) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return null;
        String name = GameProfileCompat.getName(client.player.getGameProfile());
        if (name == null || name.isBlank()) return null;
        RankService ranks = RankService.getInstance();
        return TierDisplayResolver.resolve(kit, ranks.getAllKitTiersForName(name),
                ranks.getAllRetiredKitTiersForName(name), ranks.getPeakKitTiersForName(name),
                ConfigManager.isShowPeakInNametag());
    }

    private static String label(String kit) {
        return KitWheelModel.ALL.equals(kit) ? I18n.get("tt.kit.all") : kit;
    }
}
