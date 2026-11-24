package com.tiertagger.util;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Single source of truth for canonical PvP kit metadata and icon font glyphs. */
public enum KitType {
    SWORD(TierUtils.KIT_SWORD, '\uE706'),
    AXE(TierUtils.KIT_AXE, '\uE701'),
    NETHPOT(TierUtils.KIT_NETHPOT, '\uE703'),
    UHC(TierUtils.KIT_UHC, '\uE707'),
    DIAPOT(TierUtils.KIT_DIAPOT, '\uE704'),
    CRYSTAL(TierUtils.KIT_CRYSTAL, '\uE708'),
    SMP(TierUtils.KIT_SMP, '\uE705'),
    MACE(TierUtils.KIT_MACE, '\uE702'),
    SPEAR(TierUtils.KIT_SPEAR, '\uE709');

    private static final List<String> CANONICAL_NAMES = Arrays.stream(values())
            .map(KitType::canonicalName)
            .toList();

    private final String canonicalName;
    private final char glyph;

    KitType(String canonicalName, char glyph) {
        this.canonicalName = canonicalName;
        this.glyph = glyph;
    }

    public String canonicalName() {
        return canonicalName;
    }

    public char glyph() {
        return glyph;
    }

    public String glyphString() {
        return String.valueOf(glyph);
    }

    public static List<String> canonicalNames() {
        return CANONICAL_NAMES;
    }

    public static KitType fromCanonical(String kit) {
        if (kit == null || kit.isBlank()) return null;
        for (KitType type : values()) {
            if (type.canonicalName.equalsIgnoreCase(kit.trim())) {
                return type;
            }
        }
        String lower = kit.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("beast") || lower.contains("sword")) return SWORD;
        if (lower.contains("axe")) return AXE;
        if (lower.contains("neth")) return NETHPOT;
        if (lower.contains("dia") && lower.contains("pot")) return DIAPOT;
        if (lower.contains("uhc")) return UHC;
        if (lower.contains("crystal")) return CRYSTAL;
        if (lower.contains("smp")) return SMP;
        if (lower.contains("mace")) return MACE;
        if (lower.contains("spear")) return SPEAR;
        return null;
    }

    public static String iconForKit(String kit) {
        KitType type = fromCanonical(kit);
        return type == null ? null : type.glyphString();
    }

    public static char glyphForKit(String kit) {
        KitType type = fromCanonical(kit);
        return type == null ? SWORD.glyph : type.glyph;
    }
}
