package com.faceless.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;

/**
 * Holding the knife, as everyone else sees it (the stance and the swings: {@link KnifeBody}).
 *
 * A new arm pose (added to the game's list of arm poses by META-INF/enumextensions.json). Keep this
 * class tiny: it is loaded while that list is being built.
 */
public final class KnifePose {
    private KnifePose() {}

    public static final EnumProxy<HumanoidModel.ArmPose> KNIFE =
            new EnumProxy<>(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) KnifePose::pose);

    private static void pose(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        KnifeView.poseArm(model, entity, arm);
    }
}
