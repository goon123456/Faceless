package com.faceless.client;

import com.faceless.registry.ModDimensions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What sets the other versions of his woods apart, on your side: under the snow it never stops snowing; in the burned
 * woods ash drifts down through the dark, and smoke rises off the embers still glowing in the ground.
 */
public final class ForestVariants {
    private ForestVariants() {}

    private static final RandomSource RAND = RandomSource.create();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer p = mc.player;
        if (level == null || p == null || mc.isPaused()) return;
        if (level.dimension() == ModDimensions.DEAD_FOREST_SNOW) {
            // it snows here, always, and hard
            level.setRainLevel(1f);
            return;
        }
        if (level.dimension() != ModDimensions.DEAD_FOREST_BURNED) return;
        // ash, drifting down all round
        for (int i = 0; i < 6; i++) {
            level.addParticle(ParticleTypes.WHITE_ASH, p.getX() + (RAND.nextDouble() - 0.5) * 24, p.getY() + RAND.nextDouble() * 12,
                    p.getZ() + (RAND.nextDouble() - 0.5) * 24, 0, -0.02, 0);
        }
        // smoke off the embers near you
        for (int i = 0; i < 20; i++) {
            AT.set(p.getBlockX() + RAND.nextInt(33) - 16, 61 + RAND.nextInt(3), p.getBlockZ() + RAND.nextInt(33) - 16);
            if (!level.getBlockState(AT).is(Blocks.MAGMA_BLOCK) || !level.getBlockState(AT.above()).isAir()) continue;
            level.addParticle(RAND.nextInt(3) == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE,
                    AT.getX() + RAND.nextDouble(), AT.getY() + 1.05, AT.getZ() + RAND.nextDouble(), 0, 0.04, 0);
            if (RAND.nextInt(6) == 0) level.addParticle(ParticleTypes.LAVA, AT.getX() + 0.5, AT.getY() + 1, AT.getZ() + 0.5, 0, 0, 0);
        }
    }
}
