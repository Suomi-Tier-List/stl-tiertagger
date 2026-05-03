package com.tiertagger.util;

import java.lang.reflect.Method;

public final class ReflectionUtils {
    private ReflectionUtils() {}

    public static Object invoke(Object target, String methodName) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public static String invokeString(Object target, String methodName) {
        Object v = invoke(target, methodName);
        return (v instanceof String s) ? s : null;
    }
}
