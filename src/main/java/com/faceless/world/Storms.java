package com.faceless.world;

import com.faceless.config.FacelessConfig;
import com.faceless.network.Net;
import com.faceless.network.ThunderPayload;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * The lightning of a thunderstorm that isn't the bolt beside you. The game only ever strikes near players, and rarely;
 * a real storm is mostly somewhere else: a flicker over the hills, and the sound of it rolling in seconds later. So
 * while it thunders, every several seconds lightning strikes somewhere off from one of the players (a few hundred
 * blocks, or a mile), and everyone in the dimension who could see or hear it is told where: so they all see the same
 * sky light up and hear it at their own distance, each at their own moment. Nothing strikes anything: there's no bolt
 * and no fire, only the place. What it looks and sounds like is each player's own side (client/Thunder).
 */
public final class Storms {
    private Storms() {}

    /** How far off a strike can still be seen or heard (blocks). */
    public static final double REACH = 3400;
    private static final Map<ResourceKey<Level>, Long> NEXT = new ConcurrentHashMap<>();

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!level.isThundering() || !FacelessConfig.thunder() || level.players().isEmpty()) {
            NEXT.remove(level.dimension());
            return;
        }
        long now = level.getGameTime();
        Long next = NEXT.get(level.dimension());
        if (next == null) {
            NEXT.put(level.dimension(), now + 20 * 3 + level.random.nextInt(20 * 8)); // (the first, soon after the storm breaks)
            return;
        }
        if (now < next) return;
        RandomSource r = level.getRandom();
        NEXT.put(level.dimension(), now + gap(r));
        List<ServerPlayer> players = level.players();
        strike(level, players.get(r.nextInt(players.size())), r, null);
    }

    /** Ticks to the next strike: anything from a few seconds to half a minute (storms come in fits). */
    private static int gap(RandomSource r) {
        return r.nextInt(5) == 0 ? 20 * (1 + r.nextInt(3)) : 20 * (6 + r.nextInt(22));
    }

    /**
     * Lightning, somewhere off from this player: now and then near enough to crack (a couple of hundred blocks),
     * often a boom from the middle distance, mostly a rumble from a mile away. {@code only}: nobody else is told
     * (a storm that's theirs alone: see haunt/Atmosphere).
     */
    public static void strike(ServerLevel level, ServerPlayer about, RandomSource r, ServerPlayer only) {
        strike(level, about, r, only, howFar(r));
    }

    /** How far off a stroke lands (blocks): one in eight or so near, three in eight in the middle distance, half a long way off. */
    public static double howFar(RandomSource r) {
        float u = r.nextFloat();
        return u < 0.12f ? 140 + r.nextDouble() * 180 : u < 0.5f ? 320 + r.nextDouble() * 580 : 900 + r.nextDouble() * 1700;
    }

    /** ... this far off (for the test commands too). */
    public static void strike(ServerLevel level, ServerPlayer about, RandomSource r, ServerPlayer only, double far) {
        double angle = r.nextDouble() * Math.PI * 2;
        double x = about.getX() + Math.cos(angle) * far, z = about.getZ() + Math.sin(angle) * far;
        ThunderPayload told = new ThunderPayload(x, z, r.nextInt());
        if (only != null) {
            Net.send(only, told);
            return;
        }
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - x, dz = p.getZ() - z;
            if (dx * dx + dz * dz < REACH * REACH) Net.send(p, told);
        }
    }
}
