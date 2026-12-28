package com.faceless.client;

import com.faceless.death.Ragdoll;
import javax.annotation.Nullable;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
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

    /**
     * A creature lying where it fell: which way the ground is (straight down, in its model's terms), how far it's gone
     * limp (0 as it dies .. 1), something to tell its legs apart by, and its box (blocks).
     */
    public record Lying(double[] down, float gone, long seed, double w, double h) {}

    @Nullable private static LivingEntity drawing;
    @Nullable private static Limbs limbs;
    /** Parts hidden for the one being drawn (a villager's robe, folded at the hips), shown again after. */
    private static final java.util.List<ModelPart> HIDDEN = new java.util.ArrayList<>();
    /** Straight down, in the model's own terms, for an animal's legs to hang along (or null: as they are). */
    @Nullable private static double[] droop;
    /** A creature lying on the ground, its legs gone limp (or null). */
    @Nullable private static Lying lying;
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
        drawing(puppet, how, down, null);
    }

    /** As above; {@code lies}: a creature lying on the ground, gone limp. */
    public static void drawing(@Nullable LivingEntity puppet, @Nullable Limbs how, @Nullable double[] down, @Nullable Lying lies) {
        drawing = puppet;
        limbs = how;
        droop = down;
        lying = lies;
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
        if (lying != null) layLimp(model, lying);
    }

    /** A spider's eight legs, by name. */
    private static final String[] SPIDER_LEGS = {"right_hind_leg", "left_hind_leg", "right_middle_hind_leg", "left_middle_hind_leg",
            "right_middle_front_leg", "left_middle_front_leg", "right_front_leg", "left_front_leg"};
    /** About how long a creature's leg is (model pixels): how far a leg can fall before its foot's on the ground. */
    private static final double LEG = 11;

    /**
     * A creature lying where it fell, gone limp: a spider (over on its back) with its legs curled up over its belly;
     * anything else with its legs fallen toward the ground as far as they'll go (the ones underneath already on it,
     * the ones on top dropped across them), every leg a little different, and its head lolling to the ground.
     */
    private static void layLimp(EntityModel<?> model, Lying ly) {
        java.util.Random r = new java.util.Random(ly.seed());
        float gone = ly.gone();
        if (model instanceof net.minecraft.client.model.SpiderModel<?> spider) {
            for (String name : SPIDER_LEGS) {
                ModelPart leg = child(spider.root(), name);
                if (leg == null) continue;
                float side = name.startsWith("right") ? -1f : 1f; // (its right legs reach out along -x)
                float z = side * (0.75f + r.nextFloat() * 0.65f);            // up off its belly, splayed, some further over
                float y = leg.yRot * 0.85f + (r.nextFloat() - 0.5f) * 0.45f; // still fanned out the way they grow, each its own way
                pose(leg, leg.xRot, Mth.lerp(gone, leg.yRot, y), Mth.lerp(gone, leg.zRot, z));
            }
            return;
        }
        double[] down = ly.down();
        // how far below its middle the ground is, along `down` (model pixels: y 24 is its feet)
        double wPx = ly.w() * 16, hPx = ly.h() * 16, midY = 24 - hPx / 2;
        double ground = wPx / 2 * Math.abs(down[0]) + hPx / 2 * Math.abs(down[1]) + wPx / 2 * Math.abs(down[2]);
        Parts parts = partsOf(model);
        for (ModelPart leg : parts.legs()) {
            org.joml.Vector3f rest = new org.joml.Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot).transform(new org.joml.Vector3f(0, 1, 0));
            double dot = rest.x * down[0] + rest.y * down[1] + rest.z * down[2];
            // the way it falls (across the leg, toward the ground), and how far it can before its foot's on the ground
            double fx = down[0] - dot * rest.x, fy = down[1] - dot * rest.y, fz = down[2] - dot * rest.z;
            double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
            double hip = ground - (leg.x * down[0] + (leg.y - midY) * down[1] + leg.z * down[2]);
            double fall = fl < 0.05 ? 0 : Math.min(Math.acos(Mth.clamp(dot, -1, 1)), Math.asin(Mth.clamp(hip / LEG, 0, 1)) * 0.9);
            double c = Math.cos(fall), sn = fl < 0.05 ? 0 : Math.sin(fall) / fl;
            float[] rot = Ragdoll.limb(new double[] {rest.x * c + fx * sn, rest.y * c + fy * sn, rest.z * c + fz * sn});
            // and no two legs alike
            float x = rot[0] + (r.nextFloat() - 0.5f) * 0.55f, z = rot[1] + (r.nextFloat() - 0.5f) * 0.35f;
            pose(leg, Mth.lerp(gone, leg.xRot, x), Mth.lerp(gone, leg.yRot, 0f), Mth.lerp(gone, leg.zRot, z));
        }
        ModelPart head = parts.head();
        if (head != null && Math.abs(down[0]) > 0.3) {
            // lying on its side: its head flops over to the ground
            float to = (float) -Math.signum(down[0]) * (0.45f + r.nextFloat() * 0.25f);
            pose(head, Mth.lerp(gone, head.xRot, head.xRot + 0.25f + r.nextFloat() * 0.2f), Mth.lerp(gone, head.yRot, to), head.zRot);
        }
    }

    /** Turns {@code part} to {xRot, yRot, zRot}, remembering how it was. */
    private static void pose(ModelPart part, float xRot, float yRot, float zRot) {
        TOUCHED.computeIfAbsent(part, q -> new float[] {q.x, q.y, q.z, q.xRot, q.yRot, q.zRot});
        part.xRot = xRot;
        part.yRot = yRot;
        part.zRot = zRot;
    }

    /** A creature's legs and head. */
    private record Parts(java.util.List<ModelPart> legs, @Nullable ModelPart head) {}

    /** Its legs and its head: by name (most of the game's creatures), or by its fields' names (the older models). */
    private static Parts partsOf(EntityModel<?> model) {
        return PARTS.computeIfAbsent(model, RagdollPose::findParts);
    }

    /** (Found once for each model.) */
    private static final java.util.Map<EntityModel<?>, Parts> PARTS = new java.util.WeakHashMap<>();

    private static Parts findParts(EntityModel<?> model) {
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
        return new Parts(legs, h);
    }

    /** An animal hanging (on a hook) or carried: its legs hang straight down, limp, and its head droops toward the ground. */
    private static void hangLimp(EntityModel<?> model, double[] down) {
        float[] leg = Ragdoll.limb(down);
        double hx = down[0] * 0.65, hy = 0.35 + down[1] * 0.65, hz = down[2] * 0.65;
        double l = Math.sqrt(hx * hx + hy * hy + hz * hz);
        float[] head = Ragdoll.limb(new double[] {hx / l, hy / l, hz / l});
        Parts parts = partsOf(model);
        for (ModelPart part : parts.legs()) turn(part, leg);
        if (parts.head() != null) turn(parts.head(), head);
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
