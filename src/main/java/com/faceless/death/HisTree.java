package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import com.faceless.haunt.PageManager;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * His tree: where he puts the ones who fought him, near where they used to sleep. A branch reaches out of a trunk a
 * little above head height (only ever into empty air), and their body hangs folded over it.
 */
public final class HisTree {
    private HisTree() {}

    /** Puts {@code player}'s body on his tree near their home. The body, or null if there was nowhere to put it. */
    @Nullable
    public static CorpseEntity putOn(ServerPlayer player) {
        ServerLevel level = player.getServer().overworld();
        BlockPos home = PageManager.home(player);
        RandomSource r = player.getRandom();
        BlockPos branch = findBranch(level, home, r);
        if (branch == null) return null;
        CorpseEntity body = Corpses.bodyOf(player);
        body.setLie(CorpseEntity.Lie.IMPALED);
        body.setPreserved(true);
        body.setAnchor(branch);
        body.moveTo(branch.getX() + 0.5, branch.getY() - 1.0, branch.getZ() + 0.5, r.nextFloat() * 360f, 0f);
        level.addFreshEntity(body);
        return body;
    }

    /**
     * A spot where a branch can reach out of a tree trunk into the air, near {@code home} (made into a branch). No tree
     * near enough: a bare trunk of his own, standing in open ground.
     */
    @Nullable
    private static BlockPos findBranch(ServerLevel level, BlockPos home, RandomSource r) {
        BlockPos best = null;
        Direction bestSide = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -28; dx <= 28; dx++) for (int dz = -28; dz <= 28; dz++) {
            for (int y = home.getY() - 4; y <= home.getY() + 10; y++) {
                p.set(home.getX() + dx, y, home.getZ() + dz);
                if (!level.isLoaded(p) || !level.getBlockState(p).is(BlockTags.LOGS)) continue;
                // a trunk (more trunk, or the ground, just under it), two to four blocks up from the ground
                if (!level.getBlockState(p.below()).is(BlockTags.LOGS) && !level.getBlockState(p.below()).is(BlockTags.DIRT)) continue;
                int height = 0;
                while (height < 6 && level.getBlockState(p.below(height + 1)).is(BlockTags.LOGS)) height++;
                if (height < 2 || height > 4) continue;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos b = p.relative(d);
                    if (!level.getBlockState(b).isAir() || !level.getBlockState(b.below()).isAir() || !level.getBlockState(b.below(2)).isAir()) continue;
                    double dist = Math.sqrt(dx * dx + dz * dz) + r.nextDouble() * 4;
                    if (dist < 5 || dist >= bestDist) continue;
                    bestDist = dist;
                    best = b.immutable();
                    bestSide = d;
                }
            }
        }
        if (best == null) {
            best = bareTrunk(level, home, r);
            if (best == null) return null;
            return best;
        }
        level.setBlockAndUpdate(best, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, bestSide.getAxis()));
        return best;
    }

    /** A dead trunk of his own, out in the open near {@code home}, with one branch: only into empty air. */
    @Nullable
    private static BlockPos bareTrunk(ServerLevel level, BlockPos home, RandomSource r) {
        for (int attempt = 0; attempt < 60; attempt++) {
            double a = r.nextDouble() * Math.PI * 2, d = 8 + r.nextDouble() * 14;
            int x = home.getX() + (int) Math.round(Math.cos(a) * d), z = home.getZ() + (int) Math.round(Math.sin(a) * d);
            if (!level.isLoaded(new BlockPos(x, home.getY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos base = new BlockPos(x, y, z);
            if (!level.getBlockState(base.below()).isSolid()) continue;
            Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(r);
            BlockPos branch = base.above(3).relative(side);
            if (!com.faceless.haunt.Him.isOpenAir(level, base, base.above(5)) || !com.faceless.haunt.Him.isOpenAir(level, branch.below(2), branch)) continue;
            for (int h = 0; h < 6; h++) level.setBlockAndUpdate(base.above(h), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState());
            level.setBlockAndUpdate(branch, Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, side.getAxis()));
            return branch;
        }
        return null;
    }
}
