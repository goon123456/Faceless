package com.faceless.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Puddles under grass and flowers. The plant is never touched: the server only says where water is lying (see
 * world/Puddles). The water itself is drawn with all the rest by client/PuddleSurface; here it's only the rain
 * dancing on it.
 */
public final class WetGround {
    private WetGround() {}

    private static List<BlockPos> spots = List.of();

    public static void set(List<BlockPos> now) {
        spots = List.copyOf(now);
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
            if (!PuddleSurface.fine()) mc.level.addParticle(com.faceless.registry.ModParticles.RIPPLE.get(), at.getX() + 0.2 + r.nextDouble() * 0.6, at.getY() + 0.02, at.getZ() + 0.2 + r.nextDouble() * 0.6, 0, 0, 0);
        }
    }
}
