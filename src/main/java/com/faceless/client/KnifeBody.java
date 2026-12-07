package com.faceless.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

/**
 * Someone with the knife, as everyone else sees them: players, and anything else shaped like a person that has one
 * (his people do).
 *
 * At rest they stand ready: the knife low and forward, the arm tucked in against the body, that shoulder a little
 * ahead, breathing. A stab coils first (shoulders turned away, the arm drawn back, weight on the back leg), then the
 * shoulders come round, the arm drives in after them and the head follows, the body leaning into it; it's held there,
 * shaking, and pulled out past where it started. A slash is a diagonal cut, the shoulders turning one way to wind it
 * up and the other to carry it through; down from outside one time, up from across the body the next. All of it on the
 * swing's own clock (see {@link KnifeView}), so it's the same swing your own hand shows you in first person.
 *
 * Taking it out, the hand starts back at the hip and comes forward into that stance (a little too far, and settles);
 * putting it away, it goes back there and lets go.
 *
 * In a backstab none of this is on: the scene poses the two of them itself.
 */
public final class KnifeBody {
    private KnifeBody() {}

    // how the knife arm's held at rest: forward (and low), turned in toward the middle, tucked in against the side
    private static final float HOLD_X = -0.55f, HOLD_IN = 0.25f, HOLD_OUT = -0.04f;
    /** The knife shoulder a little ahead of the other. */
    private static final float HOLD_TWIST = 0.07f;
    /** Feet a little apart, front and back (the knife side's behind). */
    private static final float HOLD_LEG = 0.05f;

    /** Called for every living thing that's drawn, right after its model's been animated (see mixin/LivingEntityRendererMixin). */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
        if (!(model instanceof HumanoidModel<?> m) || entity instanceof ArmorStand) return;
        KnifeView.Holder h = KnifeView.holder(entity);
        if (h == null) return;
        // (not a body's stand-in, which lies as its ragdoll lies; those are never in the world themselves)
        if (entity.level().getEntity(entity.getId()) != entity) return;
        float age = entity.tickCount + partial;
        // how much of this is on: it comes in over a few ticks when the knife's taken out, and goes the same way
        float on = h.ready(age);
        // taking it out, putting it away: the hand's at the hip, where it's kept (see below)
        float tuck = entity.isAlive() && !entity.isUsingItem() && !ImpalePose.on(entity) ? h.tucked(age) : 0f;
        if (on <= 0f) {
            if (tuck > 0f) tuck(m, h.arm == HumanoidArm.RIGHT, tuck);
            return;
        }

        boolean right = h.arm == HumanoidArm.RIGHT;
        ModelPart arm = right ? m.rightArm : m.leftArm, off = right ? m.leftArm : m.rightArm;
        ModelPart leg = right ? m.rightLeg : m.leftLeg, offLeg = right ? m.leftLeg : m.rightLeg;
        float in = right ? -1f : 1f; // (which way is "toward the middle" for this arm)
        float[] k = KnifeView.body(h, age);

        // walking: the knife arm swings a little with their stride (less than an empty one would), and their legs
        // are left to get on with it
        float speed = 0f, stride = 0f;
        if (!m.riding && entity.isAlive()) {
            speed = Math.min(entity.walkAnimation.speed(partial), 1f);
            stride = Mth.cos(entity.walkAnimation.position(partial) * (entity.isBaby() ? 3f : 1f) * 0.6662f + (right ? Mth.PI : 0f)) * speed;
        }
        float planted = m.riding ? 0f : 1f - 0.8f * speed;
        // never still: breathing, and a slow wandering of the blade
        int id = entity.getId();
        float breath = Mth.sin(age * 0.085f + id * 1.7f), sway = Ease.noise(age * 0.04f, id), shift = Ease.noise(age * 0.027f, id + 50);

        // The game's own sword swing, if it got in (anything but a player: nobody asked us how they hold it): out
        // of the shoulders and the other arm. The knife arm we pose outright.
        float theirs = m.body.yRot;
        HumanoidArm swinging = entity.swingingArm == InteractionHand.OFF_HAND ? entity.getMainArm().getOpposite() : entity.getMainArm();
        if (m.attackTime > 0f && swinging == h.arm && (m instanceof PlayerModel || m.getClass() == HumanoidModel.class)) {
            off.yRot -= on * theirs;
            if (off == m.leftArm) off.xRot -= on * theirs;
            theirs *= 1f - on;
        }

        // the shoulders: turned, leaning (the hips kept over the feet, as the game does for sneaking), sunk
        float twist = on * in * (HOLD_TWIST + k[KnifeView.TWIST_BODY] + 0.012f * sway);
        float turned = theirs + twist;
        float lean = on * (k[KnifeView.LEAN] + 0.012f * breath);
        float sink = on * k[KnifeView.SINK];
        m.body.yRot = turned;
        m.body.xRot += lean;
        m.body.y += sink;
        m.head.y += sink;
        m.rightArm.y += sink;
        m.leftArm.y += sink;
        m.rightLeg.z += lean * 8f;
        m.leftLeg.z += lean * 8f;
        m.rightArm.z = Mth.sin(turned) * 5f;
        m.rightArm.x = -Mth.cos(turned) * 5f;
        m.leftArm.z = -Mth.sin(turned) * 5f;
        m.leftArm.x = Mth.cos(turned) * 5f;
        // (a thrust comes from the shoulder: it goes forward with the blade)
        float reach = on * k[KnifeView.REACH];
        arm.z -= reach * Mth.cos(turned);

        // the knife arm
        float x = HOLD_X + 0.3f * stride + (m.crouching ? 0.3f : 0f) - (m.riding ? 0.3f : 0f) + 0.03f * breath + k[KnifeView.ARM_X];
        float y = in * (HOLD_IN + 0.03f * sway + k[KnifeView.ARM_IN]) + turned;
        float z = -in * (HOLD_OUT + 0.02f * shift + 0.012f * breath + k[KnifeView.ARM_OUT]);
        arm.xRot = Mth.lerp(on, arm.xRot, x);
        arm.yRot = Mth.lerp(on, arm.yRot, y);
        arm.zRot = Mth.lerp(on, arm.zRot, z);

        // the other arm goes with the shoulders, and balances the knife
        off.xRot += on * k[KnifeView.OFF_X];
        off.yRot += twist;
        off.zRot += on * in * k[KnifeView.OFF_OUT];

        // the head: it keeps looking where they look, and goes in a little with the blow
        m.head.xRot += on * k[KnifeView.HEAD_X];
        m.head.yRot += on * in * k[KnifeView.HEAD_TURN];

        // the legs (when they aren't busy walking)
        leg.xRot += on * planted * (HOLD_LEG + k[KnifeView.LEG]);
        offLeg.xRot += on * planted * (-HOLD_LEG + k[KnifeView.OFF_LEG]);

        if (tuck > 0f) tuck(m, right, tuck);

        // (the game has already laid a player's hat, jacket, sleeves and trousers over the parts as they were)
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    /**
     * The knife hand back at the hip, behind them, {@code much} of the way: where the knife's drawn from and put away
     * to. They glance down at it.
     */
    private static void tuck(HumanoidModel<?> m, boolean right, float much) {
        ModelPart arm = right ? m.rightArm : m.leftArm;
        float in = right ? -1f : 1f;
        arm.xRot = Mth.lerp(much, arm.xRot, 0.62f);
        arm.yRot = Mth.lerp(much, arm.yRot, in * 0.3f);
        arm.zRot = Mth.lerp(much, arm.zRot, -in * 0.2f);
        m.head.xRot += 0.14f * much;
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
        }
    }
}
