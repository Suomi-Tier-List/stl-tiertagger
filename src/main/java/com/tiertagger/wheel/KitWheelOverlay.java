package com.tiertagger.wheel;

import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.util.GameProfileCompat;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
    private static final int CHIP_PADDING = 7;

    private final KitWheelTextures textures = new KitWheelTextures();
    private final float[] glow = new float[KitWheelModel.KITS.size()];
    /** The player's own tier for each slice, or null where there is none. */
    private final String[] ownTiers = new String[KitWheelModel.KITS.size()];
    /** Where each slice's content goes, worked out when the wheel opens or changes size. */
    private final KitWheelLayout.Spot[] spots = new KitWheelLayout.Spot[KitWheelModel.KITS.size()];
    private int laidOutRadius;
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
        loadOwnTiers();
        laidOutRadius = 0;
        open = true;
    }

    /** Keeps the aimed kit. Letting go in the middle changes nothing. */
    public void release() {
        if (!open) return;
        open = false;
        if (aimedSlice == KitWheelModel.NONE || aimedSlice == savedSlice) {
            ConfigManager.discardDraft();
        } else if (!ConfigManager.commitDraft()) {
            ConfigManager.keepDraftUnsaved();
            Minecraft client = Minecraft.getInstance();
            if (client.player != null) client.player.sendSystemMessage(Component.translatable("tt.message.save_failed"));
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
        if (laidOutRadius != outer) layOutSlices(font, inner, outer);

        var pose = ctx.pose();
        pose.pushMatrix();
        float scale = 0.92f + 0.08f * eased;
        pose.translate(cx, cy);
        pose.scale(scale, scale);
        pose.translate(-cx, -cy);

        for (int i = 0; i < glow.length; i++) {
            glow[i] = UiMotion.damp(glow[i], i == aimedSlice ? 1f : 0f, 30f, dt);
            String kit = KitWheelModel.KITS.get(i);
            int tile = UiMotion.lerpColor(KitPalette.tile(kit), KitPalette.aimedTile(kit), glow[i]);
            textures.drawSlice(ctx, i, cx, cy, UiMotion.scaleAlpha(tile, eased));
            if (glow[i] > 0.02f) {
                textures.drawRim(ctx, i, cx, cy, UiMotion.scaleAlpha(KitPalette.TEXT, glow[i] * eased));
            }
        }
        textures.drawHub(ctx, cx, cy, UiMotion.scaleAlpha(KitPalette.HUB, eased));
        renderSlices(ctx, font, cx, cy, outer, eased);
        renderHub(ctx, font, cx, cy, inner - KitWheelTextures.HUB_GAP, eased);
        pose.popMatrix();
    }

    static int iconSize(int outer) {
        return outer >= 124 ? 24 : 18;
    }

    private boolean hasChip(int slice, int outer) {
        return outer >= 110 && ownTiers[slice] != null;
    }

    private void layOutSlices(Font font, int inner, int outer) {
        for (int i = 0; i < spots.length; i++) {
            spots[i] = KitWheelLayout.place(i, inner, outer, iconSize(outer), font.width(label(KitWheelModel.KITS.get(i))),
                    hasChip(i, outer) ? font.width(ownTiers[i]) + CHIP_PADDING : 0);
        }
        laidOutRadius = outer;
    }

    private void renderSlices(GuiGraphicsExtractor ctx, Font font, int cx, int cy, int outer, float alpha) {
        int icon = iconSize(outer);
        int ink = UiMotion.scaleAlpha(KitPalette.TEXT, alpha);
        for (int i = 0; i < KitWheelModel.KITS.size(); i++) {
            int x = cx + spots[i].x();
            int y = cy + spots[i].y();
            String kit = KitWheelModel.KITS.get(i);
            int iconY = y - Math.round(KitWheelLayout.ICON_LIFT * glow[i]);
            KitIcons.drawShadow(ctx, kit, x - icon / 2, iconY + 1, icon, UiMotion.scaleAlpha(KitPalette.ICON_SHADOW, alpha));
            KitIcons.drawShadow(ctx, kit, x - icon / 2 + 1, iconY + 1, icon, UiMotion.scaleAlpha(KitPalette.ICON_SHADOW, alpha));
            KitIcons.draw(ctx, kit, x - icon / 2, iconY, icon, ink);
            String label = label(kit);
            int width = font.width(label);
            ctx.text(font, label, x - width / 2, y + icon + KitWheelLayout.LABEL_TOP, ink, false);
            if (i == savedSlice) {
                ctx.fill(x - width / 2, y + icon + 12, x - width / 2 + width - 1, y + icon + 13,
                        UiMotion.scaleAlpha(KitPalette.TEXT, alpha));
            }
            if (hasChip(i, outer)) {
                drawTierChip(ctx, font, ownTiers[i], x, y + icon + KitWheelLayout.CHIP_TOP, alpha);
            }
        }
    }

    private void renderHub(GuiGraphicsExtractor ctx, Font font, int cx, int cy, int radius, float alpha) {
        boolean aiming = aimedSlice != KitWheelModel.NONE;
        int slice = aiming ? aimedSlice : savedSlice;
        String kit = KitWheelModel.KITS.get(slice);
        int ink = UiMotion.scaleAlpha(KitPalette.TEXT, alpha);
        int icon = radius >= 50 ? 28 : 18;
        int y = cy - (icon + 32) / 2;
        KitIcons.draw(ctx, kit, cx - icon / 2, y, icon, ink);
        ctx.text(font, label(kit), cx - font.width(label(kit)) / 2, y + icon + 5, ink, false);
        int footY = y + icon + 18;

        if (ConfigManager.isDisabled()) {
            centredLines(ctx, font, I18n.get("tt.wheel.disabled"), cx, footY, radius,
                    UiMotion.scaleAlpha(HudTheme.WARNING, alpha));
        } else if (!aiming) {
            centredLines(ctx, font, I18n.get("tt.wheel.hint"), cx, footY, radius,
                    UiMotion.scaleAlpha(KitPalette.TEXT_MUTED, alpha));
        } else if (ownTiers[slice] == null) {
            centredLines(ctx, font, I18n.get("tt.wheel.no_tier"), cx, footY, radius,
                    UiMotion.scaleAlpha(KitPalette.TEXT_MUTED, alpha));
        } else {
            drawTierChip(ctx, font, ownTiers[slice], cx, footY - 1, alpha);
        }
    }

    private static void centredLines(GuiGraphicsExtractor ctx, Font font, String text, int cx, int y, int radius, int argb) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), Math.round(radius * 1.6f));
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.text(font, lines.get(i), cx - font.width(lines.get(i)) / 2, y + i * 10, argb, false);
        }
    }

    /** Same label as in the site's overall list: filled for a current tier, outlined for a retired one. */
    private static void drawTierChip(GuiGraphicsExtractor ctx, Font font, String tier, int cx, int y, float alpha) {
        KitPalette.Chip chip = KitPalette.chip(tier);
        int width = font.width(tier) + CHIP_PADDING;
        int x = cx - width / 2;
        ctx.fill(x, y, x + width, y + KitWheelLayout.CHIP_HEIGHT, UiMotion.scaleAlpha(chip.border(), alpha));
        if (chip.fill() != chip.border()) {
            ctx.fill(x + 1, y + 1, x + width - 1, y + KitWheelLayout.CHIP_HEIGHT - 1,
                    UiMotion.scaleAlpha(chip.fill(), alpha));
        }
        ctx.text(font, tier, x + 4, y + 2, UiMotion.scaleAlpha(chip.ink(), alpha), false);
    }

    private void loadOwnTiers() {
        Arrays.fill(ownTiers, null);
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        String name = GameProfileCompat.getName(client.player.getGameProfile());
        if (name == null || name.isBlank()) return;
        RankService ranks = RankService.getInstance();
        Map<String, String> current = ranks.getAllKitTiersForName(name);
        Map<String, String> retired = ranks.getAllRetiredKitTiersForName(name);
        Map<String, String> peaks = ranks.getPeakKitTiersForName(name);
        for (int i = 0; i < ownTiers.length; i++) {
            TierDisplayResolver.TierDisplay own = TierDisplayResolver.resolve(
                    KitWheelModel.KITS.get(i), current, retired, peaks, ConfigManager.isShowPeakInNametag());
            if (own != null) ownTiers[i] = own.tier();
        }
    }

    private static String label(String kit) {
        return KitWheelModel.ALL.equals(kit) ? I18n.get("tt.kit.all") : kit;
    }
}
