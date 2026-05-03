package com.tiertagger.util;

public final class GameProfileCompat {
    private GameProfileCompat() {}

    public static String getName(Object gameProfile) {
        if (gameProfile == null) return null;

        // Newer mappings may expose record component style name()
        String n = ReflectionUtils.invokeString(gameProfile, "name");
        if (n != null && !n.isBlank()) return n;

        // Older mappings (and authlib) typically expose getName()
        n = ReflectionUtils.invokeString(gameProfile, "getName");
        if (n != null && !n.isBlank()) return n;

        return null;
    }
}
