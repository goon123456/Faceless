package com.faceless.client;

import com.faceless.block.PuddleBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Puddles under grass and flowers. The plant is never touched: the server only says where water is lying (see
 * world/Puddles) and it's drawn here, flat on the ground in the plant's own space, with the same picture as a real one.
 */
public final class WetGround {
    private WetGround() {}

    private static final net.minecraft.core.Direction[] SIDES = {net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST,
            net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST};
    private static List<BlockPos> spots = List.of();
    private static java.util.Set<BlockPos> set = java.util.Set.of();

    public static void set(List<BlockPos> now) {
        spots = List.copyOf(now);
        set = new java.util.HashSet<>(spots);
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || spots.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = new PoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (BlockPos at : spots) {
            if (at.distToCenterSqr(cam) > 64 * 64 || !mc.level.isLoaded(at)) continue;
            int mask = 0;
            for (int i = 0; i < 4; i++) {
                BlockPos side = at.relative(SIDES[i]);
                if (set.contains(side) || mc.level.getBlockState(side).getBlock() instanceof PuddleBlock) mask |= 1 << i;
            }
            BlockState puddle = PuddleBlock.at(mc.level, at).setValue(PuddleBlock.MASK, mask);
            ps.pushPose();
            ps.translate(at.getX() - cam.x, at.getY() - cam.y, at.getZ() - cam.z);
            mc.getBlockRenderer().renderSingleBlock(puddle, ps, buffers, LevelRenderer.getLightColor(mc.level, at), OverlayTexture.NO_OVERLAY);
            ps.popPose();
        }
        buffers.endBatch();
    }

    /** The rain dancing on them. */
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            if (mc.level == null) set(List.of());
            return;
        }
        if (spots.isEmpty() || !mc.level.isRaining()) return;
        var r = mc.level.random;
        for (int i = 0; i < Math.min(12, 1 + spots.size() / 4); i++) {
            BlockPos at = spots.get(r.nextInt(spots.size()));
            if (!mc.level.isRainingAt(at.above())) continue;
            if (r.nextInt(3) == 0) mc.level.addParticle(ParticleTypes.SPLASH, at.getX() + r.nextDouble(), at.getY() + 0.08, at.getZ() + r.nextDouble(), 0, 0.02, 0);
            mc.level.addParticle(com.faceless.registry.ModParticles.RIPPLE.get(), at.getX() + 0.2 + r.nextDouble() * 0.6, at.getY() + 0.02, at.getZ() + 0.2 + r.nextDouble() * 0.6, 0, 0, 0);
        }
    }
}
