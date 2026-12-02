package com.faceless.haunt;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * How he hunts you, learned from you.
 *
 * <p><b>He learns your habits.</b> If you're always checking behind you, he stops standing behind you: he's in front,
 * at the edge of what you can see. After you've seen him, where you run (off to the left, the right, or straight on)
 * and where you end up hiding is remembered; next time, now and then, he's already there.
 *
 * <p><b>He hunts by sound.</b> Running, doors, breaking things and fighting carry (see Noise). Crouch and keep still in
 * the dark and he loses you: when he'd have come, he doesn't, not yet, for as long as you can hold it.
 *
 * <p>(<b>He uses the ground</b> is in SightingFinder: behind trunks, up on rises, in doorways, just past your light,
 * never out in the open if he can help it.)
 */
public final class Tactics {
    private Tactics() {}

    private static final int REFUGES = 6;

    /** Once a second, for players in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (player.level().dimension() != Level.OVERWORLD || player.isSpectator()) return;
        // checking behind you: a big turn in a second
        float yaw = player.getYRot();
        if (Math.abs(Mth.wrapDegrees(yaw - data.lastYaw)) > 140f) data.lookBacks++;
        data.lastYaw = yaw;
        data.watchedSeconds++;
        if (data.watchedSeconds > 20 * 60 * 3) { // (an hour's worth, then it fades: he goes by lately)
            data.watchedSeconds /= 2;
            data.lookBacks /= 2;
        }
        // hiding: crouched, not moving, in the dark
        boolean dark = player.level().getBrightness(LightLayer.BLOCK, player.blockPosition()) < 5
                && (!player.serverLevel().isDay() || !player.serverLevel().canSeeSky(player.blockPosition().above()));
        boolean still = player.getDeltaMovement().horizontalDistanceSqr() < 0.0004;
        data.hiddenSeconds = player.isCrouching() && still && dark ? data.hiddenSeconds + 1 : 0;
        if (data.hiddenSeconds > 0) data.noise *= 0.8f;
        else data.hidingDelays = 0;
    }

    /** Do you keep looking behind you? (More than about one big turn a minute, over a good while.) */
    public static boolean looksBack(HauntData data) {
        return data.watchedSeconds > 600 && data.lookBacks * 60f / data.watchedSeconds > 1.1f;
    }

    /**
     * Should the sighting that's due wait (they're hiding well)? Up to three times in a row, half a minute each, and
     * now and then he lets them know he's listening.
     */
    public static boolean holdOff(ServerPlayer player, HauntData data) {
        if (data.hiddenSeconds < 6 || data.hidingDelays >= 3) return false;
        data.hidingDelays++;
        if (data.hidingDelays == 2 && player.getRandom().nextInt(2) == 0) {
            Him.whisper(player, player.getRandom().nextBoolean() ? "i can't hear you." : "where did you go?");
        }
        return true;
    }

    /** Just after he showed himself: remember which way they run, and where they end up. */
    public static void watchFlight(ServerPlayer player, Vec3 him) {
        Vec3 from = player.position();
        Vec3 away = from.subtract(him).multiply(1, 0, 1).normalize();
        Correspondence.later(player, 100, p -> {
            HauntData data = p.getData(com.faceless.registry.ModAttachments.HAUNT);
            Vec3 moved = p.position().subtract(from).multiply(1, 0, 1);
            if (moved.length() < 4) return; // (they stood their ground)
            Vec3 m = moved.normalize();
            double ahead = m.dot(away), side = away.x * m.z - away.z * m.x;
            if (ahead > 0.7) data.fleeAhead++;
            else if (side > 0) data.fleeRight++;
            else data.fleeLeft++;
        });
        Correspondence.later(player, 20 * 25, p -> {
            HauntData data = p.getData(com.faceless.registry.ModAttachments.HAUNT);
            if (p.position().distanceTo(from) < 12) return;
            data.refuges.add(p.blockPosition().asLong());
            while (data.refuges.size() > REFUGES) data.refuges.remove(0);
        });
    }

    /**
     * Where he'd like to be, if he's learned anything: one of your hiding places near you (he's there first), or out
     * the way you always run. Null if nothing (or he doesn't feel like it this time).
     */
    @Nullable
    public static Vec3 preferred(ServerPlayer player, HauntData data, double maxDist) {
        var r = player.getRandom();
        if (r.nextInt(3) != 0) return null;
        // a place they went to ground before
        for (long l : data.refuges) {
            BlockPos p = BlockPos.of(l);
            double d = Math.sqrt(p.distSqr(player.blockPosition()));
            if (d > 12 && d < maxDist + 8) return Vec3.atCenterOf(p);
        }
        // the way they always run: out ahead of where they're facing, a little to the side they favour
        int total = data.fleeLeft + data.fleeRight + data.fleeAhead;
        if (total < 3) return null;
        Vec3 look = player.getViewVector(1f).multiply(1, 0, 1).normalize();
        double turn = data.fleeAhead >= Math.max(data.fleeLeft, data.fleeRight) ? 0 : data.fleeRight > data.fleeLeft ? 0.7 : -0.7;
        Vec3 dir = new Vec3(look.x * Math.cos(turn) - look.z * Math.sin(turn), 0, look.x * Math.sin(turn) + look.z * Math.cos(turn));
        return player.position().add(dir.scale(maxDist * 0.8));
    }
}
