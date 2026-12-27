package com.tiertagger.ui;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** A texture drawn in code. The painter runs when the texture is first used and again after a resource reload. */
public final class PaintedTexture extends TextureProvider2d {
    private final Supplier<NativeImage> painter;

    private PaintedTexture(Supplier<NativeImage> painter) {
        this.painter = painter;
    }

    /** Replaces and frees any texture already registered under the same id. */
    public static void register(Identifier id, Supplier<NativeImage> painter) {
        Minecraft.getInstance().getTextureManager().registerProvider(id, new PaintedTexture(painter));
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) {
        return new TextureContents(painter.get(), null);
    }
}
