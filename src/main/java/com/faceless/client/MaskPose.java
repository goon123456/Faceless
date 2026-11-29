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

    /**
     * Both arms, whichever hand holds it (while you use an item the game only poses that arm, so this
     * poses the other too): each reaches for its side of the mask as it comes up to the face ({@link MaskLift}).
     */
    private static void pose(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float p = progress(entity);
        MaskLift.poseArm(model, entity, HumanoidArm.RIGHT, p);
        MaskLift.poseArm(model, entity, HumanoidArm.LEFT, p);
    }
}
