package com.faceless.haunt;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * He notices how you keep yourself safe, and makes it cost you. Hide indoors every night and one
 * night he's standing in the dark corner of your house. Light everything up and your lights start
 * dying. Never go near the trees and he comes to your door instead. Always look away the moment
 * you see him, and he stops leaving: he steps closer, and you hear him behind you.
 */
public final class Adapt {
    private Adapt() {}

    public enum Strategy { NONE, HIDER, LIGHTER, AVOIDER, LOOKER_AWAY }

    /** Seconds of watching before he decides what your habit is. */
    public static final int ENOUGH = 1200;

    /** Called every second for players in the overworld (also during quiet days: he's watching). */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (player.level().dimension() != Level.OVERWORLD || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        if (!level.isDay()) {
            if (level.canSeeSky(pos.above())) data.nightOutside++;
            else data.nightInside++;
        }
        if (level.getBrightness(LightLayer.BLOCK, pos) >= 11) data.litSeconds++;
        else data.darkSeconds++;
        if (player.tickCount % 100 == 0) {
            if (nearTrees(level, pos)) data.woodsSeconds += 5;
            else data.openSeconds += 5;
        }
        if (data.nextAdaptFade == 0) data.nextAdaptFade = now + HauntData.DAY;
        if (now >= data.nextAdaptFade) {
            data.nextAdaptFade = now + HauntData.DAY;
            data.nightInside = (int) (data.nightInside * 0.8);
            data.nightOutside = (int) (data.nightOutside * 0.8);
            data.litSeconds = (int) (data.litSeconds * 0.8);
            data.darkSeconds = (int) (data.darkSeconds * 0.8);
            data.woodsSeconds = (int) (data.woodsSeconds * 0.8);
            data.openSeconds = (int) (data.openSeconds * 0.8);
            data.lookAways = (int) (data.lookAways * 0.8);
            data.stares = (int) (data.stares * 0.8);
        }
    }

    static boolean nearTrees(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-5, -2, -5), pos.offset(5, 6, 5))) {
            if (level.getBlockState(p).is(BlockTags.LOGS)) return true;
        }
        return false;
    }

    /** Your safe habit, if you have a clear one. */
    public static Strategy strategy(HauntData data) {
        if (data.lookAways >= 4 && data.lookAways > 3 * data.stares) return Strategy.LOOKER_AWAY;
        int night = data.nightInside + data.nightOutside;
        if (night >= ENOUGH && data.nightInside > 0.8 * night) return Strategy.HIDER;
        int light = data.litSeconds + data.darkSeconds;
        if (light >= ENOUGH && data.litSeconds > 0.7 * light) return Strategy.LIGHTER;
        int woods = data.woodsSeconds + data.openSeconds;
        if (woods >= ENOUGH && data.woodsSeconds < 0.1 * woods) return Strategy.AVOIDER;
        return Strategy.NONE;
    }

    /** Whether he's started answering a strategy (from stage 2), and lets you know the first time. */
    public static boolean countering(ServerPlayer player, HauntData data, Strategy s, int stage) {
        if (stage < 2 || strategy(data) != s) return false;
        int bit = 1 << s.ordinal();
        if ((data.countersAnnounced & bit) == 0) {
            data.countersAnnounced |= bit;
            Romance.whisper(player, switch (s) {
                case HIDER -> "walls don't keep me out.";
                case LIGHTER -> "your little lights won't save you.";
                case AVOIDER -> "you stopped coming to the trees. so i came to you.";
                case LOOKER_AWAY -> "you keep looking away. i keep getting closer.";
                default -> "...";
            });
        }
        return true;
    }

    /** A dark corner indoors, near you, out of your sight: somewhere for him to stand inside your house. */
    @Nullable
    public static Vec3 darkCorner(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();
        var r = player.getRandom();
        for (int attempt = 0; attempt < 80; attempt++) {
            BlockPos p = center.offset(r.nextInt(21) - 10, r.nextInt(5) - 2, r.nextInt(21) - 10);
            double d = Math.sqrt(p.distSqr(center));
            if (d < 5 || d > 12) continue;
            if (!level.getBlockState(p.below()).isSolid()) continue;
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.above(2)).isAir()) continue;
            if (level.canSeeSky(p.above(3)) || level.getBrightness(LightLayer.BLOCK, p) > 6) continue;
            Vec3 at = Vec3.atBottomCenterOf(p);
            if (Torment.isInView(player, at.add(0, 1.5, 0))) continue;
            return at;
        }
        return null;
    }
}
