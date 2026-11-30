package com.tiertagger.util;

import java.lang.reflect.Method;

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
