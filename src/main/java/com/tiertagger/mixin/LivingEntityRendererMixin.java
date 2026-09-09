package com.tiertagger.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tiertagger.config.ConfigManager;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @ModifyExpressionValue(
            method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;getCameraEntity()Lnet/minecraft/world/entity/Entity;"
            )
    )
    private Entity tiertagger$allowOwnNametag(Entity cameraEntity) {
        ConfigManager.ConfigData config = ConfigManager.get();
        if (ConfigManager.isDisabled()
                || !ConfigManager.isShowWorldNametags()
                || Boolean.FALSE.equals(config.showSelf)) {
            return cameraEntity;
        }

        // Preserve vanilla checks and bypass only `entity != cameraEntity` for the local player.
        return null;
    }
}

