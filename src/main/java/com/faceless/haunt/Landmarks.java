package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.network.MindPayload;
import com.faceless.network.Net;
import com.faceless.world.WellFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What happens at the old wells and the lookout towers (world/WellFeature, world/LookoutFeature).
 *
 * <p>Look down a well and you hear things come up out of it: a whisper, a knock on stone, a cough, a few notes of a
 * music box. Further on in the haunting, look long enough and something down there looks back up (client/Landmarks).
 *
 * <p>Up in a lookout, once the haunting's begun in earnest: a while after you get up there, he's standing down in the
 * trees some way off, looking up at the cabin. He's there while you watch; look away and he's gone.
 */
public final class Landmarks {
    private Landmarks() {}

    private static final class State {
        long nextWell, nextTower, upSince = -1;
        boolean towerDone;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    public static void forget(UUID player) {
        STATES.remove(player);
    }

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 1 || player.isSpectator() || Dread.resting(data, now)) return;
        State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
        RandomSource r = player.getRandom();
        Level level = player.level();
        if (now >= s.nextWell && player.getXRot() > 40f) {
            BlockPos well = wellBelow(level, player);
            if (well != null) {
                s.nextWell = now + 20 * (25 + r.nextInt(40)) * Math.max(1, FacelessConfig.rarity()) / 2;
                boolean face = stage >= 2 && r.nextInt(3) == 0;
                Net.send(player, new MindPayload(MindPayload.WELL, face ? 1 : 0));
                com.faceless.ai.Events.note(player, "well", face ? "they looked down an old well and something looked back up at them" : "they heard something at the bottom of an old well");
            }
        }
        boolean up = stage >= 2 && inLookout(level, player.blockPosition());
        if (!up) {
            s.upSince = -1;
            s.towerDone = false;
            return;
        }
        if (s.upSince < 0) s.upSince = now;
        if (!s.towerDone && now >= s.nextTower && now - s.upSince >= 20 * (6 + r.nextInt(10))) {
            s.towerDone = true; // (once a climb)
            s.nextTower = now + 20L * 60 * 4 * FacelessConfig.rarity();
            if (r.nextInt(20) == 0 && !com.faceless.world.Wards.covers(player.serverLevel(), player.blockPosition())) {
                Net.send(player, new MindPayload(MindPayload.TOWER, 20 * 14));
                com.faceless.ai.Events.note(player, "lookout", "they climbed an old lookout tower and saw him standing in the trees below, looking up");
            }
        }
    }

    /** The middle of a well they're standing at and looking down into, or null. */
    public static BlockPos wellBelow(Level level, ServerPlayer player) {
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        BlockPos feet = player.blockPosition();
        for (BlockPos c : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            int depth = WellFeature.wellDepth(level, c);
            if (depth < 0) continue;
            Vec3 bottom = Vec3.atCenterOf(c.below(depth)), to = bottom.subtract(eye).normalize();
            if (to.dot(look) > 0.8) return c.immutable();
        }
        return null;
    }

    /** Standing up in a lookout's cabin (or anything like one: a floor of spruce planks high over open air, windows round it). */
    public static boolean inLookout(Level level, BlockPos feet) {
        if (!level.getBlockState(feet.below()).is(Blocks.SPRUCE_PLANKS)) return false;
        int open = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (level.getBlockState(feet.offset(a, -5, b)).isAir()) open++;
        if (open < 5 || !level.getBlockState(feet.below(9)).isAir() && !level.getBlockState(feet.below(9)).is(Blocks.SPRUCE_LOG)
                && !level.getBlockState(feet.below(9)).is(Blocks.LADDER)) return false;
        for (BlockPos p : BlockPos.betweenClosed(feet.offset(-4, 1, -4), feet.offset(4, 1, 4))) {
            if (level.getBlockState(p).is(Blocks.GLASS) || level.getBlockState(p).is(Blocks.GLASS_PANE)) return true;
        }
        return false;
    }
}
