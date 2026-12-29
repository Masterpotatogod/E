package com.splitscreen.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.splitscreen.Controller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.20.1 asks the keyboard directly whether Shift is held, so the controller has to answer here. */
@Mixin(InputConstants.class)
public abstract class InputConstantsMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void splitscreen$shift(long window, int key, CallbackInfoReturnable<Boolean> cir) {
        if (Controller.fakeShift && (key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT)) {
            cir.setReturnValue(true);
        }
    }
}
