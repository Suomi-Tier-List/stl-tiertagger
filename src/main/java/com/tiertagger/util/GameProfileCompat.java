package com.tiertagger.util;

import java.lang.reflect.Method;
import java.util.UUID;

public final class GameProfileCompat {
    private GameProfileCompat() {}

    public static String getName(Object gameProfile) {
        if (gameProfile == null) return null;

        String n = invokeString(gameProfile, "name");
        if (n != null && !n.isBlank()) return n;

        n = invokeString(gameProfile, "getName");
        if (n != null && !n.isBlank()) return n;

        return null;
    }

    public static UUID getUuid(Object gameProfile) {
        if (gameProfile == null) return null;
        Object v = invoke(gameProfile, "id");
        if (v instanceof UUID u) return u;
        v = invoke(gameProfile, "getId");
        if (v instanceof UUID u) return u;
        return null;
    }

    private static Object invoke(Object target, String methodName) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static String invokeString(Object target, String methodName) {
        Object v = invoke(target, methodName);
        return (v instanceof String s) ? s : null;
    }
}
