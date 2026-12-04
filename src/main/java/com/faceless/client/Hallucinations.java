package com.faceless.client;

import com.faceless.registry.ModSounds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Things that aren't there, seen and heard only by you, more often the less sane you are (the server says how far gone
 * you are: see haunt/Sanity). A little shaken, you hear things: something shuffling behind you, a door, a chest, a
 * creeper's hiss. Worse, you see things: a zombie or a skeleton coming at you out of the dark that's gone when it
 * reaches you, or when you look right at it; ore in the wall that's only stone when you go to mine it; a door you shut,
 * standing open. At the worst, the torches go out around you, and come back as if they'd never been out; and the edges
 * of everything darken in time with your heart.
 *
 * <p>Nothing here touches the real world: it's all on your side of the game, and it's all put back.
 */
public final class Hallucinations {
    private Hallucinations() {}

    public static final int SOUND = 0, MOB = 1, ORE = 2, DOOR = 3, LIGHTS = 4;

    private static final RandomSource RAND = RandomSource.create();
    private static int madness, next = -1;

    /** A block shown as something it isn't, until {@code until} (or until put back sooner). */
    private record Fake(BlockPos pos, BlockState real, BlockState shown, int kind) {}

    private static final List<Fake> FAKES = new ArrayList<>();
    private static ClientLevel fakesIn;
    private static int fakeLeft, oreLooked;

    private static Mob mob;
    private static int mobLeft, mobLooked;
    private static boolean hissed;
    private static final int MOB_ID = -78_001;

    /** How far gone you are, 0..100 (from the server). */
    public static void madness(int m) {
        madness = Mth.clamp(m, 0, 100);
        if (madness < 30) next = -1;
    }

    public static int madness() {
        return madness;
    }

    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        restore(mc);
        hideMob(mc);
        madness = 0;
        next = -1;
    }

    /** Ticks till the next one: from about two minutes apart when a little shaken, to under a minute at the worst. */
    private static int gap() {
        return (int) (20 * (40 + RAND.nextInt(80)) * (1.6f - madness / 100f));
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            FAKES.clear();
            mob = null;
            return;
        }
        if (mc.isPaused()) return;
        if (fakesIn != null && fakesIn != mc.level) {
            FAKES.clear(); // (another world now: nothing of ours left to put back)
            fakesIn = null;
        }
        tickFakes(mc, player);
        tickMob(mc, player);
        if (madness < 30 || player.isSpectator() || HimHud.active() || FootageReplay.playing()) return;
        if (next < 0) next = gap();
        if (--next > 0) return;
        next = gap();
        List<Integer> can = new ArrayList<>();
        can.add(SOUND);
        can.add(SOUND);
        if (madness >= 55) {
            can.add(MOB);
            can.add(ORE);
            can.add(DOOR);
        }
        if (madness >= 75) {
            can.add(MOB);
            can.add(LIGHTS);
        }
        show(can.get(RAND.nextInt(can.size())));
    }

    /** Shows one now (also from the admin's commands). */
    public static boolean show(int kind) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return false;
        boolean done = switch (kind) {
            case MOB -> mob(mc, p);
            case ORE -> ore(mc, p);
            case DOOR -> door(mc, p);
            case LIGHTS -> lights(mc, p);
            default -> false;
        };
        if (!done) sound(mc, p); // (nothing to see here: something to hear, then)
        return true;
    }

    // ------------------------------------------------------------------ sounds

    private static void sound(Minecraft mc, LocalPlayer p) {
        Vec3 back = p.getViewVector(1f).multiply(-1, 0, -1).normalize();
        Vec3 at = p.position().add(back.yRot((RAND.nextFloat() - 0.5f) * 2.2f).scale(3 + RAND.nextInt(9)));
        int pick = RAND.nextInt(madness >= 60 ? 9 : 7);
        SoundEvent s;
        float vol = 0.8f, pitch = 0.9f + RAND.nextFloat() * 0.2f;
        switch (pick) {
            case 0 -> s = SoundEvents.ZOMBIE_AMBIENT;
            case 1 -> s = SoundEvents.SKELETON_AMBIENT;
            case 2 -> s = SoundEvents.SPIDER_AMBIENT;
            case 3 -> s = SoundEvents.WOODEN_DOOR_OPEN;
            case 4 -> s = SoundEvents.CHEST_OPEN;
            case 5 -> {
                s = SoundEvents.STONE_BREAK; // (someone digging, below you)
                at = p.position().add(RAND.nextGaussian() * 3, -4 - RAND.nextInt(5), RAND.nextGaussian() * 3);
            }
            case 6 -> {
                s = ModSounds.FOOTSTEP.get();
                vol = 0.7f;
            }
            case 7 -> {
                s = SoundEvents.CREEPER_PRIMED; // (right behind you)
                at = p.position().add(back.scale(1.4));
                vol = 1f;
                pitch = 0.5f;
            }
            default -> {
                s = ModSounds.WHISPER.get();
                at = p.getEyePosition().add(back.scale(0.8));
                vol = 0.6f;
            }
        }
        mc.level.playLocalSound(at.x, at.y, at.z, s, SoundSource.HOSTILE, vol, pitch, false);
    }

    // ------------------------------------------------------------------ something coming at you

    private static boolean mob(Minecraft mc, LocalPlayer p) {
        if (mob != null) return false;
        ClientLevel level = mc.level;
        for (int tries = 0; tries < 30; tries++) {
            // behind you, or off to one side, out where it's dark
            float yaw = p.getYRot() + 180f + (RAND.nextFloat() - 0.5f) * 220f;
            Vec3 at = p.position().add(Vec3.directionFromRotation(0, yaw).scale(12 + RAND.nextInt(8)));
            BlockPos ground = ground(level, at.x, at.z, p.getBlockY());
            if (ground == null || !dark(level, ground)) continue;
            EntityType<? extends Mob> type = switch (RAND.nextInt(madness >= 80 ? 4 : 3)) {
                case 0 -> EntityType.ZOMBIE;
                case 1 -> EntityType.SKELETON;
                case 2 -> EntityType.SPIDER;
                default -> EntityType.CREEPER;
            };
            Mob m = type.create(level);
            if (m == null) return false;
            m.setId(MOB_ID);
            m.setSilent(true);
            m.setNoGravity(true);
            m.moveTo(at.x, ground.getY(), at.z, yaw + 180f, 0f);
            m.setOldPosAndRot();
            level.addEntity(m);
            mob = m;
            mobLeft = 20 * 25;
            mobLooked = 0;
            hissed = false;
            return true;
        }
        return false;
    }

    private static void tickMob(Minecraft mc, LocalPlayer p) {
        if (mob == null) return;
        if (mob.level() != mc.level) {
            mob = null;
            return;
        }
        Vec3 to = p.position().subtract(mob.position());
        double dist = to.horizontalDistance();
        Vec3 look = mob.position().add(0, mob.getBbHeight() * 0.7, 0).subtract(p.getEyePosition()).normalize();
        mobLooked = p.getViewVector(1f).dot(look) > 0.97 ? mobLooked + 1 : 0;
        // gone when it reaches you, or when you've looked right at it a moment, or after a while
        if (--mobLeft <= 0 || dist < (mob.getType() == EntityType.CREEPER ? 1.6 : 2.2) || mobLooked > 14) {
            hideMob(mc);
            return;
        }
        if (mob.getType() == EntityType.CREEPER && dist < 4 && !hissed) {
            hissed = true;
            mc.level.playLocalSound(mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1f, 0.5f, false);
        }
        if (mobLeft % 70 == 0 && dist > 4) {
            SoundEvent say = mob.getType() == EntityType.ZOMBIE ? SoundEvents.ZOMBIE_AMBIENT
                    : mob.getType() == EntityType.SKELETON ? SoundEvents.SKELETON_AMBIENT : mob.getType() == EntityType.SPIDER ? SoundEvents.SPIDER_AMBIENT : null;
            if (say != null) mc.level.playLocalSound(mob.getX(), mob.getY(), mob.getZ(), say, SoundSource.HOSTILE, 0.8f, 1f, false);
        }
        // it walks straight at you
        double speed = mob.getType() == EntityType.SPIDER ? 0.16 : 0.1;
        Vec3 step = to.multiply(1, 0, 1).normalize().scale(speed);
        double nx = mob.getX() + step.x, nz = mob.getZ() + step.z;
        BlockPos g = ground(mc.level, nx, nz, mob.getBlockY());
        double ny = g != null ? g.getY() : mob.getY();
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        mob.xo = mob.getX();
        mob.yo = mob.getY();
        mob.zo = mob.getZ();
        mob.setPos(nx, Mth.lerp(0.5, mob.getY(), ny), nz);
        mob.setYRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setYBodyRot(yaw);
        mob.walkAnimation.update((float) speed * 4f, 0.4f);
    }

    private static void hideMob(Minecraft mc) {
        if (mob != null && mc.level != null && mob.level() == mc.level) mc.level.removeEntity(MOB_ID, Entity.RemovalReason.DISCARDED);
        mob = null;
    }

    /** Dark there: little lamp light, and night (or no sky). (Your side of the game doesn't keep the sky's darkness up to date, so the clock it is.) */
    private static boolean dark(ClientLevel level, BlockPos at) {
        long t = level.getDayTime() % 24000;
        boolean night = t > 13000 && t < 23000;
        return level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, at) <= 7
                && (night || level.getBrightness(net.minecraft.world.level.LightLayer.SKY, at) <= 7);
    }

    /** Where something could stand near (x, z), about at height {@code y}: solid under it and room for it; or null. */
    private static BlockPos ground(ClientLevel level, double x, double z, int y) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(Mth.floor(x), y + 3, Mth.floor(z));
        for (int i = 0; i < 8; i++, at.move(0, -1, 0)) {
            BlockState below = level.getBlockState(at.below());
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
                    && !below.getCollisionShape(level, at.below()).isEmpty() && !below.is(BlockTags.LEAVES) && below.getFluidState().isEmpty()
                    && level.getBlockState(at).getFluidState().isEmpty()) return at.immutable();
        }
        return null;
    }

    // ------------------------------------------------------------------ the world, wrong

    /** Ore in the wall in front of you (stone, really). */
    private static boolean ore(Minecraft mc, LocalPlayer p) {
        if (!FAKES.isEmpty()) return false;
        ClientLevel level = mc.level;
        Vec3 look = p.getViewVector(1f);
        BlockPos me = p.blockPosition();
        List<BlockPos> can = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(me.offset(-6, -3, -6), me.offset(6, 3, 6))) {
            BlockState real = level.getBlockState(at);
            if (!(real.is(Blocks.STONE) || real.is(Blocks.DEEPSLATE))) continue;
            Vec3 to = Vec3.atCenterOf(at).subtract(p.getEyePosition());
            if (to.length() < 3.5 || look.dot(to.normalize()) < 0.4 || !exposed(level, at)) continue;
            can.add(at.immutable());
        }
        if (can.isEmpty()) return false;
        BlockPos at = can.get(RAND.nextInt(can.size()));
        BlockState real = level.getBlockState(at);
        fake(level, at, real, (real.is(Blocks.DEEPSLATE) ? Blocks.DEEPSLATE_DIAMOND_ORE : Blocks.DIAMOND_ORE).defaultBlockState(), ORE, 20 * 60);
        return true;
    }

    private static boolean exposed(ClientLevel level, BlockPos at) {
        for (var d : net.minecraft.core.Direction.values()) if (level.getBlockState(at.relative(d)).isAir()) return true;
        return false;
    }

    /** A door near you that's shut stands open (and shuts again, a while after). */
    private static boolean door(Minecraft mc, LocalPlayer p) {
        if (!FAKES.isEmpty()) return false;
        ClientLevel level = mc.level;
        BlockPos me = p.blockPosition();
        for (BlockPos at : BlockPos.betweenClosed(me.offset(-12, -3, -12), me.offset(12, 3, 12))) {
            BlockState real = level.getBlockState(at);
            if (!(real.getBlock() instanceof DoorBlock) || real.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER || real.getValue(DoorBlock.OPEN)) continue;
            if (at.distSqr(me) < 9 || !real.is(BlockTags.WOODEN_DOORS)) continue;
            BlockPos top = at.above();
            BlockState realTop = level.getBlockState(top);
            if (!(realTop.getBlock() instanceof DoorBlock)) continue;
            fake(level, at.immutable(), real, real.setValue(DoorBlock.OPEN, true), DOOR, 20 * 8);
            fake(level, top, realTop, realTop.setValue(DoorBlock.OPEN, true), DOOR, 20 * 8);
            level.playLocalSound(at, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 1f, 0.9f, false);
            return true;
        }
        return false;
    }

    /** The lights around you go out (and come back, a few seconds later, as if they'd never been out). */
    private static boolean lights(Minecraft mc, LocalPlayer p) {
        if (!FAKES.isEmpty()) return false;
        ClientLevel level = mc.level;
        BlockPos me = p.blockPosition();
        int n = 0;
        for (BlockPos at : BlockPos.betweenClosed(me.offset(-10, -4, -10), me.offset(10, 5, 10))) {
            BlockState real = level.getBlockState(at);
            if (!(real.is(Blocks.TORCH) || real.is(Blocks.WALL_TORCH) || real.is(Blocks.LANTERN) || real.is(Blocks.SOUL_TORCH)
                    || real.is(Blocks.SOUL_WALL_TORCH) || real.is(Blocks.SOUL_LANTERN))) continue;
            fake(level, at.immutable(), real, Blocks.AIR.defaultBlockState(), LIGHTS, 20 * 5 + RAND.nextInt(40));
            if (++n >= 16) break;
        }
        if (n == 0) return false;
        level.playLocalSound(me, SoundEvents.REDSTONE_TORCH_BURNOUT, SoundSource.BLOCKS, 0.6f, 0.5f, false);
        return true;
    }

    private static void fake(ClientLevel level, BlockPos at, BlockState real, BlockState shown, int kind, int ticks) {
        FAKES.add(new Fake(at, real, shown, kind));
        fakesIn = level;
        fakeLeft = ticks;
        oreLooked = 0;
        level.setBlock(at, shown, 19);
    }

    private static void tickFakes(Minecraft mc, LocalPlayer p) {
        if (FAKES.isEmpty()) return;
        Fake first = FAKES.get(0);
        boolean done = --fakeLeft <= 0;
        if (first.kind() == ORE) {
            // up close, or looked at hard, it's only stone
            if (mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(first.pos())) oreLooked++;
            if (oreLooked > 30 || p.getEyePosition().distanceTo(Vec3.atCenterOf(first.pos())) < 3) done = true;
        }
        if (first.kind() == DOOR && p.position().distanceTo(Vec3.atCenterOf(first.pos())) < 2.5) done = true;
        if (!done) return;
        if (first.kind() == DOOR) mc.level.playLocalSound(first.pos(), SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.9f, false);
        restore(mc);
    }

    /** Everything back as it really is (only what's still as we left it: if the world's changed there since, it's the world's). */
    private static void restore(Minecraft mc) {
        if (mc.level != null && fakesIn == mc.level) {
            for (Fake f : FAKES) if (mc.level.getBlockState(f.pos()) == f.shown()) mc.level.setBlock(f.pos(), f.real(), 19);
        }
        FAKES.clear();
        fakesIn = null;
    }

    // ------------------------------------------------------------------ the edges of everything

    /** Far gone, the edges of what you see darken, in time with your heart. */
    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (madness < 50 || HimHud.active() || FootageReplay.playing()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float t = mc.player.tickCount + delta.getGameTimeDeltaPartialTick(false);
        float beat = (float) Math.pow(Math.max(0, Math.sin(t * (0.12f + madness / 900f))), 6);
        float strength = (madness - 50) / 50f * (0.55f + 0.35f * beat);
        int w = g.guiWidth(), h = g.guiHeight(), band = Math.max(8, Math.min(w, h) / 5);
        for (int i = 0; i < band; i += 2) {
            float k = 1f - i / (float) band;
            int a = (int) (255 * strength * k * k);
            if (a <= 0) continue;
            int c = a << 24;
            g.fill(0, i, w, i + 2, c);
            g.fill(0, h - i - 2, w, h - i, c);
            g.fill(i, 0, i + 2, h, c);
            g.fill(w - i - 2, 0, w - i, h, c);
        }
    }
}
