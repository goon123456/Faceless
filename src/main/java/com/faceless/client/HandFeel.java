package com.faceless.client;

import com.faceless.haunt.PlayerGestures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * The same things {@link PlayerPose} shows everyone else, as you feel them yourself: your hands (and what's in them)
 * and your view.
 *
 * <p>Hurt, your hands hang lower and aren't steady, and your view rolls onto the bad leg at every step; near the end
 * it swims. Out of breath, everything heaves with it, and when you stop your view drops toward your knees until you've
 * got it back. A cough folds you over. A blow knocks your view and your hands.
 *
 * <p>And the things you carry: the flashlight's held low and pointing at the ground until it's switched on, then
 * brought up and out, trailing a little behind where you turn and shaking when you're afraid; the camcorder comes up to
 * your eye before the viewfinder takes over, and down again after; the walkie-talkie's lifted to your mouth to talk,
 * up beside your head to listen, and turned to face you when you work its dial.
 */
public final class HandFeel {
    private HandFeel() {}

    private static boolean done;

    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        done = false;
    }

    /** The first hand drawn each frame: everything that moves both hands at once (it stays on for the other one). */
    public static void onRenderHand(RenderHandEvent event) {
        if (done) return;
        done = true;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        PlayerPose.State s = PlayerPose.state(p);
        if (s == null || !p.isAlive()) return;
        float partial = event.getPartialTick();
        float age = p.tickCount + partial;
        float hurt = s.hurt(partial), winded = s.winded(partial), bent = s.bent(partial);
        float cough = s.coughing(age);
        float fold = PlayerPose.coughFold(cough, s.blood()), jerk = PlayerPose.coughJerk(cough, s.blood());
        float hit = s.sinceHit(age), knock = hit < 13f ? Ease.hump(hit, 0f, 1.6f, 6f) : 0f;
        float fear = Heartbeat.fear();
        float shaky = 0.9f * Ease.smooth(Ease.span(hurt, 0.3f, 1f)) + 0.7f * Ease.smooth(Ease.span(fear, 0.45f, 1f)) + 0.5f * jerk;
        if (hurt <= 0f && winded <= 0.02f && cough < 0f && knock <= 0f && shaky <= 0f) return;

        float pant = Mth.sin(age * 0.34f), slow = Mth.sin(age * 0.13f);
        float x = 0.004f * shaky * Ease.shake(age * 1.6f, 11) + 0.03f * s.flinchSide * knock;
        float y = 0.004f * shaky * Ease.shake(age * 1.8f, 12)
                - 0.045f * hurt + 0.006f * slow * hurt
                + 0.02f * winded * pant * (1f - bent)
                - 0.3f * bent + 0.012f * pant * bent
                - 0.26f * fold - 0.05f * jerk
                - 0.06f * knock;
        float z = 0.012f * winded * Mth.sin(age * 0.34f + 1.2f) + 0.05f * jerk + 0.04f * knock;
        PoseStack ps = event.getPoseStack();
        ps.translate(x, y, z);
        ps.mulPose(Axis.ZP.rotationDegrees(1.6f * hurt * slow + 2.5f * s.flinchSide * knock));
        ps.mulPose(Axis.XP.rotationDegrees(-5f * bent - 4f * fold));
    }

    /** Your view: the same things, in your head and your neck. (Less of it with view bobbing off.) */
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || event.getCamera().getEntity() != p || !p.isAlive() || !mc.options.getCameraType().isFirstPerson()) return;
        PlayerPose.State s = PlayerPose.state(p);
        if (s == null) return;
        float partial = (float) event.getPartialTick();
        float age = p.tickCount + partial;
        float much = mc.options.bobView().get() ? 1f : 0.3f;
        float hurt = s.hurt(partial), winded = s.winded(partial), bent = s.bent(partial);
        float cough = s.coughing(age);
        float fold = PlayerPose.coughFold(cough, s.blood()), jerk = PlayerPose.coughJerk(cough, s.blood());
        float hit = s.sinceHit(age), knock = hit < 13f ? Ease.hump(hit, 0f, 1.6f, 6f) : 0f;
        if (hurt <= 0f && winded <= 0.02f && cough < 0f && knock <= 0f) return;

        float pant = Mth.sin(age * 0.34f);
        // the limp: down onto the bad leg as it takes the weight (the same step the body shows: see PlayerPose)
        float speed = Math.min(p.walkAnimation.speed(partial), 1f);
        float limp = hurt * Math.min(speed * 2.5f, 1f) * (p.onGround() ? 1f : 0f);
        float bad = p.walkAnimation.position(partial) * 0.6662f + (s.side > 0f ? Mth.PI : 0f);
        float drop = limp * (0.5f + 0.5f * Mth.cos(bad - 2.2f));
        float faint = Ease.smooth(Ease.span(hurt, 0.75f, 1f));
        float pitch = 9f * bent + 1.3f * pant * Math.max(bent, 0.4f * winded)
                + 1.1f * drop
                + 13f * fold + 2f * jerk
                - 2.5f * knock
                + 0.7f * faint * Ease.noise(age * 0.03f, 41);
        float roll = -s.side * 1.9f * drop
                + 1.6f * faint * Ease.noise(age * 0.035f, 42)
                + 3.5f * s.flinchSide * knock;
        float yaw = 0.9f * faint * Ease.noise(age * 0.028f, 43);
        event.setPitch(event.getPitch() + much * pitch);
        event.setRoll(event.getRoll() + much * roll);
        event.setYaw(event.getYaw() + much * yaw);
    }

    // ================================================================ the things you carry

    /** Where the game holds anything, and its dip when it's changed for something else. */
    private static void base(PoseStack ps, int side, float equip) {
        ps.translate(side * 0.56f, -0.52f - equip * 0.6f, -0.72f);
    }

    /** The game's own swing of whatever's in the hand. */
    private static void swing(PoseStack ps, int side, float swing) {
        float f = Mth.sin(swing * swing * Mth.PI), f1 = Mth.sin(Mth.sqrt(swing) * Mth.PI);
        ps.mulPose(Axis.YP.rotationDegrees(side * (45f - f * 20f)));
        ps.mulPose(Axis.ZP.rotationDegrees(side * f1 * -20f));
        ps.mulPose(Axis.XP.rotationDegrees(f1 * -80f));
        ps.mulPose(Axis.YP.rotationDegrees(side * -45f));
    }

    public static final IClientItemExtensions FLASHLIGHT = new IClientItemExtensions() {
        @Override
        public boolean applyForgeHandTransform(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partial, float equip, float swing) {
            PlayerPose.State s = PlayerPose.state(player);
            if (s == null) return false;
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            float age = player.tickCount + partial;
            boolean lit = com.faceless.item.FlashlightItem.isLit(stack);
            float up = lit ? s.light(partial) : 0f, down = 1f - up;
            float speed = Math.min(player.walkAnimation.speed(partial), 1f), run = player.isSprinting() ? speed : 0f;
            float fear = Heartbeat.fear(), shaky = 0.6f * Ease.smooth(Ease.span(fear, 0.35f, 1f)) + 0.5f * s.hurt(partial);
            // the thumb on the switch: a press, not a swing
            float press = Mth.sin(Mth.sqrt(swing) * Mth.PI);
            // it trails where you turn (and catches up)
            float lagX = (player.getViewXRot(partial) - Mth.lerp(partial, player.xBobO, player.xBob)) * 0.22f * up;
            float lagY = (player.getViewYRot(partial) - Mth.lerp(partial, player.yBobO, player.yBob)) * 0.22f * up;
            base(ps, side, equip);
            float upX = -0.18f, upY = 0.16f, upZ = -0.08f;
            float dnX = -0.03f, dnY = 0.11f, dnZ = 0.02f;
            ps.translate(side * (upX * up + dnX * down - 0.05f * run * up),
                    upY * up + dnY * down - 0.09f * run * up - 0.025f * press + 0.004f * shaky * Ease.shake(age * 1.7f, 21),
                    upZ * up + dnZ * down + 0.012f * press);
            ps.mulPose(Axis.XP.rotationDegrees(lagX + -5f * down + -8f * up + 10f * run * up
                    + 0.8f * shaky * Ease.shake(age * 1.5f, 22) + 2f * press));
            ps.mulPose(Axis.YP.rotationDegrees(lagY + side * (7f * up + -5f * down) + 0.8f * shaky * Ease.shake(age * 1.4f, 23)));
            ps.mulPose(Axis.ZP.rotationDegrees(side * (-9f * down + 5f * run * up + 3f * press)));
            return true;
        }
    };

    public static final IClientItemExtensions WALKIE = new IClientItemExtensions() {
        @Override
        public boolean applyForgeHandTransform(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partial, float equip, float swing) {
            PlayerPose.State s = PlayerPose.state(player);
            if (s == null) return false;
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            float age = player.tickCount + partial;
            float talk = s.doing(PlayerGestures.RADIO_TALK, age), hear = s.doing(PlayerGestures.RADIO_HEAR, age), look = s.doing(PlayerGestures.RADIO_LOOK, age);
            float busy = Math.max(talk, Math.max(hear, look));
            float nod = 0.006f * Mth.sin(age * 0.5f) * talk; // (it moves as you talk)
            base(ps, side, equip * (1f - busy));
            ps.translate(side * (-0.36f * talk + 0.1f * hear - 0.24f * look), 0.12f * talk + 0.34f * hear + 0.13f * look + nod, 0.2f * talk + 0.3f * hear + 0.1f * look);
            ps.mulPose(Axis.YP.rotationDegrees(side * (38f * talk - 20f * hear + 30f * look)));
            ps.mulPose(Axis.ZP.rotationDegrees(side * (-14f * talk - 34f * hear - 6f * look)));
            ps.mulPose(Axis.XP.rotationDegrees(-10f * talk + 14f * look));
            if (busy < 1f && swing > 0f) swing(ps, side, swing * (1f - busy));
            return true;
        }
    };

    public static final IClientItemExtensions CAMCORDER = new IClientItemExtensions() {
        @Override
        public boolean applyForgeHandTransform(PoseStack ps, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partial, float equip, float swing) {
            PlayerPose.State s = PlayerPose.state(player);
            if (s == null) return false;
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            float cam = s.cam(partial);
            base(ps, side, equip * (1f - cam));
            // up to the eye: across to the middle, up, and right in close
            ps.translate(side * -0.5f * cam, 0.44f * Ease.out(cam), 0.4f * cam * cam);
            ps.mulPose(Axis.ZP.rotationDegrees(side * 6f * Mth.sin(cam * Mth.PI)));
            if (cam <= 0f && swing > 0f) swing(ps, side, swing);
            return true;
        }
    };
}
