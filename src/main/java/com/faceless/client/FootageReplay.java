package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/**
 * A dead man's tape. The first time anyone looks through the camcorder found under his tree, it plays what's on it: your
 * view leaves your eyes and goes back through these same woods. Dusk: someone lost, walking, filming; they stop and
 * zoom in on a pale tree a long way off, and for a moment someone's standing by it. A cut, to hours later, in the dark:
 * they stand listening, something's behind them, they turn the camera round, and he's there. They run, look back once
 * (he's nearer), reach the tree, turn round: he's right there. The camera hits the ground and lies on its side; he
 * comes and stands over it. The tape runs out to blue. After that, it's just a camcorder.
 *
 * <p>All of it worked out here from where the tree is (and a number the server sends, so it's the same tape however
 * many times it's told): a way in from forty-odd blocks out, around the trunks; where the camera is each tick, which
 * way it looks, how far it's zoomed, what's said, when he's in the picture. He's only a stand-in drawn for you; nothing
 * in the world moves.
 */
public final class FootageReplay {
    private FootageReplay() {}

    private static final Method SET_POSITION = ObfuscationReflectionHelper.findMethod(Camera.class, "setPosition", Vec3.class);
    /** Its puppet's id in your world (well away from any the server hands out). */
    private static final int PUPPET_ID = -771_771;
    private static final RandomSource RAND = RandomSource.create();

    private static boolean playing;
    /** We lit the picture ourselves (see start), and put it out again after. */
    private static boolean lit;
    private static int tick;
    /** Each tick: where the camera is, where it looks, how far it's tipped over. */
    private static final List<Vec3> EYE = new ArrayList<>();
    private static final List<float[]> LOOK = new ArrayList<>();
    /** Each tick: how far the lens is zoomed (1: not), how they're moving (0 still, 1 walking, 2 running), how badly the
     * picture's breaking up (0..1), how dark it is (0 dusk .. 1 night), and the time of day on the tape (seconds). */
    private static final List<Float> ZOOM = new ArrayList<>(), BAD = new ArrayList<>(), DARK = new ArrayList<>();
    private static final List<Integer> GAIT = new ArrayList<>(), CLOCK = new ArrayList<>();
    /** The ground under them (for the sound of each step), every tick. */
    private static final List<BlockPos> GROUND = new ArrayList<>();

    /** When he's in the picture, and where. */
    private record Seen(int from, int to, Vec3 at, float yaw) {}
    /** What whoever's holding the camera says, and when. */
    private record Line(int from, int to, String text) {}
    private static final List<Seen> SEEN = new ArrayList<>();
    private static final List<Line> LINES = new ArrayList<>();
    /** Sounds on the tape, by the tick they come at. */
    private static final java.util.Map<Integer, Integer> CUES = new java.util.HashMap<>();
    private static final int TWIG = 1, STING = 2, ARRIVES = 3, CUT = 4, FALL = 5, GASP = 6, STATIC = 7;
    /** When the camera drops, and when the tape runs out. */
    private static int drop, blue, length;
    @Nullable private static FacelessEntity puppet;
    private static CameraType savedCamera;
    private static Vec3 camPos = Vec3.ZERO;
    private static String stamp = "";
    /** Where the tree is (bodies on it aren't on the tape: it was before they were there). */
    private static Vec3 treeAt = Vec3.ZERO;

    public static boolean playing() {
        return playing;
    }

    /** Not on the tape: a body by the tree (it wasn't there yet, when this was taped). */
    public static boolean hides(Entity e) {
        return playing && e.position().distanceToSqr(treeAt) < 7 * 7;
    }

    /** 0..1: how badly the picture's breaking up (he's in it: a little at first, so you see him; worse after the drop). */
    public static float breakup() {
        if (!playing || BAD.isEmpty() || tick >= blue) return 0f;
        return BAD.get(Math.min(tick, BAD.size() - 1));
    }

    /** The tape plays from here: the tree it ends at is at {@code tree} (or wherever we are, if that's too far off). */
    public static void start(BlockPos tree, long seed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || playing) return;
        RandomSource r = RandomSource.create(seed);
        if (!plan(mc.level, tree, r)) {
            // nowhere to run (in a cave, under water): just the end of it, right here
            if (!planHere(mc.level, mc.player.position(), r)) return;
        }
        playing = true;
        tick = 0;
        // The tape was taped with its own light: what's on it shows whatever the hour is now. (Only for you, only while
        // it plays.)
        lit = !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        if (lit) mc.player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 20 * 300, 0, false, false, false));
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        // the date it was taped, as an old camcorder stamps it
        String[] months = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
        stamp = months[r.nextInt(12)] + " " + (1 + r.nextInt(28)) + " " + (2007 + r.nextInt(6));
        Faceless.LOGGER.debug("Footage: {} ticks", length);
    }

    /**
     * A tape of you asleep (see haunt/SleepTapes), {@code which} of four, each nearer: from the treeline, zoomed in on
     * your house; walking closer; at the window, looking in at you; and last, beside your bed, the camera set down on
     * its side, and him leaning over you.
     */
    public static void startSleep(BlockPos bed, long seed, int which) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || playing) return;
        RandomSource r = RandomSource.create(seed);
        if (!planSleep(mc.level, bed, Mth.clamp(which, 0, 3), r)) return;
        playing = true;
        tick = 0;
        lit = !mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        if (lit) mc.player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 20 * 300, 0, false, false, false));
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        // last night's date
        java.time.LocalDate day = java.time.LocalDate.now().minusDays(1);
        stamp = day.getMonth().name().substring(0, 3) + " " + day.getDayOfMonth() + " " + day.getYear();
        showSleeper(mc, bed);
    }

    // ---------------------------------------------------------------- you, asleep, on the tape

    private static final int SLEEPER_ID = -771_772;
    @Nullable private static net.minecraft.client.player.RemotePlayer sleeper;

    private static void showSleeper(Minecraft mc, BlockPos bed) {
        if (!(mc.level.getBlockState(bed).getBlock() instanceof net.minecraft.world.level.block.BedBlock)) return;
        // (a copy of you: its own id, so it doesn't clash with you, but your name and your skin)
        var you = mc.player;
        sleeper = new net.minecraft.client.player.RemotePlayer(mc.level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), you.getGameProfile().getName())) {
            @Override
            public net.minecraft.client.resources.PlayerSkin getSkin() {
                return you.getSkin();
            }

            @Override
            public boolean shouldShowName() {
                return false;
            }
        };
        sleeper.setId(SLEEPER_ID);
        sleeper.setPos(bed.getX() + 0.5, bed.getY() + 0.6875, bed.getZ() + 0.5);
        sleeper.setSleepingPos(bed);
        sleeper.setPose(net.minecraft.world.entity.Pose.SLEEPING);
        sleeper.setOldPosAndRot();
        mc.level.addEntity(sleeper);
    }

    /** No name over you on the tape. */
    public static void onNameTag(net.neoforged.neoforge.client.event.RenderNameTagEvent event) {
        if (sleeper != null && event.getEntity() == sleeper) event.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    private static void hideSleeper(Minecraft mc) {
        if (sleeper != null && mc.level != null && sleeper.level() == mc.level) mc.level.removeEntity(SLEEPER_ID, Entity.RemovalReason.DISCARDED);
        sleeper = null;
    }

    /** Somewhere to stand {@code dist} (or so) from the bed: on the ground; outside (under the sky) if {@code outside}; with a clear look at it if {@code sees}. */
    @Nullable
    private static Vec3 spotNear(ClientLevel level, Vec3 bed, double dist, double spread, boolean outside, boolean sees, RandomSource r) {
        Vec3 best = null;
        double bestErr = 1e9;
        for (int i = 0; i < 160; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = dist + (r.nextDouble() * 2 - 1) * spread;
            double x = bed.x + Math.cos(a) * d, z = bed.z + Math.sin(a) * d;
            if (!level.hasChunkAt(BlockPos.containing(x, bed.y, z))) continue;
            double y = groundAt(level, x, z, bed.y + (outside ? 3 : 0));
            if (Double.isNaN(y) || (outside ? Math.abs(y - bed.y) > 8 : Math.abs(y - (bed.y - 0.6)) > 0.3)) continue; // (indoors: on the floor, not up on the bed)
            Vec3 feet = new Vec3(x, y, z), eye = feet.add(0, 1.6, 0);
            if (outside && !level.canSeeSky(BlockPos.containing(eye))) continue;
            if (sees) {
                var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, bed.add(0, 0.35, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
                if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS && hit.getLocation().distanceTo(bed) > 1.3) continue;
            }
            double err = Math.abs(d - dist);
            if (err < bestErr) {
                bestErr = err;
                best = feet;
            }
        }
        return best;
    }

    private static boolean planSleep(ClientLevel level, BlockPos bedPos, int which, RandomSource r) {
        clear();
        treeAt = new Vec3(0, -10_000, 0); // (nothing to hide)
        drop = 0;
        blue = 0;
        Vec3 bed = new Vec3(bedPos.getX() + 0.5, bedPos.getY() + 0.6, bedPos.getZ() + 0.5);
        int night = (2 * 3600 + 40 * 60 + which * 17 * 60 + r.nextInt(600));
        Vec3 at = switch (which) {
            case 0 -> spotNear(level, bed, 26, 6, true, false, r);
            case 1 -> spotNear(level, bed, 15, 4, true, false, r);
            case 2 -> {
                Vec3 v = spotNear(level, bed, 4.5, 2.5, true, true, r);   // looking in at the window
                yield v != null ? v : spotNear(level, bed, 3.5, 1.5, false, true, r); // (no window: the doorway)
            }
            default -> spotNear(level, bed, 1.6, 0.4, false, true, r);
        };
        if (at == null) at = spotNear(level, bed, which < 2 ? 12 : 2.5, 3, false, false, r);
        if (at == null) return false;
        float face = yawTo(at, bed);
        if (which == 0) {
            // standing in the trees, the camera on your house, zoomed right in; it holds there
            for (int t = 0; t < 220; t++) {
                float sway = (float) Math.sin(t * 0.05) * 0.8f, zoomIn = ease(Mth.clamp(t / 60f, 0f, 1f));
                frame(at.add(0, 1.6 + 0.01 * Math.sin(t * 0.2), 0), face + sway, 4f + (float) Math.sin(t * 0.03) * 0.6f, 0f, 1f - 0.55f * zoomIn, at, 0, 0f, 1f, night);
            }
            CUES.put(150, TWIG);
        } else if (which == 1) {
            // walking up, slowly, a few steps, stopping, watching
            Vec3 to = at.add(bed.subtract(at).multiply(1, 0, 1).normalize().scale(4));
            double toY = groundAt(level, to.x, to.z, at.y + 2);
            if (!Double.isNaN(toY)) to = new Vec3(to.x, toY, to.z);
            else to = at;
            for (int t = 0; t < 90; t++) {
                float k = t / 90f;
                Vec3 p = at.lerp(to, k);
                frame(p.add(0, 1.6 + 0.04 * Math.sin(t * 0.6), 0), yawTo(p, bed) + (float) Math.sin(t * 0.3) * 1.5f, 5f, 0f, 0.85f, p, 1, 0f, 1f, night);
            }
            for (int t = 0; t < 150; t++) frame(to.add(0, 1.6, 0), yawTo(to, bed) + (float) Math.sin(t * 0.04), 6f, 0f, 0.8f - 0.15f * ease(Mth.clamp(t / 80f, 0f, 1f)), to, 0, 0f, 1f, night);
            CUES.put(170, TWIG);
        } else if (which == 2) {
            // at the glass: looking in at you; leaning closer; a tap
            Vec3 eye = at.add(0, 1.6, 0);
            double down = Math.toDegrees(Math.atan2(eye.y - bed.y, eye.subtract(bed).horizontalDistance()));
            for (int t = 0; t < 240; t++) {
                float lean = ease(Mth.clamp((t - 60) / 100f, 0f, 1f));
                Vec3 e = eye.add(bed.subtract(eye).multiply(1, 0, 1).normalize().scale(0.5 * lean));
                frame(e, face + (float) Math.sin(t * 0.05) * 0.6f, (float) down + (float) Math.sin(t * 0.07) * 0.5f, 0f, 1f - 0.3f * lean, at, 0,
                        t > 170 ? 0.15f : 0f, 1f, night);
            }
            CUES.put(175, TWIG);
            CUES.put(200, STATIC);
        } else {
            // beside the bed: it looks down at you a long while; then it's set down on its side, and he leans over you
            Vec3 eye = at.add(0, 2.9, 0); // (his height; stooped under a low ceiling)
            for (double h = 0.5; h <= 2.9; h += 0.1) {
                BlockPos p = BlockPos.containing(at.x, at.y + h + 0.15, at.z);
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                    eye = at.add(0, Math.max(1.6, h - 0.1), 0);
                    break;
                }
            }
            double down = Math.toDegrees(Math.atan2(eye.y - bed.y, Math.max(0.6, eye.subtract(bed).horizontalDistance())));
            for (int t = 0; t < 160; t++) {
                frame(eye.add(0, -0.03 * ease(Mth.clamp(t / 160f, 0f, 1f)), 0), face + (float) Math.sin(t * 0.03) * 0.4f, (float) down, 0f, 0.9f, at, 0,
                        t > 120 ? (t - 120) / 160f : 0f, 1f, night);
            }
            drop = EYE.size();
            CUES.put(drop + 4, FALL);
            CUES.put(drop + 40, STING);
            // set down on the floor, on its side, looking up at the bed
            // (back from the bed as far as the room allows, up to a block and a bit)
            Vec3 away = bed.subtract(at).multiply(1, 0, 1).normalize().scale(-1);
            double back = 0;
            while (back < 1.2 && level.getBlockState(BlockPos.containing(at.add(away.scale(back + 0.45)).add(0, 0.3, 0))).getCollisionShape(level,
                    BlockPos.containing(at.add(away.scale(back + 0.45)).add(0, 0.3, 0))).isEmpty()) back += 0.1;
            Vec3 low = at.add(away.scale(back)).add(0, 0.25, 0);
            for (int t = 0; t < 120; t++) {
                float k = ease(Mth.clamp(t / 8f, 0f, 1f));
                frame(eye.lerp(low, k), Mth.rotLerp(k, face, yawTo(low, bed)), (float) Mth.lerp(k, (float) down, -9f), 14f * k, 1f, at, 0, t > 36 ? Mth.clamp(0.12f + (t - 36) / 300f, 0f, 0.3f) : 0f, 1f, night);
            }
            // him, at the bedside, over you
            // (on the far side of the bed from where it lies, so it sees you both)
            Vec3 side = bed.add(at.subtract(bed).multiply(1, 0, 1).normalize().scale(-1.1));
            SEEN.add(new Seen(drop + 36, drop + 120, new Vec3(side.x, at.y, side.z), yawTo(side, bed)));
        }
        blue = EYE.size();
        for (int t = 0; t < 30; t++) frame(EYE.get(blue - 1), LOOK.get(blue - 1)[0], LOOK.get(blue - 1)[1], LOOK.get(blue - 1)[2], 1f, at, 0, 0f, 1f, night);
        length = EYE.size();
        if (drop == 0) drop = length; // (no drop: the breathing goes on to the end)
        return true;
    }

    private static void stop() {
        Minecraft mc = Minecraft.getInstance();
        playing = false;
        clear();
        hidePuppet(mc);
        hideSleeper(mc);
        if (lit && mc.player != null) mc.player.removeEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        lit = false;
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
    }

    // ================================================================ working out the tape

    private static void clear() {
        EYE.clear();
        LOOK.clear();
        GROUND.clear();
        ZOOM.clear();
        BAD.clear();
        DARK.clear();
        GAIT.clear();
        CLOCK.clear();
        SEEN.clear();
        LINES.clear();
        CUES.clear();
    }

    /** One more tick of tape. */
    private static void frame(Vec3 eye, float yaw, float pitch, float roll, float zoom, Vec3 feet, int gait, float bad, float dark, int clock) {
        EYE.add(eye);
        LOOK.add(new float[] {yaw, pitch, roll});
        ZOOM.add(zoom);
        GROUND.add(BlockPos.containing(feet.x, feet.y - 0.2, feet.z));
        GAIT.add(gait);
        BAD.add(bad);
        DARK.add(dark);
        CLOCK.add(clock + EYE.size() / 20);
    }

    private static void say(int at, int ticks, String text) {
        LINES.add(new Line(at, at + ticks, text));
    }

    /** The way to turn to face {@code to} from {@code from}. */
    private static float yawTo(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - from.x), to.z - from.z));
    }

    /**
     * The whole tape, in three parts. Dusk: someone lost in the woods, walking, filming; they stop, and zoom in on a
     * pale tree a long way off, and for a moment someone's standing by it. Cut. Night, hours later: they stand listening;
     * something behind them; they turn the camera round, and after a while he's there. They run (for the tree; they
     * don't know what it is), look back once, reach it, turn round. The camera's dropped.
     */
    private static boolean plan(ClientLevel level, BlockPos tree, RandomSource r) {
        treeAt = Vec3.atBottomCenterOf(tree);
        clear();
        // where it ends: a couple of steps out from the foot of the tree
        double ang = r.nextDouble() * Math.PI * 2;
        Vec3 end = null;
        for (int i = 0; i < 12 && end == null; i++, ang += 0.6) {
            double x = tree.getX() + 0.5 + Math.cos(ang) * 2.6, z = tree.getZ() + 0.5 + Math.sin(ang) * 2.6;
            double y = groundAt(level, x, z, tree.getY());
            if (!Double.isNaN(y)) end = new Vec3(x, y, z);
        }
        if (end == null) return false;
        // where it starts: forty-odd blocks out
        Vec3 start = null;
        for (int i = 0; i < 40 && start == null; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = (i < 20 ? 40 : 18) + r.nextDouble() * 10;
            double x = end.x + Math.cos(a) * d, z = end.z + Math.sin(a) * d;
            if (!level.hasChunkAt(BlockPos.containing(x, end.y, z))) continue;
            double y = groundAt(level, x, z, end.y);
            if (!Double.isNaN(y) && Math.abs(y - end.y) < 9) start = new Vec3(x, y, z);
        }
        if (start == null) return false;
        // the way from there to the tree, a quarter of a block at a time, weaving a little, around whatever's in the way
        List<Vec3> feet = new ArrayList<>();
        List<Float> heading = new ArrayList<>();
        Vec3 p = start, dir = end.subtract(start).multiply(1, 0, 1).normalize();
        double weave = r.nextDouble() * 10, speed = 0.25;
        for (int t = 0; t < 420 && p.distanceTo(end) > 1.0; t++) {
            Vec3 want = end.subtract(p).multiply(1, 0, 1).normalize().yRot((float) (0.3 * Math.sin(t * 0.11 + weave)));
            dir = dir.add(want.subtract(dir).scale(0.3)).normalize();
            if (blocked(level, p, dir)) {
                for (float turn : new float[] {0.6f, -0.6f, 1.2f, -1.2f, 1.9f, -1.9f}) {
                    Vec3 d = dir.yRot(turn);
                    if (!blocked(level, p, d)) {
                        dir = d;
                        break;
                    }
                }
            }
            double nx = p.x + dir.x * speed, nz = p.z + dir.z * speed;
            double gy = groundAt(level, nx, nz, p.y);
            if (Double.isNaN(gy) || gy - p.y > 1.1) {
                dir = dir.yRot(r.nextBoolean() ? 1.3f : -1.3f); // a wall, or a drop: off another way
                gy = p.y;
                nx = p.x;
                nz = p.z;
            }
            p = new Vec3(nx, p.y + (gy - p.y) * (gy > p.y ? 0.6 : 0.45), nz);
            feet.add(p);
            heading.add((float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
        }
        if (feet.size() < 60) return false;
        int n = feet.size(), mid = (int) (n * 0.45);
        String[] openers = {"\"day three. still can't find the trail.\"", "\"okay. i think i'm lost.\"", "\"if anyone finds this, i came in from the north road.\"",
                "\"filming so i can find my way back.\"", "\"nobody's answered in two days.\""};

        // ---------------- part one, dusk: walking, looking about; the tree, far off; someone by it
        int dusk = 18 * 3600 + 40 * 60 + r.nextInt(900);
        int walk = Math.min(120, (int) (mid * 0.6 / 0.44));
        float look0 = r.nextFloat() * 6f;
        Vec3 at = feet.get(0);
        float yawNow = heading.get(0);
        say(12, 60, openers[r.nextInt(openers.length)]);
        for (int t = 0; t < walk; t++) {
            double along = t * 0.44;
            int i = Math.min((int) along, n - 2);
            at = feet.get(i).lerp(feet.get(i + 1), along - (int) along);
            yawNow += Mth.wrapDegrees(heading.get(i) - yawNow) * 0.2f;
            double stride = t * 0.11 / 0.7 * Math.PI;
            // an easy look to one side and the other, and once up into the branches
            float up = t > walk * 0.45f && t < walk * 0.75f ? (float) Math.sin((t - walk * 0.45f) / (walk * 0.3f) * Math.PI) : 0f;
            float yaw = yawNow + 42f * (float) Math.sin(t * 0.05 + look0) + (float) (Math.sin(stride * 0.5) * 1.2);
            float pitch = 6f - 34f * up + (float) (Math.abs(Math.sin(stride)) * 1.2);
            frame(at.add(0, 1.5 + 0.03 * Math.abs(Math.sin(stride)), 0), yaw, pitch, (float) (Math.sin(stride * 0.5) * 1.2), 1f, at, 1, 0f, 0f, dusk);
        }
        // they stop: something pale between the trees, a long way off. the lens goes in on it
        Vec3 eyeA = at.add(0, 1.5, 0);
        Vec3 crown = treeAt.add(0, 5.5, 0);
        float toTree = yawTo(eyeA, crown);
        float pitchTree = (float) -Math.toDegrees(Math.atan2(crown.y - eyeA.y, crown.subtract(eyeA).horizontalDistance()));
        float from = LOOK.get(LOOK.size() - 1)[0];
        Vec3 side = Vec3.directionFromRotation(0, toTree + 90f);
        double by = groundAt(level, treeAt.x + side.x * 2.2, treeAt.z + side.z * 2.2, treeAt.y);
        Vec3 beside = new Vec3(treeAt.x + side.x * 2.2, Double.isNaN(by) ? treeAt.y : by, treeAt.z + side.z * 2.2);
        int stopA = EYE.size();
        say(stopA + 14, 46, "\"...what is that?\"");
        for (int t = 0; t < 150; t++) {
            float turn = ease(Mth.clamp(t / 22f, 0f, 1f));
            float in = ease(Mth.clamp((t - 26) / 24f, 0f, 1f)) * (1f - ease(Mth.clamp((t - 128) / 12f, 0f, 1f)));
            boolean there = t >= 78 && t < 96; // (a second or so; then nobody)
            float shake = (r.nextFloat() - 0.5f) * (0.5f + 1.1f * in);
            float low = ease(Mth.clamp((t - 128) / 14f, 0f, 1f)); // the camera comes down, after
            frame(eyeA.add(0, 0.015 * Math.sin(t * 0.35), 0), from + Mth.wrapDegrees(toTree - from) * turn + shake,
                    6f + (pitchTree - 6f) * turn + 22f * low + shake * 0.6f, shake * 0.4f,
                    1f - 0.6f * in, at, 0, there ? 0.22f : 0f, 0f, dusk);
        }
        SEEN.add(new Seen(stopA + 78, stopA + 96, beside, yawTo(beside, eyeA)));
        CUES.put(stopA + 78, STATIC);
        say(stopA + 100, 44, "\"there's someone standing by it.\"");

        // ---------------- cut: hours later, dark
        int cut = EYE.size();
        Vec3 here = feet.get(mid);
        float ahead = heading.get(mid);
        Vec3 eyeB = here.add(0, 1.5, 0);
        int night = 23 * 3600 + 20 * 60 + r.nextInt(1500);
        for (int t = 0; t < 9; t++) frame(t < 4 ? eyeA : eyeB, t < 4 ? toTree : ahead, 20f, 0f, 1f, here, 0, 1f, t < 4 ? 0f : 1f, t < 4 ? dusk : night - (cut + 9) / 20);
        CUES.put(cut, CUT);
        night -= (cut + 9) / 20; // (the clock starts again from here)

        // ---------------- part two, night: listening; something behind; the camera goes round; he's there
        int b0 = EYE.size();
        Vec3 behind = feet.get(Math.max(0, mid - 52)); // back the way they came
        double hy = groundAt(level, behind.x, behind.z, behind.y);
        Vec3 himB = new Vec3(behind.x, Double.isNaN(hy) ? behind.y : hy, behind.z);
        float back = yawTo(eyeB, himB.add(0, 2.2, 0));
        float pitchHim = (float) -Math.toDegrees(Math.atan2(himB.y + 2.6 - eyeB.y, himB.subtract(eyeB).horizontalDistance()));
        say(b0 + 10, 56, "\"it's been behind me since it got dark.\"");
        say(b0 + 78, 34, "\"who's there?\"");
        say(b0 + 150, 30, "\"no. no no no.\"");
        CUES.put(b0 + 62, TWIG);
        CUES.put(b0 + 128, STING);
        CUES.put(b0 + 126, STATIC);
        for (int t = 0; t < 196; t++) {
            float round = ease(Mth.clamp((t - 64) / 7f, 0f, 1f)) * (1f - ease(Mth.clamp((t - 182) / 8f, 0f, 1f)));
            boolean there = t >= 126;
            float in = ease(Mth.clamp((t - 134) / 14f, 0f, 1f)) * (1f - ease(Mth.clamp((t - 176) / 6f, 0f, 1f)));
            float breath = (float) Math.sin(t * 0.22);
            float shake = (r.nextFloat() - 0.5f) * (0.6f + (there ? 2.4f : t > 62 ? 1.2f : 0f));
            float pan = t < 64 ? 30f * (float) Math.sin(t * 0.06) : 0f;
            float search = t > 72 && t < 126 ? 14f * (float) Math.sin((t - 72) * 0.09) : 0f; // the lamp goes over the trees, looking
            frame(eyeB.add(0, 0.02 * breath, 0), ahead + pan + Mth.wrapDegrees(back - ahead) * round + search * (1f - in) + shake,
                    4f + breath * 0.8f + (pitchHim - 4f) * round * (there ? 1f : 0.3f) + shake * 0.6f, shake * 0.5f, 1f - 0.42f * in,
                    here, 0, there ? Mth.clamp(0.16f + (t - 126) / 160f, 0f, 0.45f) : 0f, 1f, night);
        }
        SEEN.add(new Seen(b0 + 126, b0 + 196, himB, yawTo(himB, eyeB)));
        CUES.put(b0 + 184, GASP);

        // ---------------- part three: they run. one look back (he's nearer). the tree. he's already there
        List<Vec3> run = feet.subList(mid, n);
        List<Float> runHeading = heading.subList(mid, n);
        int c0 = EYE.size(), glance = (int) (run.size() * 0.5);
        Vec3 nearer = feet.get(Math.max(0, mid + glance - 34));
        SEEN.add(new Seen(c0 + glance + 3, c0 + glance + 18, nearer, yawTo(nearer, run.get(glance))));
        double travelled = 0;
        Vec3 prev = run.get(0);
        yawNow = ahead;
        for (int t = 0; t < run.size(); t++) {
            Vec3 f = run.get(t);
            travelled += f.distanceTo(prev);
            prev = f;
            double stride = travelled / 0.95 * Math.PI;
            yawNow += Mth.wrapDegrees(runHeading.get(t) - yawNow) * 0.35f;
            float over = glanceAt(t, glance);
            float yaw = yawNow + Mth.wrapDegrees(yawTo(f, nearer) - yawNow) * over + (float) (Math.sin(stride * 0.5) * 2.5);
            float pitch = 5f - 5f * over + (float) (Math.abs(Math.sin(stride)) * 3.0) + (r.nextFloat() - 0.5f) * 1.5f;
            float roll = (float) (Math.sin(stride * 0.5) * 3.0) + (r.nextFloat() - 0.5f);
            Vec3 sideways = Vec3.directionFromRotation(0, yawNow + 90f);
            boolean seen = t >= glance + 3 && t <= glance + 18;
            frame(f.add(0, 1.5 + 0.07 * Math.abs(Math.sin(stride)), 0).add(sideways.scale(0.05 * Math.sin(stride * 0.5))), yaw, pitch, roll, 1f,
                    f, 2, seen ? 0.2f : 0f, 1f, night);
        }
        Vec3 last = run.get(run.size() - 1);
        // where he's waiting: right behind them when they turn round (between them and the way they came)
        Vec3 way = run.get(Math.max(0, run.size() - 12)).subtract(last).multiply(1, 0, 1).normalize();
        double wy = groundAt(level, last.x + way.x * 3.2, last.z + way.z * 3.2, last.y);
        Vec3 him = new Vec3(last.x + way.x * 3.2, Double.isNaN(wy) ? last.y : wy, last.z + way.z * 3.2);
        finale(last, yawNow, him, r, night);
        return true;
    }

    /** Nowhere to run (a cave, under water): just the end of it, right here. They turn, and he's there. */
    private static boolean planHere(ClientLevel level, Vec3 at, RandomSource r) {
        treeAt = at;
        clear();
        double y = groundAt(level, at.x, at.z, at.y);
        Vec3 p = new Vec3(at.x, Double.isNaN(y) ? at.y : y, at.z);
        float yaw = r.nextFloat() * 360f;
        int night = 23 * 3600 + 20 * 60 + r.nextInt(1500);
        say(4, 40, "\"it's been behind me since it got dark.\"");
        for (int i = 0; i < 50; i++) {
            float breath = (float) Math.sin(i * 0.22);
            frame(p.add(0, 1.5 + 0.02 * breath, 0), yaw + 20f * (float) Math.sin(i * 0.07), 4f + breath, 0f, 1f, p, 0, 0f, 1f, night);
        }
        finale(p, yaw, p.add(Vec3.directionFromRotation(0, yaw + 180f).scale(3.2)), r, night);
        return true;
    }

    /**
     * How it ends, standing at {@code last} facing {@code face}: they stop, out of breath; turn round; he's there, right
     * in front of them; the camera comes up, slowly, to where his face should be; it shakes; it drops, and lies on its
     * side in the leaves. He comes and stands over it. The tape runs out.
     */
    private static void finale(Vec3 last, float face, Vec3 him, RandomSource r, int clock) {
        int e0 = EYE.size();
        float turnTo = yawTo(last, him), himYaw = yawTo(him, last);
        float turn = Mth.wrapDegrees(turnTo - face);
        double up = Math.toDegrees(Math.atan2(him.y + 3.05 - (last.y + 1.5), him.subtract(last).horizontalDistance()));
        CUES.put(e0 + 2, GASP);
        CUES.put(e0 + 24, ARRIVES);
        CUES.put(e0 + 38, STING);
        say(e0 + 4, 18, "\"okay. okay. i think i lost—\"");
        for (int t = 0; t < 54; t++) {
            float k = ease(Mth.clamp((t - 18) / 9f, 0f, 1f)), lift = ease(Mth.clamp((t - 31) / 12f, 0f, 1f));
            double heave = 0.05 * Math.sin(t * 0.5) * (1 - k * 0.5);
            float tremble = (r.nextFloat() - 0.5f) * (1.5f + 2.5f * lift) * k;
            frame(last.add(0, 1.5 + heave, 0), face + turn * k + tremble, 14f - 12f * k - (float) up * lift + tremble * 0.7f,
                    (r.nextFloat() - 0.5f) * 3f * k, 1f - 0.16f * lift, last, 0, t >= 22 ? Mth.clamp(0.12f + (t - 22) / 70f, 0f, 0.4f) : 0f, 1f, clock);
        }
        SEEN.add(new Seen(e0 + 20, e0 + 54 + 34, him, himYaw));
        drop = EYE.size();
        CUES.put(drop + 7, FALL);
        CUES.put(drop + 30, STATIC);
        // it falls from their hand: tumbling down onto its side in the leaves, still pointed (more or less) at him
        float lieYaw = turnTo + 18f;
        Vec3 lying = last.add(0, 0.14, 0).add(Vec3.directionFromRotation(0, lieYaw).scale(0.3));
        for (int t = 0; t < 84; t++) {
            float k = ease(Mth.clamp(t / 7f, 0f, 1f));
            float bounce = t >= 7 && t < 12 ? (float) Math.sin((t - 7) / 5f * Math.PI) * 0.06f : 0f;
            frame(last.add(0, 1.5 - 1.36 * k + bounce, 0).add(Vec3.directionFromRotation(0, lieYaw).scale(0.3 * k)), turnTo + 18f * k,
                    -4f + 16f * k - 20f * (1 - k) * k, 84f * k, 1f, last, 0, t >= 10 ? Mth.clamp(0.45f + (t - 10) / 60f, 0f, 1f) : 0.4f, 1f, clock);
        }
        // and he comes to stand over it
        Vec3 over = lying.add(him.subtract(lying).multiply(1, 0, 1).normalize().scale(1.1));
        SEEN.add(new Seen(drop + 34, drop + 84, new Vec3(over.x, him.y, over.z), himYaw));
        blue = EYE.size();
        for (int t = 0; t < 34; t++) frame(EYE.get(blue - 1), LOOK.get(blue - 1)[0], LOOK.get(blue - 1)[1], LOOK.get(blue - 1)[2], 1f, last, 0, 0f, 1f, clock);
        length = EYE.size();
    }

    /** 0..1: how far round they've turned to look back, {@code t} ticks in (a look that starts at {@code at}). */
    private static float glanceAt(int t, int at) {
        int s = t - at;
        if (s < 0 || s > 26) return 0f;
        return s < 7 ? ease(s / 7f) : s < 19 ? 1f : ease(1f - (s - 19) / 7f);
    }

    private static float ease(float x) {
        return x * x * (3f - 2f * x);
    }

    /** Something solid in the way of running on along {@code dir} (at the knees or the head). */
    private static boolean blocked(ClientLevel level, Vec3 p, Vec3 dir) {
        for (double h : new double[] {0.5, 1.5}) {
            BlockPos b = BlockPos.containing(p.x + dir.x * 0.75, p.y + h, p.z + dir.z * 0.75);
            if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) return true;
        }
        return false;
    }

    /** The top of the ground at {@code (x, z)} near height {@code around}, with room to stand on it; NaN if there's none. */
    private static double groundAt(ClientLevel level, double x, double z, double around) {
        int top = Mth.floor(around) + 2;
        for (int y = top; y > top - 8; y--) {
            BlockPos at = BlockPos.containing(x, y, z);
            BlockState below = level.getBlockState(at.below());
            var shape = below.getCollisionShape(level, at.below());
            if (shape.isEmpty() || !below.getFluidState().isEmpty()) continue;
            if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) continue;
            if (!level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) continue;
            if (!level.getBlockState(at).getFluidState().isEmpty()) continue;
            return at.getY() - 1 + shape.max(Direction.Axis.Y);
        }
        return Double.NaN;
    }

    // ================================================================ playing it

    public static void onClientTick(ClientTickEvent.Post event) {
        if (!playing) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            stop();
            return;
        }
        if (mc.isPaused()) return;
        tick++;
        if (tick >= length) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 0.7f, 0.4f));
            stop();
            return;
        }
        // what the tape hears: feet in the leaves, breath
        int gait = GAIT.get(tick);
        if (gait > 0 && tick % (gait == 2 ? 3 : 7) == 0) {
            BlockState under = mc.level.getBlockState(GROUND.get(tick));
            SoundEvent step = under.isAir() ? SoundEvents.GRASS_STEP : under.getSoundType().getStepSound();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(step, 0.85f + RAND.nextFloat() * 0.3f, gait == 2 ? 0.32f : 0.16f));
        }
        if (tick < drop && (gait == 2 ? tick % 22 == 1 : DARK.get(tick) > 0.5f && tick % 46 == 5)) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.BREATH.get(), 1.15f + RAND.nextFloat() * 0.15f, gait == 2 ? 0.8f : 0.4f));
        }
        Integer cue = CUES.get(tick);
        if (cue != null) {
            var sounds = mc.getSoundManager();
            switch (cue) {
                case TWIG -> sounds.play(SimpleSoundInstance.forUI(ModSounds.TWIG.get(), 0.9f, 1.0f));
                case STING -> sounds.play(SimpleSoundInstance.forUI(ModSounds.SIGHTING_STING.get(), 1.0f, 0.9f));
                case ARRIVES -> {
                    sounds.play(SimpleSoundInstance.forUI(ModSounds.TELEPORT.get(), 0.8f, 1.0f));
                    sounds.play(SimpleSoundInstance.forUI(ModSounds.TV_STATIC.get(), 1.0f, 0.7f));
                }
                case CUT -> sounds.play(SimpleSoundInstance.forUI(ModSounds.TV_STATIC.get(), 1.3f, 0.8f));
                case STATIC -> sounds.play(SimpleSoundInstance.forUI(ModSounds.TV_STATIC.get(), 0.8f, 0.6f));
                case GASP -> sounds.play(SimpleSoundInstance.forUI(ModSounds.BREATH.get(), 1.3f, 0.9f));
                case FALL -> {
                    BlockState under = mc.level.getBlockState(GROUND.get(tick));
                    sounds.play(SimpleSoundInstance.forUI(under.isAir() ? SoundEvents.GRASS_FALL : under.getSoundType().getFallSound(), 0.6f, 1.0f));
                }
                default -> { }
            }
        }
        // him, whenever he's in the picture
        Seen now = null;
        for (Seen seen : SEEN) if (tick >= seen.from() && tick < seen.to() && tick < blue) now = seen;
        if (now != null) showPuppet(mc, now.at(), now.yaw());
        else hidePuppet(mc);
    }

    private static void showPuppet(Minecraft mc, Vec3 at, float yaw) {
        if (puppet == null || puppet.level() != mc.level) {
            puppet = ModEntities.FACELESS.get().create(mc.level);
            if (puppet == null) return;
            puppet.setId(PUPPET_ID);
            puppet.setSilent(true);
            puppet.setNoGravity(true);
            mc.level.addEntity(puppet);
        }
        puppet.moveTo(at.x, at.y, at.z, yaw, 0f);
        puppet.setYHeadRot(yaw);
        puppet.setYBodyRot(yaw);
        puppet.yBodyRotO = yaw;
        puppet.yHeadRotO = yaw;
        puppet.setOldPosAndRot();
    }

    private static void hidePuppet(Minecraft mc) {
        if (puppet == null) return;
        if (mc.level != null && puppet.level() == mc.level) mc.level.removeEntity(PUPPET_ID, Entity.RemovalReason.DISCARDED);
        puppet = null;
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (playing) stop();
        puppet = null;
        sleeper = null;
    }

    private static float[] lookNow(float partial) {
        int i = Math.min(tick, LOOK.size() - 1), j = Math.min(tick + 1, LOOK.size() - 1);
        float[] a = LOOK.get(i), b = LOOK.get(j);
        return new float[] {a[0] + Mth.wrapDegrees(b[0] - a[0]) * partial, Mth.lerp(partial, a[1], b[1]), Mth.lerp(partial, a[2], b[2])};
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!playing || EYE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson()) mc.options.setCameraType(CameraType.FIRST_PERSON);
        float partial = (float) event.getPartialTick();
        float[] look = lookNow(partial);
        float shake = breakup() * 2.2f;
        event.setYaw(look[0] + (RAND.nextFloat() - 0.5f) * shake);
        event.setPitch(look[1] + (RAND.nextFloat() - 0.5f) * shake);
        event.setRoll(look[2]);
        int i = Math.min(tick, EYE.size() - 1), j = Math.min(tick + 1, EYE.size() - 1);
        camPos = EYE.get(i).lerp(EYE.get(j), partial);
    }

    /** (The game puts the camera in place after the angles; this comes right after.) */
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!playing || !event.usedConfiguredFov()) return;
        try {
            SET_POSITION.invoke(event.getCamera(), camPos);
        } catch (ReflectiveOperationException e) {
            Faceless.LOGGER.warn("Footage camera", e);
            stop();
            return;
        }
        // a cheap lens: how far it's zoomed in just now
        int i = Math.min(tick, ZOOM.size() - 1), j = Math.min(tick + 1, ZOOM.size() - 1);
        float zoom = ZOOM.isEmpty() ? 1f : Mth.lerp((float) event.getPartialTick(), ZOOM.get(i), ZOOM.get(j));
        event.setFOV(Math.min(event.getFOV(), 64.0) * zoom);
    }

    /** How dark it is on the tape just now: 0 at dusk, 1 at night. */
    private static float dark() {
        return DARK.isEmpty() ? 1f : DARK.get(Math.min(tick, DARK.size() - 1));
    }

    /** It's dusk and then night on the tape (whenever you watch it), and the woods close in. */
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!playing) return;
        event.setNearPlaneDistance(0f);
        event.setFarPlaneDistance(Mth.lerp(dark(), 96f, 42f));
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!playing) return;
        float d = dark();
        event.setRed(Mth.lerp(d, 0.30f, 0.01f));
        event.setGreen(Mth.lerp(d, 0.33f, 0.03f));
        event.setBlue(Mth.lerp(d, 0.34f, 0.015f));
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (playing) event.setCanceled(true);
    }

    public static void onHighlight(RenderHighlightEvent.Block event) {
        if (playing) event.setCanceled(true);
    }

    /** Only the tape on screen. */
    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (playing && !event.getName().equals(Faceless.id("camcorder"))) event.setCanceled(true);
    }

    /** You stand there watching it. */
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!playing) return;
        Input in = event.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    // ================================================================ what's on screen

    /** Darker toward the edges of the picture (as far as the camcorder's lamp doesn't reach), {@code strength} at the very edge. */
    private static void vignette(GuiGraphics g, int w, int h, float strength) {
        int bands = 14;
        float rx = w * 0.42f, ry = h * 0.42f;
        for (int k = 0; k < bands; k++) {
            float t = (k + 1f) / bands; // 0 inner .. 1 the edge
            int a = (int) (255 * strength * t * t / bands * 3.6f);
            int x0 = (int) (w / 2f - rx * (0.55f + 0.45f * t)), x1 = (int) (w / 2f + rx * (0.55f + 0.45f * t));
            int y0 = (int) (h / 2f - ry * (0.55f + 0.45f * t)), y1 = (int) (h / 2f + ry * (0.55f + 0.45f * t));
            int c = Math.min(255, a) << 24;
            // everything outside this ring's rectangle
            g.fill(0, 0, w, Math.max(0, y0), c);
            g.fill(0, Math.min(h, y1), w, h, c);
            g.fill(0, Math.max(0, y0), Math.max(0, x0), Math.min(h, y1), c);
            g.fill(Math.min(w, x1), Math.max(0, y0), w, Math.min(h, y1), c);
        }
    }

    /** The tape as the camcorder shows it: dark, green, grainy; PLAY and the date it was taped; then blue. */
    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth(), h = g.guiHeight();
        var font = mc.font;
        if (tick >= blue) {
            // the tape's run out
            g.fill(0, 0, w, h, 0xFF1428B4);
            String stop = "STOP ■";
            g.drawString(font, stop, w / 2 - font.width(stop) / 2, h / 2 - 4, 0xFFE8ECFF, false);
            return;
        }
        float bad = breakup();
        // night, through a cheap lens with its little lamp: green, bright in the middle, dark round the edges
        float d = dark();
        g.fill(0, 0, w, h, (int) Mth.lerp(d, 0x40, 0x58) << 24);          // dim at dusk; at night only what the lamp reaches
        g.fill(0, 0, w, h, ((int) Mth.lerp(d, 0x14, 0x34) << 24) | 0x16581E); // the lamp's green, once it's on
        vignette(g, w, h, Mth.lerp(d, 0.45f, 0.82f));
        for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x22000000);
        StaticEffect.drawNoise(g, 0.07f + 0.55f * bad * bad);
        int b = Math.max(12, w / 30);
        g.fill(0, 0, w, b, 0xCC000000);
        g.fill(0, h - b, w, h, 0xCC000000);
        g.fill(0, 0, b, h, 0xCC000000);
        g.fill(w - b, 0, w, h, 0xCC000000);
        // the picture tears and rolls when he's in it
        int tears = Math.round(bad * bad * 7);
        for (int i = 0; i < tears; i++) {
            int y = RAND.nextInt(h), th = 1 + RAND.nextInt(3 + Math.round(bad * 8));
            g.fill(0, y, w, y + th, RAND.nextBoolean() ? 0x60D8FFD8 : 0x99000000);
        }
        int jx = bad > 0.3f && RAND.nextInt(3) == 0 ? RAND.nextInt(7) - 3 : 0;
        g.drawString(font, "PLAY ▶", b + 8 + jx, b + 7, 0xFFE8F0E8, false);
        g.drawString(font, "SP", w - b - 8 - font.width("SP"), b + 7, 0xFFE8F0E8, false);
        // the date and time it was taped (counting on)
        int secs = CLOCK.isEmpty() ? 0 : CLOCK.get(Math.min(tick, CLOCK.size() - 1));
        int hour = (secs / 3600) % 24;
        String time = String.format("%s  %d:%02d:%02d %s", stamp, hour % 12 == 0 ? 12 : hour % 12, (secs / 60) % 60, secs % 60, hour >= 12 ? "PM" : "AM");
        g.drawString(font, time, w - b - 8 - font.width(time) + jx, h - b - 14, 0xFFE8F0E8, false);
        // what they said (the tape's sound is poor: it's written under the picture)
        for (Line line : LINES) {
            if (tick < line.from() || tick >= line.to()) continue;
            int lw = font.width(line.text());
            g.fill(w / 2 - lw / 2 - 4, h - b - 34, w / 2 + lw / 2 + 4, h - b - 21, 0x70000000);
            g.drawString(font, line.text(), w / 2 - lw / 2 + jx, h - b - 31, 0xFFF4F4E8, false);
        }
        String counter = String.format("%d:%02d:%02d", 0, (tick / 20) / 60, (tick / 20) % 60);
        g.drawString(font, counter, b + 8 + jx, h - b - 14, 0xFFE8F0E8, false);
    }
}
