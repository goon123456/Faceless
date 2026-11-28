package com.faceless.haunt;

import com.faceless.block.MissingPosterBlockEntity;
import com.faceless.block.WallDecalBlock;
import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * When someone goes missing (killed, erased or taken by him, or dragged into his forest), posters
 * with their name turn up on trees and walls: around their own home, around everyone else's, and
 * around the world spawn. Only ever placed into empty air, and never where anyone is looking.
 */
public final class Posters {
    private Posters() {}

    /** Posters per place. */
    public static final int PER_PLACE = 2;

    public static int postMissing(ServerPlayer missing) {
        MinecraftServer server = missing.getServer();
        ServerLevel overworld = server.overworld();
        List<BlockPos> places = new ArrayList<>();
        places.add(PageManager.home(missing));
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other == missing) continue;
            BlockPos bed = other.getRespawnPosition();
            if (bed != null && other.getRespawnDimension() == Level.OVERWORLD) places.add(bed);
        }
        places.add(overworld.getSharedSpawnPos());
        int placed = 0;
        for (BlockPos place : places) placed += postAround(overworld, place, missing.getGameProfile(), PER_PLACE);
        return placed;
    }

    /** Posters with just a name (no face in the photo). */
    public static int postAround(ServerLevel level, BlockPos center, String name, int count) {
        return postAround(level, center, new com.mojang.authlib.GameProfile(net.minecraft.Util.NIL_UUID, name), count);
    }

    /** Up to {@code count} posters on trees or walls 3-14 blocks from {@code center}, spread apart. */
    public static int postAround(ServerLevel level, BlockPos center, com.mojang.authlib.GameProfile who, int count) {
        RandomSource r = level.getRandom();
        List<BlockPos[]> spots = new ArrayList<>(); // {where the poster goes, the facing as a fake pos}
        for (BlockPos wall : BlockPos.betweenClosed(center.offset(-14, -2, -14), center.offset(14, 4, 14))) {
            if (wall.distSqr(center) < 9 || !level.isLoaded(wall)) continue;
            var state = level.getBlockState(wall);
            if (!state.is(BlockTags.LOGS) && !state.is(BlockTags.PLANKS) && !state.isSolidRender(level, wall)) continue;
            for (Direction face : Direction.Plane.HORIZONTAL) {
                BlockPos at = wall.relative(face);
                if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
                        && WallDecalBlock.canHang(level, at, face)) {
                    spots.add(new BlockPos[] {at.immutable(), new BlockPos(face.get3DDataValue(), 0, 0)});
                }
            }
        }
        java.util.Collections.shuffle(spots, new java.util.Random(r.nextLong()));
        List<BlockPos> used = new ArrayList<>();
        int placed = 0;
        for (BlockPos[] spot : spots) {
            if (placed >= count) break;
            BlockPos at = spot[0];
            if (used.stream().anyMatch(u -> u.distSqr(at) < 16) || seenByAnyone(level, at)) continue;
            Direction face = Direction.from3DDataValue(spot[1].getX());
            level.setBlock(at, ModBlocks.MISSING_POSTER.get().defaultBlockState().setValue(WallDecalBlock.FACING, face), 3);
            if (level.getBlockEntity(at) instanceof MissingPosterBlockEntity poster) {
                if (who.getId().equals(net.minecraft.Util.NIL_UUID)) poster.setName(who.getName());
                else poster.setMissing(who);
            }
            used.add(at);
            placed++;
        }
        return placed;
    }

    private static boolean seenByAnyone(ServerLevel level, BlockPos pos) {
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().distSqr(pos) < 48 * 48 && Torment.isInView(p, Vec3.atCenterOf(pos))) return true;
        }
        return false;
    }
}
