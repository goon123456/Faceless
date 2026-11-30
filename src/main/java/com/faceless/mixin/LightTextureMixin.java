package com.faceless.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Each time the game works out how bright everything is, the dark is made dark (see client/Darkness). It's done last,
 * after the game (and anything else that reaches in here: a raised gamma, a "fullbright" mod) has had its say: the
 * finished table is gone over once more, darkened and capped, and sent to the screen again. Whatever was written into
 * it before, what's drawn with is ours.
 */
@Mixin(value = LightTexture.class, priority = 2000)
public abstract class LightTextureMixin {
    @Shadow @Final private NativeImage lightPixels;
    @Shadow @Final private DynamicTexture lightTexture;
    @Shadow private boolean updateLightTexture;
    @Unique private boolean faceless$fresh;

    @Inject(method = "updateLightTexture(F)V", at = @At("HEAD"), require = 0)
    private void faceless$prepare(float partialTicks, CallbackInfo ci) {
        faceless$fresh = this.updateLightTexture; // (it's only worked out afresh when this is set)
        if (faceless$fresh) com.faceless.client.Darkness.prepare();
    }

    @Inject(method = "updateLightTexture(F)V", at = @At("RETURN"), require = 0)
    private void faceless$darken(float partialTicks, CallbackInfo ci) {
        if (!faceless$fresh) return;
        faceless$fresh = false;
        // what the game (and anything else) made of "no light at all", before it's darkened: that's what gets judged
        com.faceless.client.Darkness.measure(this.lightPixels.getPixelRGBA(0, 0));
        if (!com.faceless.client.Darkness.active()) return;
        for (int sky = 0; sky < 16; sky++) {
            for (int block = 0; block < 16; block++) {
                this.lightPixels.setPixelRGBA(block, sky, com.faceless.client.Darkness.adjust(block, sky, this.lightPixels.getPixelRGBA(block, sky)));
            }
        }
        this.lightTexture.upload();
    }
}
