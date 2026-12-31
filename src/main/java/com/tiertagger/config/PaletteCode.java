package com.tiertagger.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class PaletteCode {
    public static final String PREFIX = "STT1:";
    public static final List<String> CANONICAL_KEYS = List.of(
            "HT1", "HT2", "HT3", "HT4", "HT5",
            "LT1", "LT2", "LT3", "LT4", "LT5",
            "SEPARATOR_STATIC", "PEAK_INDICATOR"
    );

    private static final Map<String, String> FALLBACK_DEFAULTS = Map.ofEntries(
            Map.entry("HT1", "#990000"),
            Map.entry("HT2", "#FF0000"),
            Map.entry("HT3", "#FF9900"),
            Map.entry("HT4", "#FFCC00"),
            Map.entry("HT5", "#FFFF00"),
            Map.entry("LT1", "#990000"),
            Map.entry("LT2", "#FF0000"),
            Map.entry("LT3", "#FF9900"),
            Map.entry("LT4", "#FFCC00"),
            Map.entry("LT5", "#FFFF00"),
            Map.entry("SEPARATOR_STATIC", "#555555"),
            Map.entry("PEAK_INDICATOR", "#AAAAAA")
    );

    private PaletteCode() {
    }

    public static String defaultFor(String key) {
        return FALLBACK_DEFAULTS.get(key);
    }

    public static String encode(Map<String, String> colors) {
        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < CANONICAL_KEYS.size(); i++) {
            String key = CANONICAL_KEYS.get(i);
            String raw = colors != null ? colors.get(key) : null;
            String normalized = normalizeHex(raw);
            if (normalized == null) {
                normalized = FALLBACK_DEFAULTS.get(key);
            }
            if (i > 0) {
                sb.append('-');
            }
            sb.append(normalized.substring(1));
        }
        return sb.toString();
    }

    public static Optional<Map<String, String>> decode(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = stripWrappingDelimiters(raw.trim());
        if (trimmed.length() < PREFIX.length()
                || !trimmed.substring(0, PREFIX.length()).equalsIgnoreCase(PREFIX)) {
            return Optional.empty();
        }
        String body = trimmed.substring(PREFIX.length());
        StringBuilder hexDigits = new StringBuilder(72);
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c == '-' || c == '#' || c == '_' || Character.isWhitespace(c)) {
                continue;
            }
            if (!isHexDigit(c)) {
                return Optional.empty();
            }
            hexDigits.append(Character.toUpperCase(c));
        }
        if (hexDigits.length() != CANONICAL_KEYS.size() * 6) {
            return Optional.empty();
        }

        Map<String, String> decoded = new LinkedHashMap<>();
        for (int i = 0; i < CANONICAL_KEYS.size(); i++) {
            int start = i * 6;
            decoded.put(CANONICAL_KEYS.get(i), "#" + hexDigits.substring(start, start + 6));
        }
        return Optional.of(decoded);
    }

    private static String stripWrappingDelimiters(String text) {
        String cur = text;
        while (cur.length() >= 2) {
            char first = cur.charAt(0);
            char last = cur.charAt(cur.length() - 1);
            if ((first == '`' && last == '`')
                    || (first == '"' && last == '"')
                    || (first == '\'' && last == '\'')) {
                cur = cur.substring(1, cur.length() - 1).trim();
            } else {
                break;
            }
        }
        return cur;
    }

    private static String normalizeHex(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() != 6) {
            return null;
        }
        for (int i = 0; i < 6; i++) {
            if (!isHexDigit(s.charAt(i))) {
                return null;
            }
        }
        return "#" + s.toUpperCase(Locale.ROOT);
    }

    private static boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
    }
}
