package com.tiertagger.mixin;

import com.tiertagger.wheel.KitWheelOverlay;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the kit wheel is open the player can keep moving, but does not attack, use or pick anything. */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void tiertagger$blockAttack(CallbackInfoReturnable<Boolean> cir) {
        if (KitWheelOverlay.getInstance().isOpen()) cir.setReturnValue(false);
    }

    @ModifyVariable(method = "continueAttack", at = @At("HEAD"), argsOnly = true)
    private boolean tiertagger$stopMining(boolean attacking) {
        return attacking && !KitWheelOverlay.getInstance().isOpen();
    }

    @Inject(method = {"startUseItem", "pickBlockOrEntity"}, at = @At("HEAD"), cancellable = true)
    private void tiertagger$blockUse(CallbackInfo ci) {
        if (KitWheelOverlay.getInstance().isOpen()) ci.cancel();
    }
}
