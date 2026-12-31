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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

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
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player != null) client.player.sendMessage(Text.translatable("tt.message.save_failed"), false);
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

    public void render(DrawContext ctx) {
        if (!open) return;
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        openProgress = Math.min(1f, openProgress + dt / OPEN_SECONDS);
        float eased = UiMotion.easeOutCubic(openProgress);

        int outer = Math.clamp((Math.min(ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight()) - 40) / 2, 84, 131);
        int inner = Math.round(outer * 0.49f);
        int cx = ctx.getScaledWindowWidth() / 2;
        int cy = ctx.getScaledWindowHeight() / 2;
        textures.resize(outer, inner);
        if (laidOutRadius != outer) layOutSlices(font, inner, outer);

        var pose = ctx.getMatrices();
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

    private void layOutSlices(TextRenderer font, int inner, int outer) {
        for (int i = 0; i < spots.length; i++) {
            spots[i] = KitWheelLayout.place(i, inner, outer, iconSize(outer), font.getWidth(label(KitWheelModel.KITS.get(i))),
                    hasChip(i, outer) ? TierChip.width(font, ownTiers[i]) : 0);
        }
        laidOutRadius = outer;
    }

    private void renderSlices(DrawContext ctx, TextRenderer font, int cx, int cy, int outer, float alpha) {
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
            int width = font.getWidth(label);
            ctx.drawText(font, label, x - width / 2, y + icon + KitWheelLayout.LABEL_TOP, ink, false);
            if (i == savedSlice) {
                ctx.fill(x - width / 2, y + icon + 12, x - width / 2 + width - 1, y + icon + 13,
                        UiMotion.scaleAlpha(KitPalette.TEXT, alpha));
            }
            if (hasChip(i, outer)) {
                TierChip.draw(ctx, font, ownTiers[i], x - TierChip.width(font, ownTiers[i]) / 2, y + icon + KitWheelLayout.CHIP_TOP, alpha);
            }
        }
    }

    private void renderHub(DrawContext ctx, TextRenderer font, int cx, int cy, int radius, float alpha) {
        boolean aiming = aimedSlice != KitWheelModel.NONE;
        int slice = aiming ? aimedSlice : savedSlice;
        String kit = KitWheelModel.KITS.get(slice);
        int ink = UiMotion.scaleAlpha(KitPalette.TEXT, alpha);
        int icon = radius >= 50 ? 28 : 18;
        int y = cy - (icon + 32) / 2;
        KitIcons.draw(ctx, kit, cx - icon / 2, y, icon, ink);
        ctx.drawText(font, label(kit), cx - font.getWidth(label(kit)) / 2, y + icon + 5, ink, false);
        int footY = y + icon + 18;

        if (ConfigManager.isDisabled()) {
            centredLines(ctx, font, I18n.translate("tt.wheel.disabled"), cx, footY, radius,
                    UiMotion.scaleAlpha(HudTheme.WARNING, alpha));
        } else if (!aiming) {
            centredLines(ctx, font, I18n.translate("tt.wheel.hint"), cx, footY, radius,
                    UiMotion.scaleAlpha(KitPalette.TEXT_MUTED, alpha));
        } else if (ownTiers[slice] == null) {
            centredLines(ctx, font, I18n.translate("tt.wheel.no_tier"), cx, footY, radius,
                    UiMotion.scaleAlpha(KitPalette.TEXT_MUTED, alpha));
        } else {
            TierChip.draw(ctx, font, ownTiers[slice], cx - TierChip.width(font, ownTiers[slice]) / 2, footY - 1, alpha);
        }
    }

    private static void centredLines(DrawContext ctx, TextRenderer font, String text, int cx, int y, int radius, int argb) {
        List<OrderedText> lines = font.wrapLines(Text.literal(text), Math.round(radius * 1.6f));
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.drawText(font, lines.get(i), cx - font.getWidth(lines.get(i)) / 2, y + i * 10, argb, false);
        }
    }

    private void loadOwnTiers() {
        Arrays.fill(ownTiers, null);
        MinecraftClient client = MinecraftClient.getInstance();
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
        return KitWheelModel.ALL.equals(kit) ? I18n.translate("tt.kit.all") : kit;
    }
}
