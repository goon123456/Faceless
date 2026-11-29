package com.faceless.world;

import com.faceless.block.MarkBlock;
import com.faceless.block.MarkDesign;
import com.faceless.block.WallDecalBlock;
import com.faceless.block.WardCharmBlock;
import com.faceless.haunt.Torment;
import com.faceless.registry.ModBlocks;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * What he leaves when your wards turn him away (see Wards), so you know he tried: your charm hanging upside down (it
 * does nothing until you set it right), gouges in the wall by your door, his mark on a tree just outside where the
 * wards reach. Only ever where nobody's looking, and only ever into empty air.
 */
public final class WardSigns {
    private static final Map<ResourceKey<Level>, Long> LAST = new ConcurrentHashMap<>();

    private WardSigns() {}

    /**
     * He was turned away from {@code who} by the ward at {@code ward}. When he came to kill ({@code hard}) he always
     * leaves something; for less, now and then.
     */
    public static void leave(ServerLevel level, BlockPos who, BlockPos ward, boolean hard) {
        RandomSource r = level.getRandom();
        long now = level.getGameTime();
        if (!hard && (now - LAST.getOrDefault(level.dimension(), -100000L) < 2400 || r.nextInt(3) != 0)) return;
        int first = r.nextInt(3);
        for (int i = 0; i < 3; i++) {
            boolean left = switch ((first + i) % 3) {
                case 0 -> turnCharm(level, ward);
                case 1 -> claw(level, who, r);
                default -> mark(level, who, r);
            };
            if (left) {
                LAST.put(level.dimension(), now);
                return;
            }
        }
    }

    /** The charm, upside down on its nail. */
    private static boolean turnCharm(ServerLevel level, BlockPos ward) {
        BlockState state = level.getBlockState(ward);
        if (!state.is(ModBlocks.WARD_CHARM.get()) || state.getValue(WardCharmBlock.FLIPPED) || seen(level, ward)) return false;
        level.setBlock(ward, state.setValue(WardCharmBlock.FLIPPED, true), 3);
        return true;
    }

    /** Gouges in the wall beside a door (outside it, if there's an outside); or in any outside wall close by. */
    private static boolean claw(ServerLevel level, BlockPos who, RandomSource r) {
        for (int pass = 0; pass < 2; pass++) {
            for (BlockPos p : BlockPos.withinManhattan(who, 10, 4, 10)) {
                if (!level.isLoaded(p)) continue;
                BlockState s = level.getBlockState(p);
                if (pass == 0) {
                    if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos wall = p.relative(side).above(r.nextInt(2));
                        if (scratch(level, wall, true) || scratch(level, wall, false)) return true;
                    }
                } else if (p.distManhattan(who) > 3 && r.nextInt(4) == 0 && s.isSolidRender(level, p) && scratch(level, p.immutable(), true)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Gouges on one face of {@code wall}: into empty air, on something solid, unseen ({@code outside}: under the sky). */
    private static boolean scratch(ServerLevel level, BlockPos wall, boolean outside) {
        if (!level.getBlockState(wall).isSolidRender(level, wall)) return false;
        for (Direction face : Direction.Plane.HORIZONTAL) {
            BlockPos at = wall.relative(face);
            if (!level.getBlockState(at).isAir() || !WallDecalBlock.canHang(level, at, face)) continue;
            if (outside != level.canSeeSky(at) || seen(level, at)) continue;
            level.setBlock(at, ModBlocks.CLAW_MARKS.get().defaultBlockState().setValue(WallDecalBlock.FACING, face), 3);
            level.playSound(null, at, SoundEvents.AXE_STRIP, SoundSource.HOSTILE, 0.8f, 0.6f);
            return true;
        }
        return false;
    }

    /** His mark on a tree (or a wall) just outside where the wards reach. */
    private static boolean mark(ServerLevel level, BlockPos who, RandomSource r) {
        for (int attempt = 0; attempt < 120; attempt++) {
            BlockPos p = who.offset(r.nextInt(49) - 24, r.nextInt(7) - 2, r.nextInt(49) - 24);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            if (attempt < 80 ? !s.is(net.minecraft.tags.BlockTags.LOGS) : !s.isSolidRender(level, p)) continue;
            Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(r);
            BlockPos at = p.relative(face);
            if (!level.getBlockState(at).isAir() || !WallDecalBlock.canHang(level, at, face) || Wards.covers(level, at) || seen(level, at)) continue;
            level.setBlock(at, MarkBlock.of(ModBlocks.HIS_MARK.get(), face, MarkDesign.random(r)), 3);
            return true;
        }
        return false;
    }

    /** Is anyone looking that way (or standing right there)? */
    private static boolean seen(ServerLevel level, BlockPos at) {
        Vec3 c = Vec3.atCenterOf(at);
        for (ServerPlayer p : level.players()) {
            double d = p.distanceToSqr(c);
            if (p.isSpectator() || d > 48 * 48) continue;
            if (d < 2.5 * 2.5 || Torment.isInView(p, c)) return true;
        }
        return false;
    }
}
