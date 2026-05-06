package com.tiertagger.util;

import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.resources.Identifier;

public final class KeyMappingCompat {
    private KeyMappingCompat() {
    }

    public static KeyMapping createKeyMapping(String translationKey, InputConstants.Type type, int code) {
        return new KeyMapping(translationKey, code,
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("minecraft", "misc")));
    }
}
