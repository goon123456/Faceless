package com.faceless.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Right after a creature's model is animated, a body's stand-in gets its limbs laid the way its ragdoll lies (see
 * client/RagdollPose); someone on one of his branches, with a knife, or in a backstab is posed for it; and his people
 * are stood their own way (client/ProxyPose); a frightened villager shows it (client/VillagerPose); a player who's hurt,
 * out of breath, coughing or busy with what's in their hands shows that (client/PlayerPose). Everything else is
 * left exactly as it was.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @Shadow
    protected M model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V",
                    shift = At.Shift.AFTER),
            require = 0)
    private void faceless$ragdoll(T entity, float yaw, float partial, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        com.faceless.client.PlayerPose.restore();
        com.faceless.client.ProxyPose.restore();
        com.faceless.client.RagdollPose.afterSetupAnim(entity, this.model);
        com.faceless.client.ImpalePose.afterSetupAnim(entity, this.model, partial);
        com.faceless.client.KnifeBody.afterSetupAnim(entity, this.model, partial);
        com.faceless.client.ProxyPose.afterSetupAnim(entity, this.model, partial);
        com.faceless.client.BackstabPose.afterSetupAnim(entity, this.model, partial);
        com.faceless.client.VillagerPose.afterSetupAnim(entity, this.model, partial);
        com.faceless.client.PlayerPose.afterSetupAnim(entity, this.model, partial);
    }
}
