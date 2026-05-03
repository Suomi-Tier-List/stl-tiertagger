package com.tiertagger.util;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;

import java.lang.reflect.Constructor;

public final class KeyBindingCompat {
    private KeyBindingCompat() {
    }

    public static KeyBinding createKeyBinding(String translationKey, InputUtil.Type type, int code) {
        return createKeyBinding(translationKey, type, code, "key.categories.misc");
    }

    public static KeyBinding createKeyBinding(String translationKey, InputUtil.Type type, int code, String category) {
        RuntimeException lastFailure = null;

        for (Constructor<?> constructor : KeyBinding.class.getConstructors()) {
            Class<?>[] params = constructor.getParameterTypes();
            try {
                // Modern Minecraft: (String translationKey, InputUtil.Type, int code, String category)
                if (params.length == 4
                        && params[0] == String.class
                        && params[1] == InputUtil.Type.class
                        && params[2] == int.class
                        && params[3] == String.class) {
                    return (KeyBinding) constructor.newInstance(translationKey, type, code, category);
                }

                if (params.length == 5
                        && params[0] == String.class
                        && params[1] == InputUtil.Type.class
                        && params[2] == int.class
                        && params[3] == KeyBinding.Category.class
                        && params[4] == int.class) {
                    return (KeyBinding) constructor.newInstance(translationKey, type, code, KeyBinding.Category.MISC, 0);
                }

                if (params.length == 4
                        && params[0] == String.class
                        && params[1] == InputUtil.Type.class
                        && params[2] == int.class
                        && params[3] == KeyBinding.Category.class) {
                    return (KeyBinding) constructor.newInstance(translationKey, type, code, KeyBinding.Category.MISC);
                }

                if (type == InputUtil.Type.KEYSYM
                        && params.length == 3
                        && params[0] == String.class
                        && params[1] == int.class
                        && params[2] == KeyBinding.Category.class) {
                    return (KeyBinding) constructor.newInstance(translationKey, code, KeyBinding.Category.MISC);
                }
            } catch (ReflectiveOperationException ex) {
                lastFailure = new RuntimeException("Unable to construct KeyBinding for this Minecraft version", ex);
            }
        }

        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new RuntimeException("Unable to construct KeyBinding for this Minecraft version");
    }
}
