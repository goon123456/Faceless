package com.faceless.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Something that leaves a body doesn't also go up in a puff of white smoke a second after it dies (the game's way of
 * showing it's gone: here it isn't gone, it's lying there). See client/DeathClient.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityPoofMixin {
    @Inject(method = "makePoofParticles()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void faceless$noSmoke(CallbackInfo ci) {
        if (com.faceless.client.DeathClient.leavesBody((LivingEntity) (Object) this)) ci.cancel();
    }
}
