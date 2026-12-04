package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.network.MindPayload;
import com.faceless.network.Net;
import com.faceless.registry.ModParticles;
import com.faceless.registry.ModSounds;
import com.faceless.world.Wards;
import com.faceless.world.Woods;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The world going wrong around someone he's after. When he's near, the weather turns for them alone (the sky darkens,
 * rain comes, thunder a long way off), the light stutters, and crows go up out of the trees between you and him. In his
 * woods there's always something: a twig, a knock, a crow somewhere. And the longer he's been at you, the less you can
 * trust what you see and hear (see client/MindClient): him at the edge of your eye, wrong names, your own footsteps
 * behind you, things called what they aren't. None of it touches the world, or anyone else.
 */
public final class Atmosphere {
    private Atmosphere() {}

    private static final class State {
        float storm;
        boolean stormSent;
        long nextThunder, nextFlicker, nextBirds, nextSound, nextMind, nextSnuff, nextOutside, nextAnimals;
        int level = -1;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    public static void forget(UUID player) {
        STATES.remove(player);
    }

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (!FacelessConfig.atmosphere()) return;
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
        FacelessEntity him = null;
        double near = Double.MAX_VALUE;
        for (FacelessEntity f : level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(48), f -> f.isVictim(player))) {
            double d = f.distanceTo(player);
            if (d < near) {
                near = d;
                him = f;
            }
        }
        boolean woods = Woods.in(player), night = !level.isDay();

        storm(player, s, r, now, stage >= 2 && (near < 40 || (woods && night)));
        if (him != null && near < 26 && now >= s.nextFlicker) {
            s.nextFlicker = now + 20 * (8 + r.nextInt(14));
            Net.send(player, new MindPayload(MindPayload.FLICKER, 24 + r.nextInt(20)));
        }
        // close enough, he puts out the flame they're carrying (not a flashlight: that he can't touch)
        if (him != null && near < 18 && now >= s.nextSnuff) {
            s.nextSnuff = now + 20 * (12 + r.nextInt(20));
            if (!Wards.sanctuary(level, player.blockPosition())) CarriedLight.snuff(player);
        }
        if (him != null && near > 10 && now >= s.nextBirds) {
            s.nextBirds = now + 20 * (50 + r.nextInt(120));
            startle(player, level, r, player.position().lerp(him.position(), 0.5));
        }
        if (woods && now >= s.nextSound) {
            s.nextSound = now + 20 * (night ? 25 + r.nextInt(45) : 60 + r.nextInt(120));
            somewhere(player, level, r, night);
        }
        // how far it's got with them: their side of the game sets its mood by it (music, fog, what they hear in the dark)
        int lvl = level(data, stage);
        if (Math.abs(lvl - s.level) >= 4 || now % 600 == 0) {
            s.level = lvl;
            Net.send(player, new MindPayload(MindPayload.LEVEL, lvl));
        }
        outside(player, s, r, now, lvl, night);
        if (him != null && now >= s.nextAnimals) {
            s.nextAnimals = now + 20;
            animals(player, level, him, r);
        }
        Strangers.found(player, data, now);
        mind(player, data, s, r, now, stage);
    }

    /** The weather, for them alone: closing in while he's near, clearing when he's gone. (Real rain is left alone.) */
    private static void storm(ServerPlayer player, State s, RandomSource r, long now, boolean want) {
        ServerLevel level = player.serverLevel();
        if (level.isRaining()) {
            if (s.stormSent) {
                // the real weather's taken over: hand them back to it
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.getRainLevel(1f)));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.getThunderLevel(1f)));
            }
            s.storm = 0f;
            s.stormSent = false;
            return;
        }
        float to = want ? 0.8f : 0f;
        if (s.storm == to && !want) return;
        s.storm += Math.signum(to - s.storm) * Math.min(Math.abs(to - s.storm), want ? 0.06f : 0.04f);
        player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, s.storm));
        player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, s.storm * 0.6f));
        s.stormSent = s.storm > 0f;
        if (s.storm > 0.5f && now >= s.nextThunder) {
            s.nextThunder = now + 20 * (18 + r.nextInt(30));
            if (com.faceless.config.FacelessConfig.thunder()) {
                // lightning somewhere off, for them alone: their sky lights up that way and the thunder comes in after it
                com.faceless.world.Storms.strike(level, player, r, player);
            } else {
                // (near enough to be heard at all: a sound this loud carries about thirty-five blocks)
                Vec3 far = player.position().add(Vec3.directionFromRotation(0, r.nextFloat() * 360f).scale(16)).add(0, 10, 0);
                play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.LIGHTNING_BOLT_THUNDER), SoundSource.WEATHER, far, 2.2f, 0.6f + r.nextFloat() * 0.2f);
            }
        }
    }

    /** How far the haunting has got with someone, 0..100: nothing before it starts, more each stage, more the worse he thinks of them and the tenser it is. */
    public static int level(HauntData data, int stage) {
        if (stage <= 0) return 0;
        double base = stage == 1 ? 22 : stage == 2 ? 48 : 72;
        return (int) Math.max(0, Math.min(100, base * Math.min(1.35, Him.pressure(data)) + data.tension * 0.15));
    }

    /**
     * Indoors, at night: something outside. Knocking that goes slowly round the house; scratching at the wall; someone
     * walking on the roof. More often the further on it's got.
     */
    private static void outside(ServerPlayer player, State s, RandomSource r, long now, int lvl, boolean night) {
        ServerLevel level = player.serverLevel();
        if (!night || lvl < 15 || now < s.nextOutside) return;
        s.nextOutside = now + (long) (20 * (50 + r.nextInt(110)) * FacelessConfig.rarity() / 5.0 / (0.4 + lvl / 100.0));
        BlockPos at = player.blockPosition();
        if (level.canSeeSky(at.above()) || at.getY() < level.getSeaLevel() - 12 || Wards.sanctuary(level, at)) return; // (under a roof, not down a mine)
        Vec3 here = player.position();
        float start = r.nextFloat() * 360f;
        switch (r.nextInt(3)) {
            case 0 -> { // knocking, going round
                int turn = r.nextBoolean() ? 1 : -1;
                for (int i = 0; i < 4; i++) {
                    Vec3 wall = here.add(Vec3.directionFromRotation(0, start + turn * i * 80f).scale(5.5)).add(0, 1.2, 0);
                    Correspondence.later(player, 1 + i * 50, p -> {
                        play(p, ModSounds.KNOCK, SoundSource.HOSTILE, wall, 1.3f, 0.75f);
                    });
                }
            }
            case 1 -> { // scratching, at one spot, slowly
                Vec3 wall = here.add(Vec3.directionFromRotation(0, start).scale(5)).add(0, 1, 0);
                for (int i = 0; i < 5; i++) {
                    Correspondence.later(player, 1 + i * 14 + r.nextInt(6), p -> play(p, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AXE_SCRAPE),
                            SoundSource.HOSTILE, wall, 0.9f, 0.5f + p.getRandom().nextFloat() * 0.15f));
                }
            }
            default -> { // someone on the roof, walking across
                Vec3 way = Vec3.directionFromRotation(0, start);
                for (int i = 0; i < 7; i++) {
                    Vec3 step = here.add(way.scale(-4.5 + i * 1.5)).add(0, 4.5, 0);
                    Correspondence.later(player, 1 + i * 13, p -> play(p, ModSounds.FOOTSTEP, SoundSource.HOSTILE, step, 1.2f, 0.8f));
                }
            }
        }
    }

    /**
     * The animals know he's there. Anything near him or them stops what it's doing and faces him; dogs growl at him,
     * cats hiss; a horse being ridden his way balks.
     */
    private static void animals(ServerPlayer player, ServerLevel level, FacelessEntity him, RandomSource r) {
        Vec3 where = him.position();
        for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                player.getBoundingBox().inflate(20), x -> x.isAlive() && x.distanceToSqr(where) < 34 * 34)) {
            a.getNavigation().stop();
            a.getLookControl().setLookAt(where.x, where.y + 2.5, where.z, 30f, 30f);
            if (a instanceof net.minecraft.world.entity.animal.Wolf && r.nextInt(4) == 0) {
                play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WOLF_GROWL), SoundSource.NEUTRAL, a.position(), 1f, 0.9f);
            } else if (a instanceof net.minecraft.world.entity.animal.Cat && r.nextInt(4) == 0) {
                play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.CAT_HISS), SoundSource.NEUTRAL, a.position(), 1f, 1f);
            } else if (a instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse && horse.getControllingPassenger() == player) {
                // ridden toward him: it won't go
                Vec3 toHim = where.subtract(horse.position()).multiply(1, 0, 1).normalize(), going = horse.getDeltaMovement().multiply(1, 0, 1);
                if (going.lengthSqr() > 0.01 && going.normalize().dot(toHim) > 0.4 && horse.distanceToSqr(where) < 26 * 26) {
                    horse.setDeltaMovement(going.scale(-0.4).add(0, horse.getDeltaMovement().y, 0));
                    horse.hurtMarked = true;
                    horse.makeMad();
                }
            }
        }
    }

    /** Crows go up out of a treetop near {@code around}, all at once, calling. Only {@code player} sees them. */
    public static boolean startle(ServerPlayer player, ServerLevel level, RandomSource r, Vec3 around) {
        for (int attempt = 0; attempt < 60; attempt++) {
            int x = (int) Math.floor(around.x) + r.nextInt(19) - 9, z = (int) Math.floor(around.z) + r.nextInt(19) - 9;
            if (!level.isLoaded(new BlockPos(x, player.getBlockY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos top = new BlockPos(x, y - 1, z);
            var state = level.getBlockState(top);
            if (!state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) continue;
            Vec3 at = Vec3.atCenterOf(top).add(0, 1, 0);
            level.sendParticles(player, ModParticles.CROW.get(), true, at.x, at.y, at.z, 6 + r.nextInt(6), 1.6, 0.5, 1.6, 0);
            play(player, ModSounds.CROW, SoundSource.AMBIENT, at, 2.0f, 0.9f + r.nextFloat() * 0.2f);
            play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.PHANTOM_FLAP), SoundSource.AMBIENT, at, 1.6f, 1.5f);
            return true;
        }
        return false;
    }

    /** Something, a way off in his woods. */
    private static void somewhere(ServerPlayer player, ServerLevel level, RandomSource r, boolean night) {
        Vec3 at = player.position().add(Vec3.directionFromRotation(0, r.nextFloat() * 360f).scale(14 + r.nextInt(14))).add(0, 1 + r.nextInt(4), 0);
        switch (night ? r.nextInt(5) : 4 + r.nextInt(2)) {
            case 0, 1 -> play(player, ModSounds.TWIG, SoundSource.HOSTILE, at, 1.4f, 0.8f + r.nextFloat() * 0.3f);
            case 2 -> play(player, ModSounds.KNOCK, SoundSource.HOSTILE, at, 1.2f, 0.7f);
            case 3 -> play(player, ModSounds.HUM, SoundSource.HOSTILE, at, 0.9f, 0.8f);
            default -> play(player, ModSounds.CROW, SoundSource.AMBIENT, at.add(0, 8, 0), 1.3f, 0.85f + r.nextFloat() * 0.25f);
        }
    }

    /** What the haunting does to their head: more often the further on it is and the worse he thinks of them; never where they're warded. */
    private static void mind(ServerPlayer player, HauntData data, State s, RandomSource r, long now, int stage) {
        if (stage < 2) return;
        if (s.nextMind == 0) s.nextMind = now + mindGap(data, stage, r);
        if (now < s.nextMind) return;
        s.nextMind = now + mindGap(data, stage, r);
        if (Dread.resting(data, now) || Wards.covers(player.serverLevel(), player.blockPosition())) return;
        boolean company = false;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 32 * 32) company = true;
        }
        if (r.nextInt(5) == 0 && Strangers.appear(player, false)) return; // someone who isn't there
        // standing water about (it's rained a while): his tricks with it, sometimes
        if (com.faceless.world.Puddles.wetness(player.serverLevel()) > 0.2f && r.nextInt(3) == 0) {
            trick(player, r.nextBoolean() ? MindPayload.REFLECTION : MindPayload.WATER_STEPS, r);
            return;
        }
        int kind = switch (r.nextInt(company ? 5 : 4)) {
            case 0, 1 -> MindPayload.FAKE_HIM;
            case 2 -> MindPayload.STEPS;
            case 3 -> MindPayload.ITEMS;
            default -> MindPayload.NAMES;
        };
        trick(player, kind, r);
    }

    /** Plays one on {@code player} now. */
    public static void trick(ServerPlayer player, int kind, RandomSource r) {
        int ticks = switch (kind) {
            case MindPayload.FAKE_HIM -> 20 * 8;
            case MindPayload.STEPS -> 20 * (12 + r.nextInt(10));
            case MindPayload.ITEMS -> 20 * (8 + r.nextInt(8));
            case MindPayload.NAMES -> 20 * (5 + r.nextInt(5));
            case MindPayload.REFLECTION -> 20 * (6 + r.nextInt(5));
            case MindPayload.WATER_STEPS -> 20 * 16;
            default -> 30;
        };
        Net.send(player, new MindPayload(kind, ticks));
        com.faceless.ai.Events.note(player, "mind", "they're starting to see and hear things that aren't there");
    }

    /** How long until the next one (ticks): four minutes or so, less the worse it's got. */
    static long mindGap(HauntData data, int stage, RandomSource r) {
        double often = Him.pressure(data) * (stage >= 3 ? 1.5 : 1.0) * (1.6 - data.sanity / 100.0 * 0.6); // (more often, the less sane)
        return (long) ((20 * 150 + r.nextInt(20 * 180)) * FacelessConfig.rarity() / often);
    }

    public static long mindGapForTest(HauntData data, int stage, RandomSource r) {
        return mindGap(data, stage, r);
    }

    private static void play(ServerPlayer player, Holder<SoundEvent> sound, SoundSource source, Vec3 at, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(sound, source, at.x, at.y, at.z, volume, pitch, player.getRandom().nextLong()));
    }
}
