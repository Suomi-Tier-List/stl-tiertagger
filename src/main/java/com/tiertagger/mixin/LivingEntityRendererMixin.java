package com.tiertagger.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tiertagger.config.ConfigManager;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @ModifyExpressionValue(
            method = "hasLabel(Lnet/minecraft/entity/LivingEntity;D)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/MinecraftClient;getCameraEntity()Lnet/minecraft/entity/Entity;"
            )
    )
    private Entity tiertagger$allowOwnNametag(Entity cameraEntity) {
        ConfigManager.ConfigData config = ConfigManager.get();
        if (ConfigManager.isDisabled()
                || !ConfigManager.isShowWorldNametags()
                || Boolean.FALSE.equals(config.showSelf)) {
            return cameraEntity;
        }

        return null;
    }
}

