package com.faceless.haunt;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Picks where he stands: at the edge of the trees, visible, ideally just outside your view. */
public final class SightingFinder {
    private SightingFinder() {}

    @Nullable
    public static Vec3 find(ServerPlayer player, double minDist, double maxDist, boolean needTrees, boolean allowInView) {
        return find(player, minDist, maxDist, needTrees, allowInView, true);
    }

    /** @param requireLos false lets him stand hidden behind trunks (used by the forest hunter). */
    @Nullable
    public static Vec3 find(ServerPlayer player, double minDist, double maxDist, boolean needTrees, boolean allowInView,
                            boolean requireLos) {
        ServerLevel level = player.serverLevel();
        RandomSource rand = player.getRandom();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();

        Vec3 best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < 64; i++) {
            double angle = rand.nextDouble() * Math.PI * 2.0;
            double dist = minDist + rand.nextDouble() * (maxDist - minDist);
            int x = Mth.floor(player.getX() + Math.cos(angle) * dist);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * dist);

            BlockPos stand = findStandingSpot(level, x, z, player.getBlockY());
            if (stand == null || com.faceless.world.Wards.covers(level, stand)) continue; // (kept out: see Wards)

            Vec3 feet = Vec3.atBottomCenterOf(stand);
            boolean headVisible = hasLineOfSight(level, player, eye, feet.add(0, 2.9, 0));
            boolean bodyVisible = hasLineOfSight(level, player, eye, feet.add(0, 1.6, 0));
            if (requireLos && !headVisible && !bodyVisible) continue;

            int trees = countLogs(level, stand, 3);
            if (needTrees && trees == 0) continue;

            double dot = feet.add(0, 2.0, 0).subtract(eye).normalize().dot(look);
            if (!allowInView && dot > 0.75) continue; // never pop into existence in front of your face

            double score = Math.min(trees, 6)
                    + (headVisible && bodyVisible ? 1.5 : 0.0)  // half-hidden behind a trunk is fine too
                    + (1.0 - dot) * 1.5                          // prefer behind / beside you
                    + rand.nextDouble() * 1.5;
            if (score > bestScore) {
                bestScore = score;
                best = feet;
            }
        }
        return best;
    }

    /** Somewhere he can stand in the column at {@code (x, z)}, near {@code playerY}: the ground, or a ledge. */
    @Nullable
    public static BlockPos standingSpot(ServerLevel level, int x, int z, int playerY) {
        return findStandingSpot(level, x, z, playerY);
    }

    /** Can {@code player} see a point (nothing solid in the way)? */
    public static boolean canSee(ServerPlayer player, Vec3 point) {
        return hasLineOfSight(player.serverLevel(), player, player.getEyePosition(), point);
    }

    @Nullable
    private static BlockPos findStandingSpot(ServerLevel level, int x, int z, int playerY) {
        BlockPos column = new BlockPos(x, playerY, z);
        if (!level.isLoaded(column)) return null;

        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(surface - playerY) <= 14) {
            BlockPos pos = new BlockPos(x, surface, z);
            if (canStand(level, pos)) return pos;
        }
        // Underground or on cliffs: look near the player's height.
        for (int dy = 6; dy >= -6; dy--) {
            BlockPos pos = new BlockPos(x, playerY + dy, z);
            if (canStand(level, pos)) return pos;
        }
        return null;
    }

    private static boolean canStand(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        BlockState ground = level.getBlockState(below);
        if (!ground.isFaceSturdy(level, below, Direction.UP)) return false;
        if (ground.is(BlockTags.LEAVES)) return false;
        if (!level.getFluidState(pos).isEmpty()) return false;
        AABB box = new AABB(pos.getX() + 0.2, pos.getY(), pos.getZ() + 0.2,
                pos.getX() + 0.8, pos.getY() + 3.4, pos.getZ() + 0.8);
        return level.noCollision(box);
    }

    private static int countLogs(ServerLevel level, BlockPos center, int radius) {
        int count = 0;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, 0, -radius), center.offset(radius, 4, radius))) {
            if (level.getBlockState(p).is(BlockTags.LOGS)) count++;
        }
        return count;
    }

    private static boolean hasLineOfSight(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() == HitResult.Type.MISS;
    }
}
