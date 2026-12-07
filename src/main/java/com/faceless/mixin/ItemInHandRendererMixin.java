package com.faceless.mixin;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The game drops whatever you were holding out of sight in an eighth of a second when you change to something else,
 * and brings the next thing up as fast. The knife takes longer than that to put away and to draw (see
 * client/KnifeView): long enough to see it done. Nothing else is touched.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Shadow
    private ItemStack mainHandItem;

    @Redirect(method = "tick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;clamp(FFF)F", ordinal = 2), require = 0)
    private float faceless$knifeTakesLonger(float toGo, float min, float max) {
        float rate = com.faceless.client.KnifeView.handRate(this.mainHandItem, toGo, max);
        return Mth.clamp(toGo, -rate, rate);
    }
}
