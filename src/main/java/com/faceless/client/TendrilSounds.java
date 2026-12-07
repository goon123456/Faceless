package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * When he's close, you hear his tendrils: a wet creaking that comes from him, louder the closer
 * you are, faster and higher when they lash. Lashing adds sharp wet snaps.
 */
public final class TendrilSounds {
    private TendrilSounds() {}

    /** He's audible from this far away; the creaking starts quietly at this distance. */
    public static final double HEAR_DISTANCE = 18.0;

    private static final Map<Integer, Loop> LOOPS = new HashMap<>();
    private static final RandomSource RAND = RandomSource.create();
    private static int nextLash;

    /** 0..1: how loud the creaking is at this distance. */
    public static float closeness(double dist) {
        return (float) Mth.clamp((HEAR_DISTANCE - dist) / (HEAR_DISTANCE - 4.0), 0.0, 1.0);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            LOOPS.clear();
            return;
        }
        if (mc.isPaused()) return;

        // Forget loops that finished (he vanished, or you walked away).
        for (Iterator<Loop> it = LOOPS.values().iterator(); it.hasNext(); ) {
            if (it.next().isStopped()) it.remove();
        }

        float strongestLash = 0f;
        FacelessEntity lasher = null;
        for (FacelessEntity f : mc.level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(HEAR_DISTANCE + 2),
                f -> f.scare == null && CamcorderView.canSee(f))) { // (not the one put in your face: see Jumpscares; that makes its own noise)
            float dist = f.distanceTo(player);
            if (dist < HEAR_DISTANCE && !LOOPS.containsKey(f.getId())) {
                Loop loop = new Loop(f);
                LOOPS.put(f.getId(), loop);
                mc.getSoundManager().play(loop);
            }
            float lash = FacelessModel.lash(dist);
            if (lash > strongestLash) {
                strongestLash = lash;
                lasher = f;
            }
        }

        // Lashing: wet snaps, more often the worse it gets.
        if (lasher != null && strongestLash > 0.25f) {
            if (--nextLash <= 0) {
                nextLash = Math.round(Mth.lerp(strongestLash, 22f, 6f)) + RAND.nextInt(6);
                mc.level.playLocalSound(lasher.getX(), lasher.getY() + 2.4, lasher.getZ(), ModSounds.TENDRIL_LASH.get(),
                        SoundSource.HOSTILE, 0.5f + 0.5f * strongestLash, 0.85f + RAND.nextFloat() * 0.3f, false);
            }
        } else {
            nextLash = 0;
        }
    }

    /** The creaking loop for one of him. It follows him, and fades with distance. */
    private static final class Loop extends AbstractTickableSoundInstance {
        private final FacelessEntity entity;

        Loop(FacelessEntity entity) {
            super(ModSounds.TENDRILS.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            this.entity = entity;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.01f;
            this.attenuation = SoundInstance.Attenuation.NONE; // we do the fading ourselves
            this.x = entity.getX();
            this.y = entity.getY() + 2.4;
            this.z = entity.getZ();
        }

        @Override
        public void tick() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (entity.isRemoved() || player == null || entity.level() != player.level()) {
                stop();
                return;
            }
            float dist = entity.distanceTo(player);
            if (dist > HEAR_DISTANCE + 4) {
                stop();
                return;
            }
            x = entity.getX();
            y = entity.getY() + 2.4;
            z = entity.getZ();
            float lash = FacelessModel.lash(dist);
            float near = closeness(dist);
            volume = Math.max(0.01f, near * near * 0.9f + 0.3f * lash);
            pitch = 0.85f + 0.35f * lash;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
