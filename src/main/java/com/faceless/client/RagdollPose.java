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
    /** Straight down, in the model's own terms, for an animal's legs to hang along (or null: as they are). */
    @Nullable private static double[] droop;
    /** Parts turned for the one being drawn, and how they were (put back after: the model is shared with the living). */
    private static final java.util.Map<ModelPart, float[]> TOUCHED = new java.util.IdentityHashMap<>();
    /** Each model class's legs and head, found by name. */
    private static final java.util.Map<Class<?>, java.lang.reflect.Field[]> PART_FIELDS = new java.util.HashMap<>();
    private static final String[] LEG_NAMES = {"right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg", "right_leg", "left_leg",
            "right_middle_hind_leg", "left_middle_hind_leg", "right_middle_front_leg", "left_middle_front_leg"};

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
        drawing(puppet, how, null);
    }

    /** As above; {@code down}: an animal's legs hang straight down (its head drooping), with this as down in its model's terms. */
    public static void drawing(@Nullable LivingEntity puppet, @Nullable Limbs how, @Nullable double[] down) {
        drawing = puppet;
        limbs = how;
        droop = down;
        if (puppet == null) {
            for (ModelPart part : HIDDEN) part.visible = true;
            HIDDEN.clear();
            TOUCHED.forEach((part, was) -> {
                part.x = was[0];
                part.y = was[1];
                part.z = was[2];
                part.xRot = was[3];
                part.yRot = was[4];
                part.zRot = was[5];
            });
            TOUCHED.clear();
        }
    }

    /** From the renderer, right after it animated {@code entity}'s model. */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model) {
        if (entity instanceof net.minecraft.world.entity.player.Player p && model instanceof HumanoidModel<?> h) holdCarried(p, h);
        if (entity != drawing) return;
        if (limbs != null) apply(model, limbs);
        if (droop != null) hangLimp(model, droop);
    }

    /** An animal hanging (on a hook) or carried: its legs hang straight down, limp, and its head droops toward the ground. */
    private static void hangLimp(EntityModel<?> model, double[] down) {
        float[] leg = Ragdoll.limb(down);
        double hx = down[0] * 0.65, hy = 0.35 + down[1] * 0.65, hz = down[2] * 0.65;
        double l = Math.sqrt(hx * hx + hy * hy + hz * hz);
        float[] head = Ragdoll.limb(new double[] {hx / l, hy / l, hz / l});
        java.util.List<ModelPart> legs = new java.util.ArrayList<>();
        ModelPart h = null;
        if (model instanceof HierarchicalModel<?> hm) {
            ModelPart root = hm.root();
            for (ModelPart in : new ModelPart[] {root, child(root, "body")}) {
                if (in == null) continue;
                for (String name : LEG_NAMES) {
                    ModelPart part = child(in, name);
                    if (part != null) legs.add(part);
                }
            }
            h = child(root, "head");
        } else {
            for (java.lang.reflect.Field field : PART_FIELDS.computeIfAbsent(model.getClass(), RagdollPose::partFields)) {
                try {
                    ModelPart part = (ModelPart) field.get(model);
                    if (part == null) continue;
                    if (field.getName().equals("head")) h = part;
                    else legs.add(part);
                } catch (ReflectiveOperationException ignored) {
                    // (that one stays as it is)
                }
            }
        }
        for (ModelPart part : legs) turn(part, leg);
        if (h != null) turn(h, head);
    }

    /** A model's leg fields and its head, by name (a baby's extra legs left out). */
    private static java.lang.reflect.Field[] partFields(Class<?> type) {
        java.util.List<java.lang.reflect.Field> out = new java.util.ArrayList<>();
        for (Class<?> c = type; c != null && EntityModel.class.isAssignableFrom(c); c = c.getSuperclass()) {
            for (java.lang.reflect.Field field : c.getDeclaredFields()) {
                if (field.getType() != ModelPart.class || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                String n = field.getName().toLowerCase(java.util.Locale.ROOT);
                if (!(n.equals("head") || (n.contains("leg") && !n.contains("baby")))) continue;
                try {
                    field.setAccessible(true);
                    out.add(field);
                } catch (RuntimeException ignored) {
                    // can't reach it: that part stays as it is
                }
            }
        }
        return out.toArray(new java.lang.reflect.Field[0]);
    }

    /** Turns {@code part} ({xRot, zRot}), remembering how it was. */
    private static void turn(ModelPart part, float[] rot) {
        TOUCHED.computeIfAbsent(part, p -> new float[] {p.x, p.y, p.z, p.xRot, p.yRot, p.zRot});
        part.xRot = rot[0];
        part.yRot = 0;
        part.zRot = rot[1];
    }

    /**
     * Someone carrying a body holds it there: an arm round the legs of a person over their right shoulder, or both
     * hands up holding an animal's legs where it lies across their shoulders.
     */
    private static void holdCarried(net.minecraft.world.entity.player.Player player, HumanoidModel<?> h) {
        com.faceless.entity.CorpseEntity body = com.faceless.death.Carrying.clientCarried(player);
        if (body == null) return;
        if (body.shape() == Ragdoll.Shape.BOX) {
            // both hands up in front, holding its legs
            h.rightArm.xRot = -1.45f;
            h.rightArm.yRot = 0.15f;
            h.rightArm.zRot = -0.2f;
            h.leftArm.xRot = -1.45f;
            h.leftArm.yRot = -0.15f;
            h.leftArm.zRot = 0.2f;
        } else {
            h.rightArm.xRot = -1.25f + h.rightArm.xRot * 0.1f;
            h.rightArm.yRot = -0.2f;
            h.rightArm.zRot = 0.08f;
        }
        if (h instanceof PlayerModel<?> pm) {
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
        }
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
        if (drawing != null) TOUCHED.computeIfAbsent(part, q -> new float[] {q.x, q.y, q.z, q.xRot, q.yRot, q.zRot});
        PartPose p = part.getInitialPose();
        part.x = p.x;
        part.y = p.y;
        part.z = p.z;
        part.xRot = rot == null ? 0 : rot[0];
        part.yRot = 0;
        part.zRot = rot == null ? 0 : rot[1];
    }
}
