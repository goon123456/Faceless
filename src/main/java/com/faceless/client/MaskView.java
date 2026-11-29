package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.item.MaskItem;
import com.faceless.network.MaskOffPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Wearing the mask, in first person: you look out through its two eye holes.
 * Putting it on, the mask rises from your hand to your face and its inside slides up over your view;
 * taking it off (sneak + right-click with an empty hand), it slides back down and away.
 */
public final class MaskView {
    private MaskView() {}

    private static final ResourceLocation VIEW = Faceless.id("textures/misc/mask_view.png");
    /** 0 = not over your eyes at all, 1 = fully on. */
    private static float progress, prevProgress;

    public static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        prevProgress = progress;
        if (player == null) {
            progress = 0f;
            return;
        }
        boolean wearing = MaskItem.wearing(player);
        float putting = puttingOn(player, 1f);
        if (wearing) progress = Math.min(1f, progress + 0.14f);
        else if (putting > 0f) progress = Math.max(progress, settling(putting));
        else progress = Math.max(0f, progress - 0.16f);
    }

    /** The eye-hole view fades in over the last moments, as the mask settles onto your face. */
    private static float settling(float putting) {
        return Mth.clamp((putting - 0.72f) / 0.2f, 0f, 1f);
    }

    /** 0..1: how far through putting the mask on (holding right-click). */
    static float puttingOn(LocalPlayer player, float partialTick) {
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof MaskItem)) return 0f;
        float used = player.getTicksUsingItem() + partialTick;
        return Mth.clamp(used / MaskItem.PUT_ON_TICKS, 0f, 1f);
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.player.isSpectator()) return;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        float p = Mth.lerp(partial, prevProgress, progress);
        // putting it on: follow the hands exactly, not a tick behind
        if (!MaskItem.wearing(mc.player)) p = Math.max(p, settling(puttingOn(mc.player, partial)));
        if (p <= 0.001f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, p * p * (3f - 2f * p));
        g.blit(VIEW, 0, 0, w, h, 0f, 0f, 512, 256, 512, 256);
        g.setColor(1f, 1f, 1f, 1f);
    }

    /** Sneak + right-click with an empty hand while wearing it: take it off. */
    public static void onRightClickEmpty(PlayerInteractEvent.RightClickEmpty event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getEntity().isShiftKeyDown()
                && event.getEntity() instanceof LocalPlayer player && MaskItem.wearing(player)) {
            PacketDistributor.sendToServer(new MaskOffPayload());
        }
    }

    /**
     * Putting it on, in first person: you lift it and turn it round (its blank face away from you), raise
     * it to your eyes at arm's length (you see its dark inside, the world through its eye holes), then
     * pull it in onto your face until it fills your view. Everyone else sees both your hands bring it up
     * to your face ({@link MaskPose}).
     */
    public static final IClientItemExtensions HAND = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            return entity.isUsingItem() && entity.getUsedItemHand() == hand ? MaskPose.PUT_ON_MASK.getValue() : null;
        }

        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                               float partialTick, float equipProcess, float swingProcess) {
            float p = puttingOn(player, partialTick);
            if (p <= 0f || player.getUseItem() != stack) return false;
            float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
            float lift = MaskPose.ease(p / 0.35f);              // up from your side, turning it round
            float raise = MaskPose.ease((p - 0.3f) / 0.3f);     // to your eyes, at arm's length
            float pull = MaskPose.ease((p - 0.62f) / 0.38f);    // onto your face

            // The held mask's own first-person placement (models/item/mask.json, made by tools/gen_mask_knife.py):
            // the game applies it after this, so it's undone here as the mask comes up.
            Quaternionf display = new Quaternionf().rotationXYZ(-10f * Mth.DEG_TO_RAD, (side > 0 ? 160f : -200f) * Mth.DEG_TO_RAD, 0f);
            Vector3f offset = new Vector3f(side * 1.5f / 16f, 1f / 16f, -2f / 16f);

            // Turned round until its face points straight away from you (its inside toward you).
            Quaternionf turn = new Quaternionf().slerp(new Quaternionf(display).conjugate(), lift);
            float shake = (1f - pull) * lift * 2.2f * Mth.DEG_TO_RAD * Mth.sin((player.tickCount + partialTick) * 0.9f);
            turn.mul(new Quaternionf().rotationZ(shake));

            // Where its middle is: your hand, your chest, your eyes at arm's length, your face. At the end
            // its eye holes sit exactly where the eye holes of the view (MaskView) are, so it looks through.
            Vector3f at = new Vector3f(side * 0.56f, -0.52f, -0.72f).add(offset);
            at.lerp(new Vector3f(side * 0.15f, -0.30f, -0.55f), lift);
            at.lerp(new Vector3f(0f, 0f, -0.45f), raise);
            at.lerp(new Vector3f(0f, 0f, -0.16f), pull);
            float scale = 1f + 0.13f * pull;
            if (p > 0.93f) scale = 0f; // it's on: from here you only see out through its eye holes

            Vector3f shift = turn.transform(new Vector3f(offset).mul(scale));
            pose.translate(at.x - shift.x, at.y - shift.y, at.z - shift.z);
            pose.mulPose(turn);
            pose.scale(scale, scale, scale);
            return true;
        }
    };
}
