package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Your own heartbeat. Silent while he's far away; once he's within about 40 blocks it starts,
 * quiet and slow, and grows louder and faster the closer he gets and the longer you stare at him.
 */
public final class Heartbeat {
    private Heartbeat() {}

    private static int untilNext;
    private static float fear;

    /** 0..1 right now (for tests and other effects). */
    public static float fear() {
        return fear;
    }

    /** Ticks between beats: about 35 beats a minute when barely afraid, 150 at the worst. */
    public static int interval(float fear) {
        return Math.round(Mth.lerp(fear, 34f, 8f));
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) {
            fear = 0f;
            return;
        }
        double nearest = 999;
        for (FacelessEntity f : mc.level.getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(48), f -> f.scare == null && CamcorderView.canSee(f))) {
            nearest = Math.min(nearest, f.distanceTo(player));
        }
        for (Player other : mc.level.players()) {
            if (other != player && FacelessPlayers.contains(other.getUUID())) nearest = Math.min(nearest, other.distanceTo(player));
        }
        float near = (float) Mth.clamp((40.0 - nearest) / 34.0, 0.0, 1.0);
        float target = Math.max(near, StaticEffect.stare());
        // The heart doesn't calm down instantly.
        fear = target > fear ? Mth.lerp(0.15f, fear, target) : Math.max(target, fear - 0.004f);

        if (fear < 0.08f) {
            untilNext = 0;
            return;
        }
        if (--untilNext > 0) return;
        untilNext = interval(fear);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.HEARTBEAT.get(),
                0.92f + 0.12f * fear, 0.12f + 0.65f * fear));
    }
}
