package com.faceless.world;

import com.faceless.block.PuddleBlock;
import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModBlocks;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Puddles gather when it rains a lot. Once it's been raining for a minute, water starts to stand on open ground near
 * people: in the low spots, more of them the longer it rains and faster in a thunderstorm. They go on their own once
 * it's dry (see PuddleBlock). Only ever into empty air, on solid ground, where the rain actually falls.
 */
public final class Puddles {
    private Puddles() {}

    /** How long it has to have been raining before any gather (ticks). */
    public static final int AFTER = 20 * 60;
    private static final Map<ResourceKey<Level>, Integer> RAINED = new ConcurrentHashMap<>();

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !FacelessConfig.puddles()) return;
        if (!level.isRaining()) {
            RAINED.remove(level.dimension());
            return;
        }
        int rained = RAINED.merge(level.dimension(), 1, Integer::sum);
        if (rained < AFTER || rained % 10 != 0) return;
        RandomSource r = level.getRandom();
        int tries = level.isThundering() ? 4 : 2;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            for (int i = 0; i < tries; i++) gather(level, player.getBlockX() + r.nextInt(49) - 24, player.getBlockZ() + r.nextInt(49) - 24, r);
        }
    }

    /** Water stands at this column, if it would: open to the rain, on solid ground, in a dip (nothing next to it lower). */
    public static boolean gather(ServerLevel level, int x, int z, RandomSource r) {
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (!level.isLoaded(at) || !level.getBlockState(at).isAir() || !level.isRainingAt(at)) return false;
        if (!level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = at.relative(d);
            // (it would run off that way)
            if (level.getBlockState(side.below()).isAir() || !level.getFluidState(side.below()).isEmpty()) return false;
        }
        level.setBlock(at, ModBlocks.PUDDLE.get().defaultBlockState().setValue(PuddleBlock.SHAPE, r.nextInt(4)), 3);
        return true;
    }
}
