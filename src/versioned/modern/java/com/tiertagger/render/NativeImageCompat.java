package com.tiertagger.render;

import net.minecraft.client.texture.NativeImage;

public final class NativeImageCompat {
    private NativeImageCompat() {
    }

    public static void setPixel(NativeImage image, int x, int y, int color) {
        image.setColorArgb(x, y, color);
    }
}
