package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.wheel.KitWheelOverlay;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseHandlerMixin {
    @Shadow private double cursorDeltaX;
    @Shadow private double cursorDeltaY;

    // Runs every frame, so letting go of the key is noticed before the mouse can drift to another slice.
    @Inject(method = "tick", at = @At("HEAD"))
    private void tiertagger$pollMenuKey(CallbackInfo ci) {
        TierTaggerClient.pollMenuKey();
    }

    @Inject(method = "updateMouse", at = @At("HEAD"), cancellable = true)
    private void tiertagger$aimKitWheel(double movementTime, CallbackInfo ci) {
        KitWheelOverlay wheel = KitWheelOverlay.getInstance();
        if (!wheel.isOpen()) return;
        wheel.moveBy(cursorDeltaX, cursorDeltaY);
        ci.cancel();
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void tiertagger$keepHotbarSlot(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (KitWheelOverlay.getInstance().isOpen()) ci.cancel();
    }
}
