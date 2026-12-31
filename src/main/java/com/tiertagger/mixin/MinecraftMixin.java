package com.tiertagger.mixin;

import com.tiertagger.wheel.KitWheelOverlay;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the kit wheel is open the player can keep moving, but does not attack, use or pick anything. */
@Mixin(MinecraftClient.class)
public abstract class MinecraftMixin {
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void tiertagger$blockAttack(CallbackInfoReturnable<Boolean> cir) {
        if (KitWheelOverlay.getInstance().isOpen()) cir.setReturnValue(false);
    }

    @ModifyVariable(method = "handleBlockBreaking", at = @At("HEAD"), argsOnly = true)
    private boolean tiertagger$stopMining(boolean attacking) {
        return attacking && !KitWheelOverlay.getInstance().isOpen();
    }

    @Inject(method = {"doItemUse", "doItemPick"}, at = @At("HEAD"), cancellable = true)
    private void tiertagger$blockUse(CallbackInfo ci) {
        if (KitWheelOverlay.getInstance().isOpen()) ci.cancel();
    }
}
