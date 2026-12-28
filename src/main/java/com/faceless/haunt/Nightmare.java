package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.Net;
import com.faceless.network.NightmarePayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;

/**
 * Sometimes, when you wake up, you haven't. It's your home, but black and close and wrong, and
 * something is standing in it. Every time you look away, it's nearer. Look at it too long, or let it
 * reach you, and you wake up for real.
 */
public final class Nightmare {
    private Nightmare() {}

    public static final int TICKS = 20 * 40;

    public static void onWake(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isSleepingLongEnough()) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (Symptoms.badNight(player, data, now)) return;
        if (!eligible(player, data, now) || now < data.nextNightmare || player.getRandom().nextInt(3) != 0) return;
        Correspondence.later(player, 10, p -> {
            HauntData d = p.getData(ModAttachments.HAUNT);
            long t = p.getServer().overworld().getGameTime();
            if (eligible(p, d, t) && begin(p)) {
                d.nextNightmare = t + HauntData.DAY * FacelessConfig.rarity() * (1 + p.getRandom().nextInt(2));
            }
        });
    }

    private static boolean eligible(ServerPlayer player, HauntData data, long now) {
        return player.level().dimension() == Level.OVERWORLD && !player.isSpectator() && !data.proxy
                && !data.forest.active && !data.ending.stopsHaunting()
                && data.stage(now) >= 1 && !Dread.resting(data, now) && !HauntManager.hasActiveSighting(player);
    }

    /** Starts a nightmare right now (also used by /faceless nightmare). False if there's nowhere for him to stand. */
    public static boolean begin(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 spot = spot(player);
        if (spot == null) return false;
        FacelessEntity him = ModEntities.FACELESS.get().create(level);
        if (him == null) return false;
        him.moveTo(spot.x, spot.y, spot.z, 0f, 0f);
        him.init(player, 3);
        him.setNightmare(true);
        level.addFreshEntity(him);
        Net.send(player, new NightmarePayload(TICKS));
        Net.send(player, new ScarePayload(ScareKind.DRONE.ordinal()));
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, TICKS + 40, 0, false, false, false));
        return true;
    }

    /** You wake up for real. {@code caught}: he reached you (or you stared too long). */
    public static void end(ServerPlayer player, boolean caught) {
        if (caught) Net.send(player, JumpscarePayload.now(4)); // (and you wake a second after)
        Correspondence.later(player, caught ? 22 : 2, p -> {
            Net.send(p, new BlackoutPayload(60));
            Net.send(p, new NightmarePayload(0));
            p.removeEffect(MobEffects.DARKNESS);
            if (Him.tier(p) == Him.Tier.FAVORITE) {
                Correspondence.later(p, 100, q -> Him.whisper(q, "bad dream. get up. there's work."));
            }
        });
    }

    /** Somewhere on your own floor, 7 to 13 blocks away, preferably behind you. */
    private static Vec3 spot(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        Vec3 look = player.getViewVector(1f);
        Vec3 best = null;
        double bestScore = -1e9;
        for (int i = 0; i < 60; i++) {
            double angle = r.nextDouble() * Math.PI * 2;
            double dist = 7 + r.nextDouble() * 6;
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            for (int dy = 2; dy >= -3; dy--) {
                BlockPos feet = BlockPos.containing(x, player.getY() + dy, z);
                if (!level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)) continue;
                if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) continue;
                if (!level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) continue;
                Vec3 at = Vec3.atBottomCenterOf(feet);
                Vec3 to = at.subtract(player.position()).normalize();
                double score = -to.dot(look) * 4 - Math.abs(dy) + r.nextDouble();
                if (score > bestScore) {
                    bestScore = score;
                    best = at;
                }
                break;
            }
        }
        return best;
    }

    /** One step closer, along the floor (only while you aren't looking). */
    public static void step(Entity him, ServerPlayer victim) {
        ServerLevel level = victim.serverLevel();
        Vec3 dir = victim.position().subtract(him.position()).multiply(1, 0, 1);
        double d = dir.length();
        if (d < 0.5) return;
        double move = Math.min(d - 1.2, 2 + him.getRandom().nextDouble());
        if (move <= 0) return;
        Vec3 target = him.position().add(dir.normalize().scale(move));
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos feet = BlockPos.containing(target.x, him.getY() + dy, target.z);
            if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) continue;
            if (level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) continue;
            him.moveTo(target.x, feet.getY(), target.z, him.getYRot(), 0f);
            // and you hear it: a step, nearer (only you)
            victim.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(com.faceless.registry.ModSounds.FOOTSTEP,
                    net.minecraft.sounds.SoundSource.HOSTILE, target.x, feet.getY(), target.z, 0.8f, 0.8f + him.getRandom().nextFloat() * 0.1f,
                    him.getRandom().nextLong()));
            return;
        }
    }
}
