package com.faceless.haunt;

import net.minecraft.world.level.LightLayer;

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
        return find(player, minDist, maxDist, needTrees, allowInView, requireLos, null, false);
    }

    /**
     * As above, with what he's learned of them (see Tactics): somewhere he'd like to be ({@code prefer}, or null), and
     * whether they keep looking behind them (then he's in front, at the edge of their view, instead).
     */
    @Nullable
    public static Vec3 find(ServerPlayer player, double minDist, double maxDist, boolean needTrees, boolean allowInView,
                            boolean requireLos, @Nullable Vec3 prefer, boolean looksBack) {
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
                    + (looksBack ? (dot > 0.25 && dot <= 0.75 ? 2.5 : 0.0) // (you keep checking behind you: he's in front, at the edge of sight)
                                 : (1.0 - dot) * 1.5)            // prefer behind / beside you
                    + ground(level, player, stand, headVisible != bodyVisible)
                    + rand.nextDouble() * 1.5;
            if (prefer != null) score += 4.0 * Math.max(0, 1 - feet.distanceTo(prefer) / 12.0); // where he's learned to wait
            if (score > bestScore) {
                bestScore = score;
                best = feet;
            }
        }
        return best;
    }

    /**
     * What the ground there is worth to him: peering out from behind a trunk, up on a rise looking down, in a doorway,
     * just past the edge of your light; and out in the open air, with nothing near him, he'd rather not.
     */
    private static double ground(ServerLevel level, ServerPlayer player, BlockPos stand, boolean halfHidden) {
        double v = halfHidden ? 2.0 : 0.0;
        boolean trunk = false, wall = false, door = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int up = 0; up <= 2; up++) {
                BlockState b = level.getBlockState(stand.relative(d).above(up));
                if (b.is(BlockTags.LOGS)) trunk = true;
                if (b.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) door = true;
                if (up == 1 && b.isSolidRender(level, stand.relative(d).above(up))) wall = true;
                BlockState b2 = level.getBlockState(stand.relative(d, 2).above(up));
                if (up == 1 && (b2.is(BlockTags.LOGS) || b2.isSolidRender(level, stand.relative(d, 2).above(up)))) wall = true;
            }
        }
        if (trunk) v += 1.5;
        if (door || level.getBlockState(stand).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) v += 2.0;
        int rise = stand.getY() - player.getBlockY();
        if (rise >= 3 && rise <= 12) v += 1.5;
        // the edge of the light: dark where he stands, lit a few steps toward you
        int here = level.getBrightness(LightLayer.BLOCK, stand.above());
        Vec3 toward = player.position().subtract(Vec3.atCenterOf(stand)).multiply(1, 0, 1);
        if (here <= 4 && toward.lengthSqr() > 9) {
            BlockPos nearer = BlockPos.containing(Vec3.atCenterOf(stand.above()).add(toward.normalize().scale(3)));
            if (level.getBrightness(LightLayer.BLOCK, nearer) >= 8) v += 2.0;
        }
        if (!trunk && !wall && !door && rise < 3 && countLogs(level, stand, 3) == 0) v -= 3.0; // (out in the open)
        return v;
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
