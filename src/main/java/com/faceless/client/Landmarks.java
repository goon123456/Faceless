package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import com.faceless.world.WellFeature;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Your side of what happens at the old wells and the lookouts (the server says when: haunt/Landmarks).
 *
 * <p>A well: a sound comes up out of the dark, echoing. Or nothing, for a moment, while you look; then he's down
 * there at the bottom, in the black water, his blank face turned up at you. Look away and he's gone.
 *
 * <p>A lookout: down among the trees, some way off, he's standing, looking up at the cabin. He stays while you watch
 * him. Look away, and when you look back he's gone.
 */
public final class Landmarks {
    private Landmarks() {}

    private static final RandomSource RAND = RandomSource.create();
    private static final int PUPPET_ID = -77014;
    @Nullable private static FacelessEntity puppet;
    /** How long he stays at most; how long until he comes up (the well); whether you've looked at him yet. */
    private static int left, wait;
    private static boolean seen, inWell;
    @Nullable private static BlockPos wellAt;
    private static int wellDepth;

    // ================================================================ the well

    public static void well(boolean face) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || puppet != null) return;
        BlockPos c = findWell(mc.level, p);
        if (c == null) return;
        int depth = WellFeature.wellDepth(mc.level, c);
        Vec3 bottom = Vec3.atCenterOf(c.below(depth));
        if (!face) {
            // up out of the dark, a long way down
            SoundEvent[] sounds = {ModSounds.WHISPER.get(), ModSounds.KNOCK.get(), ModSounds.COUGH.get(), ModSounds.MUSIC_BOX.get(), SoundEvents.AMBIENT_CAVE.value()};
            SoundEvent s = sounds[RAND.nextInt(sounds.length)];
            mc.level.playLocalSound(bottom.x, bottom.y, bottom.z, s, SoundSource.HOSTILE, s == ModSounds.MUSIC_BOX.get() ? 0.5f : 0.9f, 0.7f + RAND.nextFloat() * 0.15f, false);
            mc.level.playLocalSound(bottom.x, bottom.y, bottom.z, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.AMBIENT, 0.8f, 0.8f, false);
            return;
        }
        // nothing, a moment: then he's down there
        wellAt = c;
        wellDepth = depth;
        wait = 30 + RAND.nextInt(30);
        inWell = true;
    }

    private static void rise(Minecraft mc, LocalPlayer p) {
        BlockPos c = wellAt;
        if (c == null || WellFeature.wellDepth(mc.level, c) != wellDepth) return;
        // standing in the water at the bottom, looking straight up
        BlockPos water = c.below(wellDepth);
        place(mc, Vec3.atBottomCenterOf(water).add(0, -0.4, 0), (float) Math.toDegrees(Math.atan2(-(p.getX() - water.getX() - 0.5), p.getZ() - water.getZ() - 0.5)), -80f);
        left = 70;
        mc.level.playLocalSound(water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 0.35f, 0.6f, false);
        mc.level.playLocalSound(water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, ModSounds.WHISPER.get(), SoundSource.HOSTILE, 0.8f, 0.6f, false);
    }

    @Nullable
    private static BlockPos findWell(ClientLevel level, LocalPlayer p) {
        BlockPos feet = p.blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos c : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            if (WellFeature.wellDepth(level, c) < 0) continue;
            double d = c.distToCenterSqr(p.position());
            if (d < bestD) {
                bestD = d;
                best = c.immutable();
            }
        }
        return best;
    }

    // ================================================================ the lookout

    public static void below(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || puppet != null) return;
        // somewhere you're looking out toward, down in the trees, thirty or forty blocks off
        for (int tries = 0; tries < 12; tries++) {
            float yaw = p.getYRot() + (RAND.nextFloat() - 0.5f) * 50f;
            double far = 26 + RAND.nextInt(18);
            Vec3 at = p.position().add(Vec3.directionFromRotation(0, yaw).scale(far));
            int y = ground(mc.level, at.x, at.z, p.getBlockY());
            if (y == Integer.MIN_VALUE) continue;
            float face = (float) Math.toDegrees(Math.atan2(-(p.getX() - at.x), p.getZ() - at.z));
            double rise = p.getEyeY() - (y + 3.2), flat = Math.hypot(p.getX() - at.x, p.getZ() - at.z);
            place(mc, new Vec3(at.x, y, at.z), face, (float) -Math.toDegrees(Math.atan2(rise, flat)));
            left = ticks;
            inWell = false;
            return;
        }
    }

    /** The ground under open air at x, z, looking down from your height: under the leaves, never on them. */
    private static int ground(ClientLevel level, double x, double z, int from) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos((int) Math.floor(x), from, (int) Math.floor(z));
        for (int i = 0; i < 48; i++, at.move(0, -1, 0)) {
            var below = level.getBlockState(at.below());
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && !below.getCollisionShape(level, at.below()).isEmpty()) {
                if (below.is(BlockTags.LEAVES) || !below.getFluidState().isEmpty()) continue;
                if (!level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) continue;
                return at.getY();
            }
        }
        return Integer.MIN_VALUE;
    }

    // ================================================================ him

    private static void place(Minecraft mc, Vec3 at, float yaw, float pitch) {
        FacelessEntity him = ModEntities.FACELESS.get().create(mc.level);
        if (him == null) return;
        him.setId(PUPPET_ID);
        him.setSilent(true);
        him.setNoGravity(true);
        him.moveTo(at.x, at.y, at.z, yaw, pitch);
        him.setYHeadRot(yaw);
        him.setYBodyRot(yaw);
        him.setXRot(pitch);
        him.xRotO = pitch;
        him.setOldPosAndRot();
        mc.level.addEntity(him);
        puppet = him;
        seen = false;
    }

    private static void hide(Minecraft mc) {
        if (puppet != null && mc.level != null && puppet.level() == mc.level) mc.level.removeEntity(PUPPET_ID, Entity.RemovalReason.DISCARDED);
        puppet = null;
        left = 0;
        inWell = false;
        wellAt = null;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused()) return;
        if (inWell && puppet == null && wellAt != null) {
            // he comes up only while you're still looking down it
            if (p.blockPosition().distSqr(wellAt) > 16 || p.getXRot() < 35f) {
                hide(mc);
            } else if (--wait <= 0) {
                rise(mc, p);
            }
            return;
        }
        if (puppet == null) return;
        if (puppet.level() != mc.level) {
            hide(mc);
            return;
        }
        // hold his gaze up at you
        puppet.setXRot(puppet.xRotO);
        Vec3 to = puppet.position().add(0, 2.5, 0).subtract(p.getEyePosition()).normalize();
        double dot = p.getViewVector(1f).dot(to);
        if (dot > 0.93) seen = true;
        // gone once you look away (or after a while)
        if (--left <= 0 || (seen && dot < (inWell ? 0.75 : 0.5)) || (inWell && p.getXRot() < 30f)) hide(mc);
    }

    public static void onLoggingOut() {
        puppet = null;
        left = wait = 0;
        inWell = false;
        wellAt = null;
    }
}
