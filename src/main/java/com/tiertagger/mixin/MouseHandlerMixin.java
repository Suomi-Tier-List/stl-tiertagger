package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.wheel.KitWheelOverlay;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    // Runs every frame, so letting go of the key is noticed before the mouse can drift to another slice.
    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void tiertagger$pollMenuKey(CallbackInfo ci) {
        TierTaggerClient.pollMenuKey();
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void tiertagger$aimKitWheel(double movementTime, CallbackInfo ci) {
        KitWheelOverlay wheel = KitWheelOverlay.getInstance();
        if (!wheel.isOpen()) return;
        wheel.moveBy(accumulatedDX, accumulatedDY);
        ci.cancel();
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void tiertagger$keepHotbarSlot(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (KitWheelOverlay.getInstance().isOpen()) ci.cancel();
    }
}
