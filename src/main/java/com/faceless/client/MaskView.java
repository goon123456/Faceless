package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.item.MaskItem;
import com.faceless.network.MaskOffPayload;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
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
        else if (putting > 0f) progress = Math.max(progress, 0.55f * putting * putting);
        else progress = Math.max(0f, progress - 0.16f);
    }

    /** 0..1: how far through putting the mask on (holding right-click). */
    static float puttingOn(LocalPlayer player, float partialTick) {
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof MaskItem)) return 0f;
        float used = player.getTicksUsingItem() + partialTick;
        return Mth.clamp(used / MaskItem.PUT_ON_TICKS, 0f, 1f);
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) return;
        float p = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), prevProgress, progress);
        if (p <= 0.001f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        // Ease in: it settles onto your face.
        float eased = 1f - (1f - p) * (1f - p);
        int y = Math.round((1f - eased) * h);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(VIEW, 0, y, w, h, 0f, 0f, 512, 256, 512, 256);
        if (y > 0) g.fill(0, y + h, w, h + y, 0xFF000000);
    }

    /** Sneak + right-click with an empty hand while wearing it: take it off. */
    public static void onRightClickEmpty(PlayerInteractEvent.RightClickEmpty event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getEntity().isShiftKeyDown()
                && event.getEntity() instanceof LocalPlayer player && MaskItem.wearing(player)) {
            PacketDistributor.sendToServer(new MaskOffPayload());
        }
    }

    /** In first person, the mask in your hand rises to the middle of your view as you put it on. */
    public static final IClientItemExtensions HAND = new IClientItemExtensions() {
        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                               float partialTick, float equipProcess, float swingProcess) {
            float t = puttingOn(player, partialTick);
            if (t <= 0f) return false;
            float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
            float e = t * t * (3f - 2f * t);
            pose.translate(side * 0.56f * (1f - e), -0.52f + 0.42f * e, -0.72f + 0.42f * e);
            float s = 1f + 0.8f * e;
            pose.scale(s, s, s);
            return true;
        }
    };
}
