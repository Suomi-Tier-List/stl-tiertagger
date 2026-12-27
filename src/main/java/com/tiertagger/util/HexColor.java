package com.tiertagger.util;

import java.util.Locale;
import org.jetbrains.annotations.Nullable;

public final class HexColor {
    private HexColor() {}

    /** Accepts RRGGBB or RGB with an optional leading '#', and returns #RRGGBB or null. */
    public static @Nullable String normalize(@Nullable String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 3) {
            char r = s.charAt(0), g = s.charAt(1), b = s.charAt(2);
            s = "" + r + r + g + g + b + b;
        }
        if (s.length() != 6) return null;
        for (int i = 0; i < 6; i++) {
            char c = Character.toLowerCase(s.charAt(i));
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return null;
        }
        return "#" + s.toUpperCase(Locale.ROOT);
    }

    /** Black or white, whichever reads better on top of the given colour. */
    public static int inkOn(int rgb) {
        double luminance = 0.2126 * channel(rgb >> 16) + 0.7152 * channel(rgb >> 8) + 0.0722 * channel(rgb);
        return luminance > 0.179 ? 0xFF000000 : 0xFFFFFFFF;
    }

    private static double channel(int value) {
        double c = (value & 0xFF) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
