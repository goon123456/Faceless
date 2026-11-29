package com.faceless.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Each time the game works out how bright everything is, the dark is made dark (see client/Darkness). */
@Mixin(LightTexture.class)
public abstract class LightTextureMixin {
    @Inject(method = "updateLightTexture(F)V", at = @At("HEAD"), require = 0)
    private void faceless$prepare(float partialTicks, CallbackInfo ci) {
        com.faceless.client.Darkness.prepare();
    }

    @Redirect(method = "updateLightTexture(F)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"), require = 0)
    private void faceless$darken(NativeImage pixels, int block, int sky, int colour) {
        pixels.setPixelRGBA(block, sky, com.faceless.client.Darkness.adjust(block, sky, colour));
    }
}
