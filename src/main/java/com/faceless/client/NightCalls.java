package com.faceless.client;

import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The woods at night: an owl somewhere up in the trees now and then, and once in a long while wolves howling far off.
 * When he's near, all of it stops (see MothParticle.him), and it doesn't start again until he's gone.
 */
public final class NightCalls {
    private NightCalls() {}

    private static final RandomSource RAND = RandomSource.create();
    private static int nextOwl = 400, nextHowl = 2400;

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.isPaused()) return;
        if (nextOwl > 0) nextOwl--;
        if (nextHowl > 0) nextHowl--;
        long time = level.getDayTime() % 24000L;
        if (time < 13000L || time > 23000L || MothParticle.him != null || !level.dimensionType().hasSkyLight()) return;
        BlockPos at = p.blockPosition();
        boolean wooded = level.getBiome(at).is(BiomeTags.IS_FOREST) || level.getBiome(at).is(BiomeTags.IS_TAIGA)
                || ForestClient.inForest() || level.getBiome(at).is(com.faceless.world.Woods.BIOME) || level.getBiome(at).is(com.faceless.world.Woods.FROZEN);
        if (nextOwl == 0) {
            nextOwl = 20 * (25 + RAND.nextInt(70));
            if (wooded && !level.isRaining()) owl(level, p);
        }
        if (nextHowl == 0) {
            nextHowl = 20 * (180 + RAND.nextInt(240));
            boolean cold = level.getBiome(at).value().coldEnoughToSnow(at);
            if ((wooded || cold) && RAND.nextInt(cold ? 1 : 2) == 0) {
                // far off, some way round: the sound comes from forty-odd blocks out, at the edge of hearing
                double a = RAND.nextDouble() * Math.PI * 2;
                level.playLocalSound(p.getX() + Math.cos(a) * 44, p.getY() + 6, p.getZ() + Math.sin(a) * 44, ModSounds.HOWL.get(),
                        SoundSource.AMBIENT, 2.2f, 0.92f + RAND.nextFloat() * 0.12f, false);
            }
        }
    }

    /** Up in a tree somewhere near: the crown of one fifteen to thirty-five blocks off, if there is one. */
    private static void owl(ClientLevel level, LocalPlayer p) {
        for (int i = 0; i < 12; i++) {
            double a = RAND.nextDouble() * Math.PI * 2, far = 15 + RAND.nextInt(20);
            int x = (int) Math.floor(p.getX() + Math.cos(a) * far), z = (int) Math.floor(p.getZ() + Math.sin(a) * far);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            if (!level.getBlockState(new BlockPos(x, top, z)).is(BlockTags.LEAVES) && !level.getBlockState(new BlockPos(x, top, z)).is(BlockTags.LOGS)) continue;
            level.playLocalSound(x + 0.5, top, z + 0.5, ModSounds.OWL.get(), SoundSource.AMBIENT, 1.6f, 0.95f + RAND.nextFloat() * 0.1f, false);
            return;
        }
    }
}
