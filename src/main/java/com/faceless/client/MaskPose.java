package com.faceless.client;

import com.faceless.item.MaskItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * Putting the mask on, as everyone else sees it: both hands bring it up to the face.
 *
 * A new arm pose (added to the game's list of arm poses by META-INF/enumextensions.json). Keep this
 * class tiny: it is loaded while that list is being built.
 */
public final class MaskPose {
    private MaskPose() {}

    public static final EnumProxy<HumanoidModel.ArmPose> PUT_ON_MASK =
            new EnumProxy<>(HumanoidModel.ArmPose.class, true, (IArmPoseTransformer) MaskPose::pose);

    /** 0..1: how far through putting the mask on this entity is. */
    public static float progress(LivingEntity entity) {
        if (!entity.isUsingItem() || !(entity.getUseItem().getItem() instanceof MaskItem)) return 0f;
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        return Mth.clamp((entity.getTicksUsingItem() + partial) / MaskItem.PUT_ON_TICKS, 0f, 1f);
    }

    static float ease(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Both arms, whichever hand holds it: up from the sides, in toward the face. */
    private static void pose(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float p = progress(entity);
        float lift = ease(p / 0.55f);                 // the arms come up...
        float close = ease((p - 0.25f) / 0.6f);       // ...and in, until the hands meet at the face
        float atFace = Mth.clamp(model.head.xRot, -0.9f, 0.9f) - 1.72f;
        model.rightArm.xRot = Mth.lerp(lift, model.rightArm.xRot, atFace);
        model.leftArm.xRot = Mth.lerp(lift, model.leftArm.xRot, atFace);
        model.rightArm.yRot = model.head.yRot * lift - 0.62f * close;
        model.leftArm.yRot = model.head.yRot * lift + 0.62f * close;
        model.rightArm.zRot = Mth.lerp(lift, model.rightArm.zRot, 0f);
        model.leftArm.zRot = Mth.lerp(lift, model.leftArm.zRot, 0f);
    }
}
