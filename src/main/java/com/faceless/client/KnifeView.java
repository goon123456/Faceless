package com.faceless.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * How the knife moves. Swings take turns: a slash (up and out, then a fast diagonal cut across), then a
 * stab (drawn back, then thrust at what's in front of you). In first person and as others see you; in a
 * backstab every one is a stab, the other hand on their shoulder.
 */
public final class KnifeView {
    private KnifeView() {}

    // entity id -> {swings counted, last swingTime, was swinging}
    private static final Map<Integer, int[]> SWINGS = new HashMap<>();

    /** Counts this entity's swings (each new swing, including one started before the last finished). */
    private static int swingNumber(LivingEntity e) {
        if (SWINGS.size() > 512) SWINGS.clear();
        int[] s = SWINGS.computeIfAbsent(e.getId(), k -> new int[3]);
        if (e.swinging && (s[2] == 0 || e.swingTime < s[1])) s[0]++;
        s[1] = e.swingTime;
        s[2] = e.swinging ? 1 : 0;
        return s[0];
    }

    static boolean stab(LivingEntity e) {
        return (swingNumber(e) & 1) == 0 || BackstabClient.stabbing(e);
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Stab: -0.35 drawn back .. 1 all the way in .. 0 back where it was. */
    private static float thrust(float p, float windEnd, float hitEnd) {
        if (p < windEnd) return -0.35f * ease(p / windEnd);
        if (p < hitEnd) return Mth.lerp(ease((p - windEnd) / (hitEnd - windEnd)), -0.35f, 1f);
        return 1f - ease((p - hitEnd) / (1f - hitEnd));
    }

    // ================================================================ first person

    public static final IClientItemExtensions HAND = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            return entity.isUsingItem() ? null : KnifePose.KNIFE.getValue();
        }

        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                               float partialTick, float equip, float swing) {
            if (player.isUsingItem()) return false;
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            // Where the game holds things, and its dip after a hit (while the knife is ready again); but
            // not so deep mid-swing that the swing happens below the bottom of the screen.
            float dip = equip * 0.6f * (1f - 0.7f * Mth.sin(Mth.PI * Mth.clamp(swing, 0f, 1f)));
            pose.translate(side * 0.56f, -0.52f - dip, -0.72f);
            if (swing <= 0f) return true;
            if (stab(player)) {
                // drawn back a little, then thrust at the middle of the screen, the point leading
                float t = thrust(swing, 0.15f, 0.4f), in = Math.max(t, 0f), back = Math.max(-t, 0f);
                pose.translate(side * -0.24f * in, 0.18f * in - 0.03f * back, -0.32f * in + 0.10f * back);
                pose.mulPose(Axis.YP.rotationDegrees(side * 18f * in));
                pose.mulPose(Axis.XP.rotationDegrees(-85f * in + 12f * back));
            } else {
                // up and out to the side, then one fast cut across and down, then back
                float s = swing < 0.2f ? -ease(swing / 0.2f)
                        : swing < 0.55f ? Mth.lerp(ease((swing - 0.2f) / 0.35f), -1f, 1f)
                        : 1f - ease((swing - 0.55f) / 0.45f);
                float wind = Math.max(-s, 0f), cut = Math.max(s, 0f);
                float push = swing >= 0.2f && swing < 0.55f ? Mth.sin(Mth.PI * (swing - 0.2f) / 0.35f) : 0f;
                pose.translate(side * (0.06f * wind - 0.30f * cut), 0.10f * wind - 0.06f * cut, 0.02f * wind - 0.12f * cut - 0.10f * push);
                pose.mulPose(Axis.ZP.rotationDegrees(side * (-25f * wind + 55f * cut)));
                pose.mulPose(Axis.XP.rotationDegrees(10f * wind - 35f * cut - 8f * push));
            }
            return true;
        }
    };

    // ================================================================ as others see you

    /** The knife arm (held like anything else), its stabs, and in a backstab the other hand on their shoulder. */
    static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart other = arm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        float in = arm == HumanoidArm.RIGHT ? -1f : 1f; // turning this arm inward, toward the middle
        part.xRot = part.xRot * 0.5f - Mth.PI / 10f;
        part.yRot = 0f;
        boolean backstab = BackstabClient.stabbing(entity);
        if (backstab) {
            other.xRot = -1.38f;
            other.yRot = -in * 0.28f;
            other.zRot = 0f;
        }
        HumanoidArm swingingArm = entity.swingingArm == InteractionHand.OFF_HAND ? entity.getMainArm().getOpposite() : entity.getMainArm();
        if (model.attackTime <= 0f || swingingArm != arm || !stab(entity)) return; // a slash: the game's own swing
        float p = model.attackTime;
        model.attackTime = 0f; // (instead of the game's swing)
        // under-arm: back, then forward and up into what's in front, the shoulder going with it
        float t = thrust(p, 0.2f, 0.45f), fwd = Math.max(t, 0f), back = Math.max(-t, 0f);
        part.xRot += 0.5f * back - (backstab ? 1.0f : 0.85f) * fwd;
        part.yRot += in * 0.15f * fwd;
        float twist = in * 0.28f * fwd;
        model.body.yRot = twist;
        model.rightArm.z = Mth.sin(twist) * 5f;
        model.rightArm.x = -Mth.cos(twist) * 5f;
        model.leftArm.z = -Mth.sin(twist) * 5f;
        model.leftArm.x = Mth.cos(twist) * 5f;
        model.rightArm.yRot += twist;
        model.leftArm.yRot += twist;
    }
}
