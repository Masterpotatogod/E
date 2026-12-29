package com.splitscreen.mixin;

import com.splitscreen.Skins;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkinTextureLocation", at = @At("HEAD"), cancellable = true)
    private void splitscreen$skin(CallbackInfoReturnable<ResourceLocation> cir) {
        if (Skins.applies(((AbstractClientPlayer) (Object) this).getGameProfile().getName())) cir.setReturnValue(Skins.ID);
    }

    @Inject(method = "getModelName", at = @At("HEAD"), cancellable = true)
    private void splitscreen$model(CallbackInfoReturnable<String> cir) {
        if (Skins.applies(((AbstractClientPlayer) (Object) this).getGameProfile().getName())) cir.setReturnValue(Skins.model());
    }
}
