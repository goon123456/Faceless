package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModParticles;
import com.faceless.registry.ModSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Two of his tricks with standing water (the server says when: see haunt/Atmosphere).
 *
 * <p>In the reflection: he stands across the puddle in front of you, plain as day, in the water's mirror image: and
 * nowhere else. Look up from the water and there's nobody there. (He's drawn into the copy of the picture the
 * puddles mirror, and into nothing else: see client/PuddleSurface.)
 *
 * <p>Footsteps in the water: splashes, rings and wet steps come walking across the puddles toward you, with nothing
 * making them, and stop a few steps short.
 */
public final class WaterScares {
    private WaterScares() {}

    private static final RandomSource RAND = RandomSource.create();
    @Nullable private static FacelessEntity reflected;
    private static int reflectedFor;
    @Nullable private static Vec3 walker;
    private static int walkFor, nextStep;

    // ================================================================ only in the reflection

    public static void reflection(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || !PuddleSurface.fine()) return;
        // the nearest water in front of you, a few steps off: he stands on its far side
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1f).multiply(1, 0, 1).normalize();
        long best = Long.MIN_VALUE;
        double bestD = Double.MAX_VALUE;
        for (LongIterator it = PuddleField.cells().iterator(); it.hasNext();) {
            long c = it.nextLong();
            double dx = BlockPos.getX(c) + 0.5 - eye.x, dz = BlockPos.getZ(c) + 0.5 - eye.z, d = Math.sqrt(dx * dx + dz * dz);
            if (d < 3 || d > 16 || (dx * look.x + dz * look.z) / d < 0.8 || PuddleField.film(c)) continue; // (a real puddle: the film of wet mirrors too faintly)
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        if (best == Long.MIN_VALUE) return;
        // just past its far side, in line with you and it: his image lies across that water
        double bx = BlockPos.getX(best) + 0.5 - eye.x, bz = BlockPos.getZ(best) + 0.5 - eye.z;
        double far = bestD + 1.5 + RAND.nextDouble();
        double x = eye.x + bx / bestD * far, z = eye.z + bz / bestD * far;
        int y = ground(mc.level, x, z, BlockPos.getY(best));
        if (y == Integer.MIN_VALUE) return;
        FacelessEntity him = ModEntities.FACELESS.get().create(mc.level);
        if (him == null) return;
        float face = (float) Math.toDegrees(Math.atan2(-(eye.x - x), eye.z - z));
        him.moveTo(x, y, z, face, 0f);
        him.setYHeadRot(face);
        him.setYBodyRot(face);
        him.setOldPosAndRot();
        reflected = him;
        reflectedFor = ticks;
    }

    private static int ground(ClientLevel level, double x, double z, int near) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Mth.floor(x), near + 4, Mth.floor(z));
        for (int i = 0; i < 10; i++, at.move(0, -1, 0)) {
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
                    && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                return at.getY();
            }
        }
        return Integer.MIN_VALUE;
    }

    /** Into the picture the puddles mirror, and nowhere else (called while that copy is being drawn into: see PuddleSurface). */
    static void drawIntoMirror(Minecraft mc, Vec3 cam, float partial) {
        FacelessEntity him = reflected;
        if (him == null || mc.level == null) return;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack ps = new PoseStack();
        // (lit a little more than the spot is: he's a shape you can make out in the water, even at night)
        int packed = LevelRenderer.getLightColor(mc.level, him.blockPosition());
        int light = net.minecraft.client.renderer.LightTexture.pack(Math.max(9, net.minecraft.client.renderer.LightTexture.block(packed)),
                net.minecraft.client.renderer.LightTexture.sky(packed));
        mc.getEntityRenderDispatcher().render(him, him.getX() - cam.x, him.getY() - cam.y, him.getZ() - cam.z, him.getYRot(), partial, ps, buffers, light);
        buffers.endBatch();
    }

    // ================================================================ footsteps in the water

    public static void footsteps(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        // they start from water somewhere out there, ten or fifteen steps away
        LongOpenHashSet cells = PuddleField.cells();
        Vec3 from = null;
        for (int tries = 0; tries < 40 && from == null; tries++) {
            double a = RAND.nextDouble() * Math.PI * 2, d = 10 + RAND.nextDouble() * 6;
            int x = Mth.floor(p.getX() + Math.cos(a) * d), z = Mth.floor(p.getZ() + Math.sin(a) * d);
            for (int dy = -3; dy <= 3 && from == null; dy++) {
                BlockPos at = new BlockPos(x, p.getBlockY() + dy, z);
                if (cells.contains(at.asLong()) || mc.level.getFluidState(at).is(FluidTags.WATER) && mc.level.getBlockState(at.above()).isAir()) {
                    from = new Vec3(x + 0.5, at.getY(), z + 0.5);
                }
            }
        }
        if (from == null) return;
        walker = from;
        walkFor = ticks;
        nextStep = 0;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            reflected = null;
            walker = null;
            return;
        }
        if (mc.isPaused()) return;
        if (reflected != null) {
            reflected.setOldPosAndRot();
            // (come too close to where he'd be standing, or the water stops being drawn as water: he's gone)
            if (--reflectedFor <= 0 || reflected.distanceToSqr(p) < 9 || !PuddleSurface.fine() || reflected.level() != mc.level) reflected = null;
        }
        if (walker == null) return;
        if (--walkFor <= 0) {
            walker = null;
            return;
        }
        if (--nextStep > 0) return;
        nextStep = 9 + RAND.nextInt(3);
        Vec3 to = p.position();
        Vec3 way = new Vec3(to.x - walker.x, 0, to.z - walker.z);
        double left = way.length();
        if (left < 2.6) { // (a few steps short of you: and then nothing)
            walker = null;
            return;
        }
        walker = walker.add(way.scale(0.75 / left));
        BlockPos at = BlockPos.containing(walker.x, walker.y + 0.2, walker.z);
        // over the ground, as it goes
        int y = ground(mc.level, walker.x, walker.z, at.getY());
        if (y != Integer.MIN_VALUE) walker = new Vec3(walker.x, y, walker.z);
        BlockPos foot = BlockPos.containing(walker.x, walker.y, walker.z);
        boolean water = PuddleField.cells().contains(foot.asLong()) || mc.level.getFluidState(foot).is(FluidTags.WATER);
        if (water) {
            for (int i = 0; i < 6; i++) {
                mc.level.addParticle(ParticleTypes.SPLASH, walker.x + (RAND.nextDouble() - 0.5) * 0.4, walker.y + 0.1, walker.z + (RAND.nextDouble() - 0.5) * 0.4, 0, 0.05, 0);
            }
            mc.level.addParticle(ModParticles.RIPPLE.get(), walker.x, walker.y + 0.02, walker.z, 1.4, 0, 0);
            mc.level.playLocalSound(walker.x, walker.y, walker.z, ModSounds.STEP_WET.get(), SoundSource.HOSTILE, 0.8f, 0.85f + RAND.nextFloat() * 0.15f, false);
        } else {
            mc.level.playLocalSound(walker.x, walker.y, walker.z, ModSounds.STEP_GRASS.get(), SoundSource.HOSTILE, 0.45f, 0.85f, false);
        }
    }
}
