package com.faceless.client;

import com.faceless.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Leaves coming down out of the trees near you, now and then (more in a wind, and in a storm), the colour of the tree
 * they came from; and, indoors, motes of dust turning in the light of a lamp or a torch.
 */
public final class Drift {
    private Drift() {}

    private static final RandomSource RAND = RandomSource.create();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused() || mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        var level = mc.level;
        MothParticle.tick(level, p);
        FireflyParticle.tick(level, p);
        // ---- leaves
        double wind = Wind.now(level).strength();
        int tries = (int) (6 + 14 * wind);
        for (int i = 0; i < tries; i++) {
            // a column near you: if the top of it is a tree's crown, a leaf may come loose from under it
            int x = p.getBlockX() + RAND.nextInt(33) - 16, z = p.getBlockZ() + RAND.nextInt(33) - 16;
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (Math.abs(top - p.getBlockY()) > 24) continue;
            AT.set(x, top, z);
            BlockState s = level.getBlockState(AT);
            if (!s.is(BlockTags.LEAVES) || s.is(Blocks.CHERRY_LEAVES) || RAND.nextInt(3) != 0) continue;
            while (AT.getY() > top - 8 && level.getBlockState(AT.below()).is(BlockTags.LEAVES)) AT.move(0, -1, 0);
            if (!level.getBlockState(AT.below()).isAir()) continue;
            s = level.getBlockState(AT);
            int c = s.is(Blocks.SPRUCE_LEAVES) ? 0x619961 : s.is(Blocks.BIRCH_LEAVES) ? 0x80A755 : BiomeColors.getAverageFoliageColor(level, AT);
            // (a little browner than the living leaves: these are the ones letting go)
            float r = ((c >> 16 & 255) / 255f) * 0.85f + 0.1f, g = ((c >> 8 & 255) / 255f) * 0.8f + 0.05f, b = ((c & 255) / 255f) * 0.7f;
            level.addParticle(ModParticles.LEAF.get(), AT.getX() + RAND.nextDouble(), AT.getY() - 0.05, AT.getZ() + RAND.nextDouble(), r, g, b);
        }
        // ---- dust, indoors, in the light
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        if (level.canSeeSky(eye) || p.tickCount % 3 != 0) return;
        for (int i = 0; i < 2; i++) {
            AT.set(eye.getX() + RAND.nextInt(9) - 4, eye.getY() + RAND.nextInt(5) - 2, eye.getZ() + RAND.nextInt(9) - 4);
            if (!level.getBlockState(AT).isAir() || level.getBrightness(LightLayer.BLOCK, AT) < 11 || level.canSeeSky(AT)) continue;
            level.addParticle(ModParticles.DUST.get(), AT.getX() + RAND.nextDouble(), AT.getY() + RAND.nextDouble(), AT.getZ() + RAND.nextDouble(), 0, 0, 0);
        }
    }
}
