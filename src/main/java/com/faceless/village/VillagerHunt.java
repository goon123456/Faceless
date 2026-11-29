package com.faceless.village;

import com.faceless.config.FacelessConfig;
import com.faceless.haunt.Backstab;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.HimMode;
import com.faceless.haunt.Torment;
import com.faceless.registry.ModAttachments;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;

/**
 * One of his villagers may, some nights, come for someone who lives in their village and isn't his:
 * a little closer every time you look away, perfectly still while you watch, and if they reach your
 * back unseen, the knife (the same scene as a player's backstab). People doing their work are spared.
 */
public final class VillagerHunt {
    private VillagerHunt() {}

    /** Who they're after, until when, and whether an admin sent them (then nothing else matters). */
    private record Hunt(UUID victim, long until, boolean forced) {}

    private static final Map<UUID, Hunt> HUNTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> NEXT_TRY = new ConcurrentHashMap<>();

    public static boolean hunting(Villager v) {
        return HUNTS.containsKey(v.getUUID());
    }

    /** How likely, on a given night, that they go after someone (more with events closer together). */
    static float nightlyChance() {
        return Math.min(0.6f, 0.25f * 5f / FacelessConfig.rarity());
    }

    /** Someone they could go after: lives in their village, isn't his, and he's bold with them by now. */
    static boolean prey(ServerPlayer p, Villager v, long now) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!vulnerable(p, d)) return false;
        if (!Villagers.neighbour(p, v) || !Correspondence.hasShownHimself(d, now) || d.stage(now) < 2) return false;
        // the ones doing their work, or who have done it well, are spared
        return !v.getUUID().equals(d.vqFrom) && d.vqDone < 2;
    }

    private static boolean vulnerable(ServerPlayer p, HauntData d) {
        return p.isAlive() && !p.isSpectator() && !p.isCreative() && !p.isSleeping() && !HimMode.active(p)
                && !d.proxy && !d.forest.active && !d.ending.stopsHaunting();
    }

    /** Every second, for each of his villagers standing watch at night. */
    static void tick(Villager v, VillagerSoul s, ServerLevel level, long now) {
        if (Backstab.inScene(v) || v.isTrading()) return; // (not while someone's talking to them)
        Hunt h = HUNTS.get(v.getUUID());
        if (h == null) {
            maybeBegin(v, level, now);
            return;
        }
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.victim());
        boolean still = p != null && p.level() == level && (h.forced() ? vulnerable(p, p.getData(ModAttachments.HAUNT)) : prey(p, v, now));
        if (!still || now > h.until() || (!h.forced() && !Villagers.night(level))) {
            stop(v, s, level);
            return;
        }
        face(v, p);
        // Watched, they stand perfectly still. (You can see them now. You could do something about it.)
        if (seenBy(p, v.position())) return;
        if (v.distanceTo(p) < 3.6f) {
            if (Backstab.start(v, p, true) == null) HUNTS.remove(v.getUUID());
            return;
        }
        // A few steps closer to your back while you're not looking (never into plain sight).
        Vec3 back = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(-1.8));
        Vec3 way = back.subtract(v.position()).multiply(1, 0, 1);
        if (way.lengthSqr() < 1e-4) return;
        Vec3 aim = v.position().add(way.normalize().scale(Math.min(way.length(), 3.5)));
        BlockPos stand = stand(level, BlockPos.containing(aim), Mth.floor(p.getY()));
        if (stand == null) return;
        Vec3 to = Vec3.atBottomCenterOf(stand);
        if (seenBy(p, to)) return;
        v.teleportTo(to.x, to.y, to.z);
        face(v, p);
        if (v.distanceTo(p) < 14) {
            var step = level.getBlockState(stand.below()).getSoundType(level, stand.below(), v).getStepSound();
            level.playSound(null, to.x, to.y, to.z, step, SoundSource.HOSTILE, 0.35f, 0.9f);
        }
    }

    private static void maybeBegin(Villager v, ServerLevel level, long now) {
        Long next = NEXT_TRY.get(v.getUUID());
        if (next != null && now < next) return;
        ServerPlayer prey = null;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(v) < 64 * 64 && prey(p, v, now)) {
                prey = p;
                break;
            }
        }
        if (prey == null) return;
        NEXT_TRY.put(v.getUUID(), now + HauntData.DAY); // one try a night
        if (v.getRandom().nextFloat() >= nightlyChance()) return;
        HUNTS.put(v.getUUID(), new Hunt(prey.getUUID(), now + 20 * 150, false));
    }

    /** Admin: the villager (one of his) comes for {@code p} right now. */
    public static String force(Villager v, ServerPlayer p) {
        VillagerSoul s = Villagers.soul(v);
        if (!s.his()) return s.name + " isn't one of his. (/faceless villager his)";
        if (!s.masked) {
            s.dayPos = v.blockPosition();
            VillageLife.mask(v, true);
            s.masked = true;
        }
        HUNTS.put(v.getUUID(), new Hunt(p.getUUID(), p.serverLevel().getGameTime() + 20 * 150, true));
        return s.name + " is coming for " + p.getGameProfile().getName() + ". Don't look away.";
    }

    /** Back to their watch, when nobody's looking. */
    private static void stop(Villager v, VillagerSoul s, ServerLevel level) {
        HUNTS.remove(v.getUUID());
        if (s.edge != null && !Villagers.watched(level, v.blockPosition()) && !Villagers.watched(level, s.edge)) {
            v.teleportTo(s.edge.getX() + 0.5, s.edge.getY(), s.edge.getZ() + 0.5);
        }
    }

    public static void forget(UUID villager) {
        HUNTS.remove(villager);
        NEXT_TRY.remove(villager);
    }

    private static boolean seenBy(ServerPlayer p, Vec3 feet) {
        return Torment.isInView(p, feet.add(0, 1.6, 0)) || Torment.isInView(p, feet.add(0, 0.6, 0));
    }

    private static void face(Villager v, ServerPlayer p) {
        float yaw = (float) (Mth.atan2(p.getZ() - v.getZ(), p.getX() - v.getX()) * Mth.RAD_TO_DEG) - 90f;
        v.setYRot(yaw);
        v.setYHeadRot(yaw);
        v.setYBodyRot(yaw);
    }

    /** Somewhere to stand at (x, z), as near the height {@code preferY} as possible (indoors too). */
    @Nullable
    static BlockPos stand(ServerLevel level, BlockPos at, int preferY) {
        for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
            BlockPos p = new BlockPos(at.getX(), preferY + dy, at.getZ());
            if (!level.isLoaded(p)) return null;
            var below = level.getBlockState(p.below());
            if (!below.isFaceSturdy(level, p.below(), Direction.UP)) continue;
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p).getFluidState().isEmpty()) continue;
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            return p;
        }
        return null;
    }
}
