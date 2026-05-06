package com.tiertagger.render;

import com.mojang.blaze3d.platform.NativeImage;

public final class NativeImageCompat {
    private NativeImageCompat() {
    }

    public static void setPixel(NativeImage image, int x, int y, int color) {
        image.setColorArgb(x, y, color);
    }
}
