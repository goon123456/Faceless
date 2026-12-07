package com.faceless.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.world.entity.LivingEntity;

public final class KnifeBody {
    private KnifeBody() {}

    /** Called for every living thing that's drawn, right after its model's been animated (see mixin/LivingEntityRendererMixin). */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
    }
}
