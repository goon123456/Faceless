package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Your own breathing, and everyone's breath in the cold.
 *
 * <p>In a dark cave, or out in the woods at night, you hear yourself breathe: slow and even when you're still;
 * hard and quick after running, easing off as you get your wind back; short and shaky when he's close. Crouch and you
 * hold it, for as long as you can (a few seconds), and then it comes out in a gasp.
 *
 * <p>Where it's cold (a snowy place, high up, or any night that isn't warm) your breath shows in front of your face,
 * and so does everyone else's: the others, the villagers.
 */
public final class PlayerBreath {
    private PlayerBreath() {}

    private static final RandomSource RAND = RandomSource.create();
    /** 0..1: how winded you are. */
    private static float winded;
    private static int untilNext, held;

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused() || !p.isAlive() || p.isSpectator()) return;
        winded = Mth.clamp(winded + (p.isSprinting() ? 0.012f : -0.004f), 0f, 1f);
        float fear = Heartbeat.fear();
        boolean near = !mc.level.getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(20), f -> f.scare == null && CamcorderView.canSee(f)).isEmpty();

        // ---- breath you can see, in the cold
        if (p.tickCount % 2 == 0) {
            for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(24),
                    e -> (e instanceof Player || e instanceof AbstractVillager) && !e.isSpectator() && e.isAlive() && !e.isUnderWater())) {
                if (!cold(mc, e.blockPosition())) continue;
                int every = e == p ? Math.round(Mth.lerp(Math.max(winded, fear), 64f, 26f)) : 70;
                if ((e.tickCount + e.getId() * 7) % every != 0) continue;
                if (e == p && held > 0) continue; // (holding it)
                Vec3 look = e.getViewVector(1f);
                Vec3 mouth = e.getEyePosition().add(look.scale(e == p ? 0.5 : 0.35)).add(0, -0.12, 0);
                for (int i = 0; i < 6; i++) {
                    mc.level.addParticle(com.faceless.registry.ModParticles.BREATH.get(), mouth.x + (RAND.nextDouble() - 0.5) * 0.05, mouth.y + (RAND.nextDouble() - 0.5) * 0.03,
                            mouth.z + (RAND.nextDouble() - 0.5) * 0.05, look.x * 0.04 + (RAND.nextDouble() - 0.5) * 0.01, -0.004, look.z * 0.04 + (RAND.nextDouble() - 0.5) * 0.01);
                }
            }
        }

        // ---- breath you can hear, in the dark or the night woods
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        boolean underground = !mc.level.canSeeSky(eye) && mc.level.getBrightness(LightLayer.SKY, eye) < 4;
        boolean dark = mc.level.getMaxLocalRawBrightness(eye) < 5 || Darkness.active() && Darkness.keeps(mc.level.getBrightness(LightLayer.BLOCK, eye), mc.level.getBrightness(LightLayer.SKY, eye)) < 0.06f;
        boolean nightWoods = mc.level.isNight() && mc.level.canSeeSky(eye) && trees(mc, eye);
        boolean audible = winded > 0.3f || near || fear > 0.35f || dark && underground || nightWoods;
        if (p.isCrouching() && audible) {
            // holding it
            held++;
            if (held == 20 * 6) { // (you can't any more)
                play(mc, ModSounds.BREATH_FAST.get(), 0.55f, 1.1f);
                held = -40;
            }
            return;
        }
        if (held > 0) { // let it out
            if (held > 40) play(mc, ModSounds.BREATH_FAST.get(), 0.45f, 1.05f);
            held = 0;
            untilNext = 40;
            return;
        }
        if (held < 0) held++;
        if (!audible || --untilNext > 0) return;
        SoundEvent what;
        float volume;
        if (near || fear > 0.5f) {
            what = ModSounds.BREATH_SCARED.get();
            volume = 0.35f + 0.25f * fear;
            untilNext = 50 + RAND.nextInt(20);
        } else if (winded > 0.3f) {
            what = ModSounds.BREATH_FAST.get();
            volume = 0.25f + 0.3f * winded;
            untilNext = Math.round(Mth.lerp(winded, 70f, 40f));
        } else {
            what = ModSounds.BREATH_CALM.get();
            volume = 0.16f;
            untilNext = 85 + RAND.nextInt(40);
        }
        play(mc, what, volume, 0.95f + RAND.nextFloat() * 0.1f);
    }

    private static void play(Minecraft mc, SoundEvent what, float volume, float pitch) {
        // (your own breathing isn't heard any more: it was too much, all the time. The mist in the cold still shows.)
    }

    /** Cold enough for breath to show: snow falls here (or would), or it's night and not a warm place. */
    static boolean cold(Minecraft mc, BlockPos at) {
        var biome = mc.level.getBiome(at).value();
        if (biome.coldEnoughToSnow(at)) return true;
        return mc.level.isNight() && biome.getBaseTemperature() < 0.85f;
    }

    private static boolean trees(Minecraft mc, BlockPos at) {
        int logs = 0;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 24 && logs < 2; i++) {
            q.set(at.getX() + RAND.nextInt(17) - 8, at.getY() + RAND.nextInt(7) - 2, at.getZ() + RAND.nextInt(17) - 8);
            if (mc.level.getBlockState(q).is(net.minecraft.tags.BlockTags.LOGS)) logs++;
        }
        return logs >= 1 || com.faceless.haunt.DeadForest.isForest(mc.level);
    }
}
