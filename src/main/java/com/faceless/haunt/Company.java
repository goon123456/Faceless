package com.faceless.haunt;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Safety in numbers. He's at people who keep together far less, and at whoever's gone off alone (while there are
 * others to be with) more. And he doesn't take anyone a friend is looking straight at.
 */
public final class Company {
    private Company() {}

    /** How close counts as together. */
    public static final double TOGETHER = 16;

    /** How many others are with {@code player} (within {@link #TOGETHER} blocks; his proxies don't count as company). */
    public static int with(ServerPlayer player) {
        int n = 0;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive()) continue;
            if (other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            if (other.distanceToSqr(player) < TOGETHER * TOGETHER) n++;
        }
        return n;
    }

    /** How much he's at {@code player} for the company they keep: half with two or more, less with one, more alone when they needn't be. */
    public static double factor(ServerPlayer player) {
        return factor(with(player), player.getServer().getPlayerList().getPlayerCount() > 1);
    }

    public static double factor(int with, boolean othersOnline) {
        return with >= 2 ? 0.5 : with == 1 ? 0.7 : othersOnline ? 1.3 : 1.0;
    }

    /** Is someone close by looking right at {@code player}? */
    public static boolean watched(ServerPlayer player) {
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other == player || other.isSpectator() || !other.isAlive() || other.distanceToSqr(player) > TOGETHER * TOGETHER) continue;
            if (other.getData(com.faceless.registry.ModAttachments.HAUNT).proxy) continue;
            Vec3 to = player.getEyePosition().subtract(other.getEyePosition()).normalize();
            if (other.getViewVector(1f).dot(to) > 0.6 && other.hasLineOfSight(player)) return true;
        }
        return false;
    }
}
