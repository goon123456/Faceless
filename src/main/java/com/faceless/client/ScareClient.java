package com.faceless.client;

import com.faceless.haunt.ScareKind;
import com.faceless.registry.ModSounds;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Sounds that only you can hear, coming from places where nothing is. */
public final class ScareClient {
    private record Pending(int at, Runnable action) {}

    private static final List<Pending> QUEUE = new ArrayList<>();
    private static final RandomSource RAND = RandomSource.create();
    private static int clock;

    private ScareClient() {}

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            QUEUE.clear();
            return;
        }
        if (mc.isPaused()) return;
        clock++;
        List<Pending> due = new ArrayList<>();
        for (Iterator<Pending> it = QUEUE.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (p.at() <= clock) {
                due.add(p);
                it.remove();
            }
        }
        due.forEach(p -> p.action().run());
    }

    private static void later(int ticks, Runnable action) {
        QUEUE.add(new Pending(clock + ticks, action));
    }

    public static void play(int id) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;

        switch (ScareKind.byId(id)) {
            case FOOTSTEPS -> footsteps(player);
            case KNOCK -> knock(mc.level, player);
            case WHISPER -> at(behind(player, 0.4).add(side(player, RAND.nextBoolean() ? 1.3 : -1.3)),
                    ModSounds.WHISPER.get(), SoundSource.HOSTILE, 0.7f, 0.9f + RAND.nextFloat() * 0.2f);
            case BREATH -> at(behind(player, 0.7), ModSounds.BREATH.get(), SoundSource.HOSTILE, 0.9f, 0.85f + RAND.nextFloat() * 0.15f);
            case CAVE -> at(player.getEyePosition().add(RAND.nextGaussian() * 8, -4 + RAND.nextGaussian() * 3, RAND.nextGaussian() * 8),
                    SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 0.8f, 0.8f + RAND.nextFloat() * 0.4f);
            case MUSIC_CUT -> {
                mc.getMusicManager().stopPlaying();
                mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.DRONE.get(), 1f, 0.55f));
            }
            case DRONE -> mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.DRONE.get(), 0.95f, 0.8f));
            case INVERT -> {
                MindClient.invert(20 * (6 + RAND.nextInt(6)));
                mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.HUM.get(), 0.6f, 0.7f));
            }
            default -> {}
        }
    }

    /** Someone walking up behind you. Stops the moment you turn around. */
    private static void footsteps(LocalPlayer player) {
        Vec3 dir = horizontalLook(player).scale(-1);
        int steps = 4 + RAND.nextInt(3);
        double start = 8, end = 3;
        for (int i = 0; i < steps; i++) {
            final int step = i;
            later(i * 9, () -> {
                Minecraft mc = Minecraft.getInstance();
                LocalPlayer p = mc.player;
                if (p == null || mc.level == null) return;
                Vec3 origin = p.position();
                Vec3 pos = origin.add(dir.scale(start - (start - end) * step / (double) (steps - 1)))
                        .add(side(p, step % 2 == 0 ? 0.3 : -0.3));
                Vec3 toSound = pos.subtract(p.getEyePosition()).normalize();
                if (toSound.dot(p.getViewVector(1f)) > 0.5) return; // you turned around. nothing there.
                BlockState ground = mc.level.getBlockState(BlockPos.containing(pos).below());
                if (ground.isAir()) ground = mc.level.getBlockState(p.blockPosition().below());
                SoundType type = ground.getSoundType();
                at(pos, type.getStepSound(), SoundSource.PLAYERS, type.getVolume() * 0.5f, type.getPitch() * 0.85f);
            });
        }
    }

    /** At your door, if you have one. Otherwise just... behind you. */
    private static void knock(ClientLevel level, LocalPlayer player) {
        BlockPos center = player.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-16, -4, -16), center.offset(16, 4, 16))) {
            if (level.getBlockState(p).getBlock() instanceof DoorBlock) {
                double d = p.distSqr(center);
                if (d > 4 && d < bestDist) {
                    bestDist = d;
                    best = p.immutable();
                }
            }
        }
        Vec3 pos = best != null ? Vec3.atCenterOf(best) : behind(player, 7);
        at(pos, ModSounds.KNOCK.get(), SoundSource.BLOCKS, 1.0f, 0.9f + RAND.nextFloat() * 0.15f);
    }

    // ---------------------------------------------------------------- helpers

    private static void at(Vec3 pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) level.playLocalSound(pos.x, pos.y, pos.z, sound, source, volume, pitch, false);
    }

    private static Vec3 horizontalLook(LocalPlayer player) {
        Vec3 look = player.getViewVector(1f);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        return flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
    }

    private static Vec3 behind(LocalPlayer player, double distance) {
        return player.getEyePosition().add(horizontalLook(player).scale(-distance));
    }

    private static Vec3 side(LocalPlayer player, double amount) {
        Vec3 f = horizontalLook(player);
        return new Vec3(-f.z, 0, f.x).scale(amount);
    }
}
