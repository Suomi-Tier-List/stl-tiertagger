package com.tiertagger.util;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;

public final class KeyBindingCompat {
    private KeyBindingCompat() {
    }

    public static KeyBinding createKeyBinding(String translationKey, InputUtil.Type type, int code) {
        return new KeyBinding(translationKey, type, code,
                new KeyBinding.Category(Identifier.of("minecraft", "misc")));
    }
}
