package com.faceless.haunt;

import com.faceless.entity.FacelessEntity;
import com.faceless.network.MindPayload;
import com.faceless.network.Net;
import com.faceless.world.Wards;
import com.faceless.world.Woods;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;

/**
 * How sane they are. Nobody sees a number: it goes down in the dark, out in his woods at night, and fast near him (faster
 * still looking at him); it comes back slowly in daylight, in the light, with company, somewhere warded, and with a
 * night's sleep. The less sane they are, the more their own side of the game shows them things that aren't there
 * (see client/Hallucinations), and the more often his tricks with their head come (see Atmosphere).
 */
public final class Sanity {
    private Sanity() {}

    /** What each player's side was last told (so it's only told when it changes). */
    private static final Map<UUID, Integer> SENT = new HashMap<>();

    /** Every second, for a haunted player in the overworld. */
    public static void tick(ServerPlayer p, HauntData d, long now, int stage) {
        d.sanity = Mth.clamp(d.sanity + change(p, d, stage), 0f, 100f);
        send(p, d, now);
    }

    /** How much it goes up or down this second. */
    public static float change(ServerPlayer p, HauntData d, int stage) {
        ServerLevel level = p.serverLevel();
        BlockPos at = BlockPos.containing(p.getEyePosition());
        boolean day = level.isDay();
        int light = level.getMaxLocalRawBrightness(at);
        float down = 0f, up = 0f;
        if (stage >= 1) {
            if (light <= 3 && !CarriedLight.carrying(p)) down += day ? 0.05f : 0.12f; // (in the dark, with nothing to see by)
            if (!day && Woods.in(p)) down += 0.06f;
            // him: nearer is worse; looking right at him, worse again
            Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
            for (FacelessEntity f : level.getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(40), f -> f.isVictim(p))) {
                double dist = f.distanceTo(p);
                down += dist < 12 ? 1.2f : dist < 24 ? 0.6f : 0.25f;
                Vec3 to = f.position().add(0, f.getBbHeight() * 0.8, 0).subtract(eye).normalize();
                if (look.dot(to) > 0.95 && p.hasLineOfSight(f)) down += 1.5f;
            }
            down *= 0.6f + 0.2f * Math.min(3, stage);
            if (Dread.alone(p)) down *= 1.25f;
            if (Obsession.isBeloved(p)) down *= 0.5f; // (he'd rather they kept their wits)
        }
        if (light >= 10 || CarriedLight.carrying(p)) up += 0.05f;
        if (day && level.canSeeSky(at)) up += 0.08f;
        if (!Dread.alone(p)) up += 0.04f;
        if (Wards.covers(level, p.blockPosition())) up += 0.1f;
        if (stage <= 0) up += 0.1f;
        return down > 0 ? up * 0.3f - down : up; // (while something's frightening them, the good things barely help)
    }

    /** Something terrible just happened in front of them. */
    public static void shock(HauntData d, float amount) {
        d.sanity = Math.max(0f, d.sanity - amount);
    }

    /** How far gone they are, 0..100, as their side of the game is told it. */
    public static int madness(HauntData d) {
        return Math.round(100f - d.sanity);
    }

    static void send(ServerPlayer p, HauntData d, long now) {
        int m = madness(d);
        Integer last = SENT.get(p.getUUID());
        if (last != null && Math.abs(last - m) < 2 && now % 600 != 0) return;
        SENT.put(p.getUUID(), m);
        Net.send(p, new MindPayload(MindPayload.MADNESS, m));
    }

    /** Sets it outright (the admin panel), and tells their side at once. */
    public static void set(ServerPlayer p, HauntData d, float sanity) {
        d.sanity = Mth.clamp(sanity, 0f, 100f);
        SENT.remove(p.getUUID());
        send(p, d, 1);
    }

    /** A night's sleep puts a lot of it back. */
    public static void onWake(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isSleepingLongEnough()) return;
        HauntData d = p.getData(com.faceless.registry.ModAttachments.HAUNT);
        if (Symptoms.sleepsBadly(p, d, p.getServer().overworld().getGameTime())) return; // (not in a fever, it doesn't)
        d.sanity = Math.min(100f, d.sanity + 30f);
    }

    /** Their side stops seeing things (being him, or not haunted any more). */
    public static void quiet(ServerPlayer p) {
        Integer last = SENT.get(p.getUUID());
        if (last != null && last == 0) return;
        SENT.put(p.getUUID(), 0);
        Net.send(p, new MindPayload(MindPayload.MADNESS, 0));
    }
}
