package com.faceless.client;

import com.faceless.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What rain does besides fall. Under the trees and along the edges of roofs it drips: big slow drops that gather,
 * hang and let go (client/DripParticle; they splash where they land), all through the rain and
 * for a few minutes after it, while the ground is still wet. And where it lands on real water (a river, a lake, a
 * trough) it leaves spreading rings. Only looked for near you, a few columns a tick; nothing in the world changes.
 */
public final class RainDetail {
    private RainDetail() {}

    private static final RandomSource RAND = RandomSource.create();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
    private static final int[] SIDE_X = {0, 1, 0, -1}, SIDE_Z = {-1, 0, 1, 0};
    /** How wet everything still is, 0..1: full while it rains, running down over the few minutes after. */
    private static float dripping;

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || mc.isPaused()) {
            if (level == null) dripping = 0f;
            return;
        }
        float rain = level.getRainLevel(1f);
        dripping = rain > 0.2f ? Math.min(1f, dripping + 0.004f) : Math.max(0f, dripping - 1f / (20 * 200));
        if (dripping <= 0.01f || mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        int px = mc.player.getBlockX(), py = mc.player.getBlockY(), pz = mc.player.getBlockZ();

        // ---- drips, from leaves and eaves
        int tries = Math.round(10 * dripping * (rain > 0.2f ? 1f : 0.5f));
        for (int i = 0; i < tries; i++) {
            int x = px + RAND.nextInt(25) - 12, z = pz + RAND.nextInt(25) - 12;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (top < py - 2 || top > py + 24) continue;
            // (only where what falls is rain: not in the desert, not where it snows)
            if (level.getBiome(AT.set(x, top, z)).value().getPrecipitationAt(AT) != Biome.Precipitation.RAIN) continue;
            BlockState roof = level.getBlockState(AT.set(x, top - 1, z));
            if (roof.is(BlockTags.LEAVES)) {
                // down through the leaves to the air under them: it comes off the lowest leaf
                int y = top - 1;
                while (y > py - 4 && level.getBlockState(AT.set(x, y, z)).is(BlockTags.LEAVES)) y--;
                if (y < py - 3 || !level.getBlockState(AT.set(x, y, z)).isAir() || !level.getBlockState(AT.set(x, y - 1, z)).isAir()) continue;
                level.addParticle(ModParticles.DRIP.get(), x + 0.15 + RAND.nextDouble() * 0.7, y + 0.95, z + 0.15 + RAND.nextDouble() * 0.7, 0, 0, 0);
            } else if (roof.blocksMotion()) {
                // an edge with a drop beside it (the eave of a roof, the lip of a ledge): it runs to the edge and falls from there
                int k = RAND.nextInt(4);
                int nx = x + SIDE_X[k], nz = z + SIDE_Z[k];
                if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, nx, nz) > top - 3) continue;
                if (!level.getBlockState(AT.set(nx, top - 1, nz)).isAir() || !level.getBlockState(AT.set(nx, top - 2, nz)).isAir()) continue;
                double along = 0.1 + RAND.nextDouble() * 0.8;
                level.addParticle(ModParticles.DRIP.get(), SIDE_X[k] == 0 ? x + along : x + 0.5 + SIDE_X[k] * 0.56, top - 0.98,
                        SIDE_Z[k] == 0 ? z + along : z + 0.5 + SIDE_Z[k] * 0.56, 0, 0, 0);
            }
        }

        // ---- rings where the rain lands on real water
        if (rain <= 0.2f) return;
        int rings = Math.round(36 * rain);
        for (int i = 0; i < rings; i++) {
            int x = px + RAND.nextInt(41) - 20, z = pz + RAND.nextInt(41) - 20;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (Math.abs(top - py) > 16) continue;
            FluidState water = level.getFluidState(AT.set(x, top - 1, z));
            if (!water.is(FluidTags.WATER)) continue;
            float surface = top - 1 + water.getHeight(level, AT);
            if (!level.isRainingAt(AT.set(x, top, z))) continue;
            // (twice the size of the ones on a puddle: open water lets them run)
            level.addParticle(ModParticles.RIPPLE.get(), x + RAND.nextDouble(), surface + 0.012, z + RAND.nextDouble(), 2.2, 0, 0);
        }
    }
}
