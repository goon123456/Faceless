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
 * A dead man's tape. The first time anyone looks through the camcorder found under his tree, it plays what it saw last:
 * your view leaves your eyes and runs, through these same woods, toward that tree. The picture jolts with every stride,
 * there's panting, and now and then a look back over the shoulder (once, far back between the trees, he's standing
 * there). At the tree they stop, and turn round, and he's right there. The camera hits the ground and lies there on its
 * side. The tape runs out to blue. After that, it's just a camcorder.
 *
 * <p>All of it worked out here from where the tree is (and a number the server sends, so it's the same run however many
 * times it's told): a path in from thirty-odd blocks out, around the trunks in the way; where the camera is each tick,
 * which way it looks. He's only a stand-in drawn for you; nothing in the world moves.
 */
public final class FootageReplay {
    private FootageReplay() {}

    private static final Method SET_POSITION = ObfuscationReflectionHelper.findMethod(Camera.class, "setPosition", Vec3.class);
    /** Its puppet's id in your world (well away from any the server hands out). */
    private static final int PUPPET_ID = -771_771;
    private static final RandomSource RAND = RandomSource.create();

    private static boolean playing;
    private static int tick;
    /** Each tick: where the camera is, where it looks, how far it's tipped over. */
    private static final List<Vec3> EYE = new ArrayList<>();
    private static final List<float[]> LOOK = new ArrayList<>();
    /** When they stop running (and turn), and when the camera drops, and when the tape runs out. */
    private static int runEnd, drop, blue, length;
    /** Where he stands at the end, and which way he faces; and where he's glimpsed, far back, and when. */
    private static Vec3 him = Vec3.ZERO, glimpse;
    private static float himYaw, glimpseYaw;
    private static int glimpseFrom = -1, glimpseTo = -1;
    /** The ground they ran on (for the sound of each step), every tick. */
    private static final List<BlockPos> GROUND = new ArrayList<>();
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
        if (!playing) return 0f;
        if (tick >= drop + 10 && tick < blue) return Mth.clamp(0.45f + (tick - drop - 10) / 60f, 0f, 1f);
        if (tick >= runEnd + 8 && tick < blue) return Mth.clamp(0.12f + (tick - runEnd - 8) / 70f, 0f, 0.4f);
        if (glimpse != null && tick >= glimpseFrom && tick <= glimpseTo) return 0.18f;
        return 0f;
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
        savedCamera = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen != null) mc.setScreen(null);
        // the date it was taped, as an old camcorder stamps it
        String[] months = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
        stamp = months[r.nextInt(12)] + " " + (1 + r.nextInt(28)) + " " + (2007 + r.nextInt(6));
        Faceless.LOGGER.debug("Footage: {} ticks, {} running", length, runEnd);
    }

    private static void stop() {
        Minecraft mc = Minecraft.getInstance();
        playing = false;
        EYE.clear();
        LOOK.clear();
        GROUND.clear();
        hidePuppet(mc);
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
    }

    // ================================================================ working out the run

    private static boolean plan(ClientLevel level, BlockPos tree, RandomSource r) {
        treeAt = Vec3.atBottomCenterOf(tree);
        EYE.clear();
        LOOK.clear();
        GROUND.clear();
        // where it ends: a couple of steps out from the foot of the tree
        double ang = r.nextDouble() * Math.PI * 2;
        Vec3 end = null;
        for (int i = 0; i < 12 && end == null; i++, ang += 0.6) {
            double x = tree.getX() + 0.5 + Math.cos(ang) * 2.6, z = tree.getZ() + 0.5 + Math.sin(ang) * 2.6;
            double y = groundAt(level, x, z, tree.getY());
            if (!Double.isNaN(y)) end = new Vec3(x, y, z);
        }
        if (end == null) return false;
        // where it starts: thirty-odd blocks out, somewhere to run in from
        Vec3 start = null;
        for (int i = 0; i < 40 && start == null; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = (i < 20 ? 34 : 16) + r.nextDouble() * 10;
            double x = end.x + Math.cos(a) * d, z = end.z + Math.sin(a) * d;
            if (!level.hasChunkAt(BlockPos.containing(x, end.y, z))) continue;
            double y = groundAt(level, x, z, end.y);
            if (!Double.isNaN(y) && Math.abs(y - end.y) < 9) start = new Vec3(x, y, z);
        }
        if (start == null) return false;
        // run it: toward the tree, weaving a little, around whatever's in the way
        List<Vec3> feet = new ArrayList<>();
        List<Float> heading = new ArrayList<>();
        Vec3 p = start, dir = end.subtract(start).multiply(1, 0, 1).normalize();
        double weave = r.nextDouble() * 10, speed = 0.25;
        for (int t = 0; t < 360 && p.distanceTo(end) > 1.0; t++) {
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
        runEnd = feet.size();
        // where he's waiting: right behind them when they turn round (between them and the way they came)
        Vec3 last = feet.get(runEnd - 1);
        Vec3 back = feet.get(Math.max(0, runEnd - 12)).subtract(last).multiply(1, 0, 1).normalize();
        double hy = groundAt(level, last.x + back.x * 3.2, last.z + back.z * 3.2, last.y);
        him = new Vec3(last.x + back.x * 3.2, Double.isNaN(hy) ? last.y : hy, last.z + back.z * 3.2);
        himYaw = (float) Math.toDegrees(Math.atan2(back.x, -back.z));
        // and once, far back, as they look over their shoulder
        int g2 = (int) (runEnd * 0.62);
        int behind = Math.max(0, g2 - 55);
        glimpse = feet.get(behind);
        Vec3 toward = feet.get(g2).subtract(glimpse).multiply(1, 0, 1);
        glimpseYaw = (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
        glimpseFrom = g2 + 3;
        glimpseTo = g2 + 17;
        film(level, feet, heading, r, (int) (runEnd * 0.28), g2);
        return true;
    }

    /** Nowhere to run: they're found right here, turn, and he's there. */
    private static boolean planHere(ClientLevel level, Vec3 at, RandomSource r) {
        treeAt = at;
        EYE.clear();
        LOOK.clear();
        GROUND.clear();
        double y = groundAt(level, at.x, at.z, at.y);
        Vec3 p = new Vec3(at.x, Double.isNaN(y) ? at.y : y, at.z);
        float yaw = r.nextFloat() * 360f;
        List<Vec3> feet = new ArrayList<>();
        List<Float> heading = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            feet.add(p);
            heading.add(yaw);
        }
        runEnd = feet.size();
        Vec3 back = Vec3.directionFromRotation(0, yaw + 180f);
        him = p.add(back.scale(3.2));
        himYaw = yaw;
        glimpse = null;
        glimpseFrom = glimpseTo = -1;
        film(level, feet, heading, r, -100, -100);
        return true;
    }

    /**
     * Where the camera is and looks each tick: held in a running hand (jolting with each stride, swinging a little),
     * looking ahead and down at the ground; two looks back over the shoulder; then the stop, the turn, him, the drop.
     */
    private static void film(ClientLevel level, List<Vec3> feet, List<Float> heading, RandomSource r, int glance1, int glance2) {
        double travelled = 0;
        Vec3 prev = feet.get(0);
        float yawNow = heading.get(0);
        for (int t = 0; t < feet.size(); t++) {
            Vec3 f = feet.get(t);
            travelled += f.distanceTo(prev);
            prev = f;
            double stride = travelled / 0.95 * Math.PI;
            float target = heading.get(t);
            yawNow += Mth.wrapDegrees(target - yawNow) * 0.35f;
            // a look back over the shoulder: round, a moment, back again (the first at nothing; the second, at him)
            float back1 = glanceAt(t, glance1), back2 = glanceAt(t, glance2), back = Math.max(back1, back2);
            float atHim = glimpse == null ? yawNow - 150f
                    : (float) Math.toDegrees(Math.atan2(-(glimpse.x - f.x), glimpse.z - f.z));
            float yaw = yawNow + 150f * back1 + Mth.wrapDegrees(atHim - yawNow) * back2 + (float) (Math.sin(stride * 0.5) * 2.5);
            float pitch = 5f - 5f * back + (float) (Math.abs(Math.sin(stride)) * 3.0) + (r.nextFloat() - 0.5f) * 1.5f;
            float roll = (float) (Math.sin(stride * 0.5) * 3.0) + (r.nextFloat() - 0.5f);
            Vec3 sideways = Vec3.directionFromRotation(0, yawNow + 90f);
            Vec3 eye = f.add(0, 1.5 + 0.07 * Math.abs(Math.sin(stride)), 0).add(sideways.scale(0.05 * Math.sin(stride * 0.5)));
            EYE.add(eye);
            LOOK.add(new float[] {yaw, pitch, roll});
            GROUND.add(BlockPos.containing(f.x, f.y - 0.2, f.z));
        }
        // they stop; turn round; he's there, right in front of them; the camera comes up, slowly, to his face; it shakes;
        // it drops
        Vec3 last = feet.get(feet.size() - 1);
        float face = yawNow, turnTo = (float) Math.toDegrees(Math.atan2(-(him.x - last.x), him.z - last.z));
        float turn = Mth.wrapDegrees(turnTo - face);
        double up = Math.toDegrees(Math.atan2(him.y + 3.05 - (last.y + 1.5), him.subtract(last).horizontalDistance()));
        BlockPos ground = BlockPos.containing(last.x, last.y - 0.2, last.z);
        for (int t = 0; t < 40; t++) {
            float k = ease(Mth.clamp((t - 4) / 9f, 0f, 1f)), lift = ease(Mth.clamp((t - 17) / 12f, 0f, 1f));
            double heave = 0.05 * Math.sin(t * 0.5) * (1 - k * 0.5);
            float tremble = (r.nextFloat() - 0.5f) * (1.5f + 2.5f * lift) * k;
            EYE.add(last.add(0, 1.5 + heave, 0));
            LOOK.add(new float[] {face + turn * k + tremble, 6f - 4f * k - (float) up * lift + tremble * 0.7f, (r.nextFloat() - 0.5f) * 3f * k});
            GROUND.add(ground);
        }
        drop = EYE.size();
        // it falls from their hand: tumbling down onto its side in the leaves, still pointed (more or less) at him
        float lieYaw = turnTo + 18f;
        for (int t = 0; t < 70; t++) {
            float k = ease(Mth.clamp(t / 7f, 0f, 1f));
            float bounce = t >= 7 && t < 12 ? (float) Math.sin((t - 7) / 5f * Math.PI) * 0.06f : 0f;
            EYE.add(last.add(0, 1.5 - 1.36 * k + bounce, 0).add(Vec3.directionFromRotation(0, lieYaw).scale(0.3 * k)));
            LOOK.add(new float[] {turnTo + 18f * k, -4f + 16f * k - 20f * (1 - k) * k, 84f * k});
            GROUND.add(ground);
        }
        blue = EYE.size();
        for (int t = 0; t < 34; t++) {
            EYE.add(EYE.get(blue - 1));
            LOOK.add(LOOK.get(blue - 1));
            GROUND.add(ground);
        }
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
        // what the tape hears: panting, feet in the leaves
        if (tick < runEnd) {
            if (tick % 3 == 0) {
                BlockState under = mc.level.getBlockState(GROUND.get(tick));
                SoundEvent step = under.isAir() ? SoundEvents.GRASS_STEP : under.getSoundType().getStepSound();
                mc.getSoundManager().play(SimpleSoundInstance.forUI(step, 0.85f + RAND.nextFloat() * 0.3f, 0.32f));
            }
            if (tick % 22 == 1) mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.BREATH.get(), 1.15f + RAND.nextFloat() * 0.15f, 0.8f));
        } else if (tick == runEnd + 2) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.BREATH.get(), 1.25f, 0.9f));
        } else if (tick == runEnd + 10) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.TELEPORT.get(), 0.8f, 1.0f));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.TV_STATIC.get(), 1.0f, 0.7f));
        } else if (tick == runEnd + 24) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.SIGHTING_STING.get(), 1.0f, 0.9f));
        } else if (tick == drop + 7) {
            BlockState under = mc.level.getBlockState(GROUND.get(Math.min(tick, GROUND.size() - 1)));
            mc.getSoundManager().play(SimpleSoundInstance.forUI(under.isAir() ? SoundEvents.GRASS_FALL : under.getSoundType().getFallSound(), 0.6f, 1.0f));
        } else if (tick == drop + 30) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.TV_STATIC.get(), 0.8f, 0.9f));
        }
        // him: once far back between the trees, and at the end right there (until the tape runs out)
        boolean glimpsed = glimpse != null && tick >= glimpseFrom && tick <= glimpseTo;
        if (glimpsed) showPuppet(mc, glimpse, glimpseYaw);
        else if (tick >= runEnd + 6 && tick < blue) showPuppet(mc, him, himYaw);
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
        // a cheap lens, zooming in a little on him as it comes up to his face
        float zoom = tick > runEnd + 17 && tick < drop ? 1f - 0.16f * ease(Mth.clamp((tick - runEnd - 17) / 12f, 0f, 1f)) : 1f;
        event.setFOV(Math.min(event.getFOV(), 64.0) * zoom);
    }

    /** It's night on the tape (whenever you watch it), and the woods close in. */
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (!playing) return;
        event.setNearPlaneDistance(0f);
        event.setFarPlaneDistance(42f);
        event.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!playing) return;
        event.setRed(0.01f);
        event.setGreen(0.03f);
        event.setBlue(0.015f);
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
        g.fill(0, 0, w, h, 0x26000000);
        g.fill(0, 0, w, h, 0x3416581E);
        vignette(g, w, h, 0.82f);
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
        int secs = 23 * 3600 + 41 * 60 + 7 + tick / 20;
        String time = String.format("%s  %d:%02d:%02d PM", stamp, (secs / 3600) % 12, (secs / 60) % 60, secs % 60);
        g.drawString(font, time, w - b - 8 - font.width(time) + jx, h - b - 14, 0xFFE8F0E8, false);
        String counter = String.format("%d:%02d:%02d", 0, (tick / 20) / 60, (tick / 20) % 60);
        g.drawString(font, counter, b + 8 + jx, h - b - 14, 0xFFE8F0E8, false);
    }
}
