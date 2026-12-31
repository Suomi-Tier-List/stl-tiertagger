package com.tiertagger.wheel;

import com.tiertagger.render.TierDisplayResolver;
import java.util.Map;

/** Colours of suomitierlist.com, so the wheel reads like the site: every kit has its own colour there. */
public final class KitPalette {
    static final int HUB = 0xFF0F131B;
    static final int TEXT = 0xFFFFFFFF;
    static final int TEXT_MUTED = 0xFFA0A9B8;
    static final int ICON_SHADOW = 0x73000000;

    private static final float HOVER_BRIGHTNESS = 1.14f;
    private static final int RETIRED_CHIP = 0xFF12161E;

    private static final Map<String, Integer> KIT_COLORS = Map.of(
            KitWheelModel.ALL, 0xFF80500A,
            "Sword", 0xFF2C52C4,
            "Axe", 0xFF2747B8,
            "NethPot", 0xFF7D35A8,
            "UHC", 0xFF8F141B,
            "DiaPot", 0xFF8A2320,
            "Crystal", 0xFF8D2078,
            "SMP", 0xFF0B655B,
            "Mace", 0xFF594875,
            "Spear", 0xFF5C5259);

    /** Fill, text on that fill, and text for the outlined retired version. */
    private record Label(int fill, int ink, int retiredInk) {}

    private static final Map<String, Label> LABELS = Map.of(
            "HT1", new Label(0xFFE8BA3A, 0xFF241A02, 0xFFF0C955),
            "LT1", new Label(0xFF5F5022, 0xFFF4D880, 0xFFDFBE62),
            "HT2", new Label(0xFFC4D3E7, 0xFF141B26, 0xFFCCD9EA),
            "LT2", new Label(0xFF4A5464, 0xFFE0E7F0, 0xFFB2BCCB),
            "HT3", new Label(0xFFE58B49, 0xFF251003, 0xFFF7A768),
            "LT3", new Label(0xFF613A22, 0xFFF8BC90, 0xFFDC9561),
            "HT4", new Label(0xFF5B5379, 0xFFFFFFFF, 0xFFB5A9D2),
            "LT4", new Label(0xFF35364C, 0xFFCFC5E4, 0xFFA89DC2),
            "HT5", new Label(0xFF40415A, 0xFFDCD5EC, 0xFFA9A3C0),
            "LT5", new Label(0xFF2A2B3B, 0xFFBAB2CD, 0xFF9D96B3));

    record Chip(int border, int fill, int ink) {}

    private KitPalette() {}

    /** Kit colour of the aimed slice, brightened the way the site brightens a hovered tile. */
    static int aimedTile(String kit) {
        int argb = tile(kit);
        return 0xFF000000 | brighten(argb >> 16) << 16 | brighten(argb >> 8) << 8 | brighten(argb);
    }

    static Chip chip(String tier) {
        Label label = LABELS.getOrDefault(TierDisplayResolver.baseTier(tier), LABELS.get("LT5"));
        return isRetired(tier)
                ? new Chip(label.fill(), RETIRED_CHIP, label.retiredInk())
                : new Chip(label.fill(), label.fill(), label.ink());
    }

    /** The colour the site gives the open kit tab and a tier 1 tile in a player profile. */
    public static int tile(String kit) {
        return KIT_COLORS.get(kit);
    }

    private static boolean isRetired(String tier) {
        return tier.startsWith("R");
    }

    private static int brighten(int channel) {
        return Math.min(255, Math.round((channel & 0xFF) * HOVER_BRIGHTNESS));
    }
}
