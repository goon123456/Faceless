package com.faceless.client;

import com.faceless.death.Ragdoll;
import javax.annotation.Nullable;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.world.entity.LivingEntity;

/**
 * Turns a model's head, arms and legs to lie the way a body's ragdoll lies (see {@link Ragdoll}). A person is posed
 * directly; a mob is drawn by its own renderer (with its armour and what it holds), and this poses it just after the
 * renderer has set up its usual animation (see mixin/LivingEntityRendererMixin), only for the stand-in being drawn.
 */
public final class RagdollPose {
    private RagdollPose() {}

    /** Head, right arm, left arm, right leg, left leg: each {xRot, zRot}. */
    public record Limbs(float[] head, float[] rightArm, float[] leftArm, float[] rightLeg, float[] leftLeg) {}

    @Nullable private static LivingEntity drawing;
    @Nullable private static Limbs limbs;
    /** Parts hidden for the one being drawn (a villager's robe, folded at the hips), shown again after. */
    private static final java.util.List<ModelPart> HIDDEN = new java.util.ArrayList<>();

    /** How a person-shaped body's limbs lie, from its points {@code p} and frame {@code f}. */
    public static Limbs limbs(Ragdoll.Shape shape, double scale, double[][] p, Ragdoll.Frame f) {
        double neck = (shape.neckY - shape.shY) * scale;
        double nx = (p[0][Ragdoll.SH_L] + p[0][Ragdoll.SH_R]) / 2 + f.up()[0] * neck;
        double ny = (p[1][Ragdoll.SH_L] + p[1][Ragdoll.SH_R]) / 2 + f.up()[1] * neck;
        double nz = (p[2][Ragdoll.SH_L] + p[2][Ragdoll.SH_R]) / 2 + f.up()[2] * neck;
        return new Limbs(
                Ragdoll.head(f.toModel(p[0][Ragdoll.HEAD] - nx, p[1][Ragdoll.HEAD] - ny, p[2][Ragdoll.HEAD] - nz)),
                limb(f, p, Ragdoll.SH_R, Ragdoll.HAND_R), limb(f, p, Ragdoll.SH_L, Ragdoll.HAND_L),
                limb(f, p, Ragdoll.HIP_R, Ragdoll.FOOT_R), limb(f, p, Ragdoll.HIP_L, Ragdoll.FOOT_L));
    }

    private static float[] limb(Ragdoll.Frame f, double[][] p, int from, int to) {
        return Ragdoll.limb(f.toModel(p[0][to] - p[0][from], p[1][to] - p[1][from], p[2][to] - p[2][from]));
    }

    /** About to draw {@code puppet} with its renderer: pose it like this (null: done). */
    public static void drawing(@Nullable LivingEntity puppet, @Nullable Limbs how) {
        drawing = puppet;
        limbs = how;
        if (puppet == null) {
            for (ModelPart part : HIDDEN) part.visible = true;
            HIDDEN.clear();
        }
    }

    /** From the renderer, right after it animated {@code entity}'s model. */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model) {
        if (entity != drawing || limbs == null) return;
        apply(model, limbs);
    }

    /** Poses a model's head, arms and legs (whatever of them it has). */
    public static void apply(EntityModel<?> model, Limbs l) {
        if (model instanceof HumanoidModel<?> h) {
            set(h.head, l.head());
            h.hat.copyFrom(h.head);
            set(h.body, null);
            set(h.rightArm, l.rightArm());
            set(h.leftArm, l.leftArm());
            set(h.rightLeg, l.rightLeg());
            set(h.leftLeg, l.leftLeg());
            if (h instanceof PlayerModel<?> pm) {
                pm.jacket.copyFrom(pm.body);
                pm.rightSleeve.copyFrom(pm.rightArm);
                pm.leftSleeve.copyFrom(pm.leftArm);
                pm.rightPants.copyFrom(pm.rightLeg);
                pm.leftPants.copyFrom(pm.leftLeg);
            }
        } else if (model instanceof HierarchicalModel<?> hm) {
            // villagers, illagers, witches: found by name
            ModelPart root = hm.root();
            set(child(root, "head"), l.head());
            set(child(root, "body"), null);
            set(child(root, "right_leg"), l.rightLeg());
            set(child(root, "left_leg"), l.leftLeg());
            // a villager's robe doesn't bend: folded at the hips (over someone's shoulder), it would stick straight out
            ModelPart body = child(root, "body");
            ModelPart robe = body != null ? child(body, "jacket") : null;
            if (robe != null && folded(l.rightLeg()) && drawing != null) {
                robe.visible = false;
                HIDDEN.add(robe);
            }
            ModelPart right = child(root, "right_arm"), left = child(root, "left_arm"), folded = child(root, "arms");
            if (right != null && left != null) {
                // (an illager: its own arms, not folded)
                set(right, l.rightArm());
                set(left, l.leftArm());
                right.visible = true;
                left.visible = true;
                if (folded != null) folded.visible = false;
            }
        }
    }

    /** A leg turned well up from hanging straight down (more than about seventy degrees). */
    private static boolean folded(float[] rot) {
        return Math.cos(rot[0]) * Math.cos(rot[1]) < 0.35;
    }

    @Nullable
    private static ModelPart child(ModelPart root, String name) {
        return root.hasChild(name) ? root.getChild(name) : null;
    }

    /** Back where it's built to be, turned {xRot, zRot} (or not at all). */
    private static void set(@Nullable ModelPart part, @Nullable float[] rot) {
        if (part == null) return;
        PartPose p = part.getInitialPose();
        part.x = p.x;
        part.y = p.y;
        part.z = p.z;
        part.xRot = rot == null ? 0 : rot[0];
        part.yRot = 0;
        part.zRot = rot == null ? 0 : rot[1];
    }
}
