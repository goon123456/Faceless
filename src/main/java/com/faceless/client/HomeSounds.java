package com.faceless.client;

import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Indoors at night, a house makes noises: a board creaks overhead, steps cross the floor upstairs, a door somewhere
 * clicks shut, something taps on the window. Only your side hears them, from where they'd be (so walls muffle them
 * as they would: Sound Physics Remastered). In bed they're further apart and fainter. The worse the haunting's got,
 * the more of them there are.
 */
public final class HomeSounds {
    private HomeSounds() {}

    private static final RandomSource RAND = RandomSource.create();
    private static int untilNext = 20 * 60;

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.isPaused() || p.isSpectator()) return;
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        boolean indoors = !mc.level.canSeeSky(eye) && mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, eye) > 0 && roofed(mc, eye);
        if (!mc.level.isNight() || !indoors || --untilNext > 0) return;
        float haunt = Ambience.level();
        boolean inBed = p.isSleeping() || p.getSleepTimer() > 0;
        untilNext = (int) ((20 * (40 + RAND.nextInt(80))) / (0.6f + haunt) * (inBed ? 1.8f : 1f));
        float quiet = inBed ? 0.55f : 1f;
        switch (RAND.nextInt(4)) {
            case 0 -> { // a board overhead
                Vec3 at = p.position().add(RAND.nextGaussian() * 3, 3.5 + RAND.nextInt(3), RAND.nextGaussian() * 3);
                play(mc, at, ModSounds.FLOOR_CREAK.get(), 0.5f * quiet, 0.8f + RAND.nextFloat() * 0.3f);
            }
            case 1 -> { // steps across the floor above (or across the next room)
                Vec3 from = p.position().add(RAND.nextGaussian() * 4, roomAbove(mc, eye) ? 3.6 : 0, RAND.nextGaussian() * 4);
                Vec3 way = new Vec3(RAND.nextGaussian(), 0, RAND.nextGaussian()).normalize().scale(0.7);
                int steps = 3 + RAND.nextInt(4);
                for (int i = 0; i < steps; i++) {
                    Vec3 at = from.add(way.scale(i));
                    float v = 0.35f * quiet;
                    later(mc, i * 9, () -> play(mc, at, ModSounds.FOOTSTEP.get(), v, 0.85f + RAND.nextFloat() * 0.1f));
                }
            }
            case 2 -> { // a door somewhere clicks shut
                BlockPos door = find(mc, eye, 14, s -> s.getBlock() instanceof DoorBlock);
                Vec3 at = door != null ? Vec3.atCenterOf(door) : p.position().add(RAND.nextGaussian() * 6, 0, RAND.nextGaussian() * 6);
                play(mc, at, SoundEvents.WOODEN_DOOR_CLOSE, 0.35f * quiet, 0.75f + RAND.nextFloat() * 0.15f);
            }
            default -> { // tapping on a window
                BlockPos glass = find(mc, eye, 10, s -> s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES) || s.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS));
                if (glass == null) return;
                int taps = 2 + RAND.nextInt(3);
                for (int i = 0; i < taps; i++) {
                    later(mc, i * (5 + RAND.nextInt(3)), () -> play(mc, Vec3.atCenterOf(glass), SoundEvents.GLASS_HIT, 0.45f * quiet, 1.4f + RAND.nextFloat() * 0.2f));
                }
            }
        }
    }

    private static void play(Minecraft mc, Vec3 at, SoundEvent sound, float volume, float pitch) {
        if (mc.level != null) mc.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.AMBIENT, volume, pitch, false);
    }

    private static void later(Minecraft mc, int ticks, Runnable r) {
        if (ticks <= 0) r.run();
        else PENDING.add(new Object[] {mc.level.getGameTime() + ticks, r});
    }

    private static final java.util.List<Object[]> PENDING = new java.util.ArrayList<>();

    public static void onLateTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            PENDING.clear();
            return;
        }
        long now = mc.level.getGameTime();
        for (var it = PENDING.iterator(); it.hasNext();) {
            Object[] e = it.next();
            if ((long) e[0] <= now) {
                it.remove();
                ((Runnable) e[1]).run();
            }
        }
    }

    /** A roof: something solid overhead, not far up (not a cave's open dark, not a tree). */
    private static boolean roofed(Minecraft mc, BlockPos eye) {
        for (int i = 1; i < 8; i++) {
            BlockState s = mc.level.getBlockState(eye.above(i));
            if (s.is(BlockTags.LEAVES)) return false;
            if (s.isSolidRender(mc.level, eye.above(i))) return s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.STAIRS)
                    || s.is(Blocks.BRICKS) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.COBBLESTONE) || s.is(BlockTags.LOGS) || s.is(Blocks.DEEPSLATE_TILES)
                    || s.is(BlockTags.WOOL) || s.is(Blocks.SMOOTH_STONE) || s.is(BlockTags.TERRACOTTA);
        }
        return false;
    }

    private static boolean roomAbove(Minecraft mc, BlockPos eye) {
        for (int i = 2; i < 6; i++) if (mc.level.getBlockState(eye.above(i)).isAir() && mc.level.getBlockState(eye.above(i - 1)).isSolidRender(mc.level, eye.above(i - 1))) return true;
        return false;
    }

    private static BlockPos find(Minecraft mc, BlockPos at, int r, java.util.function.Predicate<BlockState> what) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-r, -3, -r), at.offset(r, 4, r))) {
            if (!what.test(mc.level.getBlockState(q))) continue;
            double d = q.distSqr(at);
            if (d < bestD && d > 4) {
                bestD = d;
                best = q.immutable();
            }
        }
        return best;
    }
}
