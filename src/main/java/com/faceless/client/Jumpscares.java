package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.entity.ScarePose;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Him, in your face: his own body (the one that stands in the trees: see FacelessModel), put there by hand for you
 * alone, and never the same way twice running.
 *
 * <ul>
 * <li><b>The rush</b>: he's standing a long way off down the way you're looking. The picture cuts: he's nearer. Again.
 * Then he draws himself up and comes down on you.</li>
 * <li><b>Behind you</b>: breathing at your back, and nothing else, until you turn round (don't, and he turns you). He's
 * already bent down to where your face would be, his head right over on one side, quite still.</li>
 * <li><b>The hands</b>: his fingers come past your face from behind, either side, and close over your eyes. When they
 * open he's in front of you.</li>
 * <li><b>The fake-out</b>: everything builds, and then lets go. Nothing. And then you notice him, standing at the very
 * edge of what you can see. Look, and he comes (don't, and he comes anyway).</li>
 * <li><b>The crawl</b>: down on all fours on the ground ahead, knees up past his back; he comes on in starts, stopping
 * dead in between, and rears up in your face.</li>
 * <li><b>Above</b>: something over your head. He's hanging there, head down, arms hanging to you; and lets go.</li>
 * <li><b>The blink</b>: your eyes shut by themselves, a moment. The next time they open he's bent over you, not moving,
 * not a sound, for a long second.</li>
 * </ul>
 *
 * Most of them are built up to first (the lamps burn low, the world goes quiet, your heart, something at the edge of your
 * eye), unless the world's asked for one that can't wait (an ending, a death: strength 5, or {@link #NOW}). All of it is
 * worked out afresh each frame from the time alone (see {@link Ease}), so it's as smooth as the picture is.
 */
public final class Jumpscares {
    private Jumpscares() {}

    public static final int ANY = 0, RUSH = 1, BEHIND = 2, GRAB = 3, FAKEOUT = 4, CRAWL = 5, ABOVE = 6, BLINK = 7, LAST = BLINK;
    /** Added to what the world sends: no build-up, he's there within a few ticks (something else is timed to this). */
    public static final int NOW = com.faceless.network.JumpscarePayload.NOW;

    private static final ResourceLocation VIGNETTE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    private static final RandomSource R = RandomSource.create();
    private static final int FAKE_ID = -99170;
    /** After: how long it's black (and silent), and how long it takes to come back to yourself altogether. */
    private static final int DARK = 9, OUT = 84;
    private static final ResourceLocation LAYER = com.faceless.Faceless.id("jumpscare"), STATIC = com.faceless.Faceless.id("static"),
            DARKNESS = com.faceless.Faceless.id("dark");
    /** His head, up him (blocks), and from his hips to it; and where his hips are when he stands. */
    private static final float HEAD = 3.28f, SPINE = 1.406f;
    /**
     * How far from your eyes his head stops (blocks, to the middle of it), and how far it comes at first, before it
     * draws back to that. (No nearer: nearer, a blank head is only a pale wall.)
     */
    private static final float NEAR = 0.85f, CLOSE = 0.64f;

    private static final ScarePose POSE = new ScarePose();
    private static FacelessEntity actor;

    private static int kind, last, strength, seed;
    private static boolean fast;
    /** Ticks into this one; how long the build-up is; when (tick) his part began, when he struck, when it began to end (-1: not yet). */
    private static int t, dread, actAt, hitAt, outAt, hold;
    /** The last of the build-up: your heart stops, the hum stops, and nothing happens (ticks). */
    private static int hole;
    /** This frame's time (ticks, with the part of a tick), and the frame's before. */
    private static float now, before;
    /** A scare that's waiting for a screen to be closed (-1: none), and how long it'll wait. */
    private static int pending = -1, pendingFor;

    // ---- where it's happening
    /** From you to him as he strikes (level), your right then, and the way you're looking at him (which may be up). */
    private static Vec3 fwd = new Vec3(0, 0, 1), right = new Vec3(1, 0, 0), axis = fwd;
    /** Where your eyes were when his part began, and the floor there. */
    private static Vec3 from = Vec3.ZERO;
    private static double floor;
    /** Where he stands, each stop of the way; and the moments (ticks into his part) things happen: each kind's own. */
    private static final Vec3[] spot = new Vec3[5];
    private static final int[] mark = new int[8];
    private static int stops, side;
    private static float startYaw;
    private static boolean seen;
    private static float tendrils;

    // ---- what the picture's doing this frame
    private static float vignette, black, lids, noise, flash, tear, zoom, trauma, recoil, duck, lamps;
    private static float ducked;
    private static boolean frozen;
    /** Nothing of yours on the picture this frame (your hand, the hotbar): there's only him. */
    private static boolean bare;
    private static CameraType camera;

    public static boolean active() {
        return kind != ANY;
    }

    // ================================================================ beginning and ending

    /** From the world: {@code packed} is the strength (1..5), above that (packed >> 4 & 15) which kind (0: any), and perhaps {@link #NOW}. */
    public static void start(int packed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (FootageReplay.playing() || HimHud.active()) return; // (watching a tape, or being him: not now)
        if (mc.screen instanceof PageScreen) mc.setScreen(null); // he doesn't wait for you to finish reading
        boolean now = (packed & 15) >= 5 || (packed & NOW) != 0;
        if (BackstabClient.watching() || !now && mc.screen != null) {
            // (something's open, or you're being shown a knife go in: it can wait till that's done, a little while)
            pending = packed;
            pendingFor = 20 * 12;
            return;
        }
        end();
        pending = -1;
        strength = Mth.clamp(packed & 15, 1, 5);
        fast = now;
        LocalPlayer p = mc.player;
        int want = (packed >> 4) & 15;
        if (want < RUSH || want > LAST) want = choose(p);
        kind = last = want;
        seed = R.nextInt();
        side = R.nextBoolean() ? 1 : -1;
        t = 0;
        actAt = hitAt = outAt = -1;
        clock(0f);
        hold = 15 + strength * 4; // (not long: long enough to see what it is, not long enough to look at it)
        seen = false;
        tendrils = R.nextFloat() * 100f;
        java.util.Arrays.fill(mark, 0);
        java.util.Arrays.fill(spot, null);
        // (never the same length twice: so there's no counting it)
        dread = fast ? 0 : switch (kind) {
            case RUSH -> 90 + R.nextInt(50);
            case BEHIND -> 50 + R.nextInt(40);
            case GRAB -> 70 + R.nextInt(40);
            case FAKEOUT -> 110 + R.nextInt(50);
            case CRAWL, ABOVE -> 70 + R.nextInt(40);
            default -> 30 + R.nextInt(18); // (the blink comes out of very little: the quiet, and that's all)
        };
        if (DevTune.get("nodread", 0f) > 0f) dread = 0; // (dev only: straight to his part)
        hole = dread >= 50 ? 14 + R.nextInt(19) : 0;
        mark[7] = dread > 70 && kind != BEHIND ? 24 + R.nextInt(Math.max(1, dread - hole - 40)) : -1; // (when something moves at the edge of your eye)
        summon(mc, p);
        if (dread >= 50) sound(ModSounds.DRONE.get(), 0.5f, 0.7f);
        if (dread == 0) begin(mc, p);
    }

    private static void clock(float v) {
        now = before = v;
    }

    /** Which, this time: not the one before, if it can be helped, and only what there's room for. */
    private static int choose(LocalPlayer p) {
        if (fast) return R.nextInt(3) == 0 ? BLINK : RUSH;
        Vec3 eye = p.getEyePosition(), look = heading(p);
        boolean ahead = clear(p, eye.add(0, -0.9, 0), look, 8) > 6.5 && clear(p, eye, look, 8) > 6.5;
        boolean over = clear(p, eye, new Vec3(0, 1, 0), 3) > 1.1;
        int[] pool = {RUSH, RUSH, RUSH, BEHIND, BEHIND, GRAB, GRAB, GRAB, FAKEOUT, FAKEOUT, BLINK, BLINK, BLINK,
                ahead ? CRAWL : RUSH, ahead ? CRAWL : GRAB, ahead ? CRAWL : BLINK, over ? ABOVE : BEHIND, over ? ABOVE : GRAB};
        int want;
        int tries = 0;
        do want = pool[R.nextInt(pool.length)]; while (want == last && ++tries < 6);
        return want;
    }

    private static void summon(Minecraft mc, LocalPlayer p) {
        try {
            FacelessEntity him = ModEntities.FACELESS.get().create(mc.level);
            if (him == null) return;
            him.setId(FAKE_ID);
            him.setNoAi(true);
            him.noPhysics = true; // (he doesn't shove you about)
            him.setSilent(true);
            him.scare = POSE;
            reset();
            Vec3 at = p.position().subtract(heading(p).scale(5));
            him.moveTo(at.x, at.y, at.z, 0f, 0f);
            mc.level.addEntity(him);
            actor = him;
        } catch (RuntimeException e) {
            actor = null; // (the noise and the dark will have to do)
        }
    }

    private static void end() {
        Minecraft mc = Minecraft.getInstance();
        if (kind != ANY) {
            mc.getSoundManager().stop(ModSounds.DRONE.get().getLocation(), null);
            if (camera != null && mc.options.getCameraType() == CameraType.FIRST_PERSON) mc.options.setCameraType(camera);
        }
        camera = null;
        kind = ANY;
        frozen = bare = false;
        vignette = black = lids = noise = flash = tear = zoom = trauma = recoil = duck = 0f;
        lamps = 1f;
        gain(mc, 0f);
        Darkness.dread(1f);
        if (actor != null) {
            actor.discard();
            actor = null;
        }
    }

    // ================================================================ ticking: what happens, and when

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            pending = -1;
            if (kind != ANY) end();
            return;
        }
        if (pending >= 0 && kind == ANY) {
            if (!BackstabClient.watching() && (mc.screen == null || (pending & 15) >= 5 || (pending & NOW) != 0)) {
                int go = pending;
                pending = -1;
                start(go);
            } else if (--pendingFor <= 0) pending = -1;
        }
        if (kind == ANY || mc.isPaused()) return;
        if (!p.isAlive()) { // (it's over for you anyway)
            end();
            return;
        }
        if (BackstabClient.watching()) { // (a knife scene has the camera now: his part's off, and the view's left as that left it)
            camera = null;
            end();
            return;
        }
        if (actor != null && (actor.isRemoved() || actor.level() != mc.level)) {
            // another world (or something's taken him out of this one): he comes too, and if his part had begun, he's
            // on you at once (where he was going to stand is somewhere else now)
            actor = null;
            if (outAt < 0) {
                summon(mc, p);
                if (actAt >= 0) {
                    aim(p);
                    strike(mc, 1f);
                }
            }
        }
        t++;
        if (!mc.options.getCameraType().isFirstPerson() && DevTune.get("scarecam", 0f) <= 0f) { // (dev only: watched from outside)
            if (camera == null) camera = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        if (hitAt < 0) {
            if (actAt < 0) {
                building(p);
                if (t >= dread) begin(mc, p);
            } else {
                acting(mc, p, t - actAt);
            }
            if (hitAt < 0 && t > 20 * 45) end(); // (something's gone wrong: never leave it hanging)
        } else {
            int h = t - hitAt;
            if (outAt < 0 && h >= hold) {
                // gone: the picture and the noise together, between one moment and the next
                outAt = t;
                mc.getSoundManager().stop(ModSounds.JUMPSCARE.get().getLocation(), null);
                mc.getSoundManager().stop(ModSounds.SIGHTING_STING.get().getLocation(), null);
                mc.getSoundManager().stop(ModSounds.TENDRIL_LASH.get().getLocation(), null);
            }
            if (outAt >= 0) {
                int o = t - outAt;
                if (!scripted(mc)) {
                    // your heart: hammering, and slowing
                    for (int i = 0; i < AFTER.length; i++) {
                        if (o == DARK + AFTER[i]) sound(ModSounds.HEARTBEAT.get(), 0.95f - 0.1f * i, 1.2f - 0.06f * i);
                    }
                    if (o == DARK + 1) at(ModSounds.BREATH.get(), p.getEyePosition(), 0.7f, 1.25f); // (your own breath, coming back)
                }
                if (o >= OUT) end();
            }
        }
        if (kind != ANY) {
            gain(mc, outAt >= 0 && scripted(mc) ? 0f : duck);
            Darkness.dread(lamps);
        }
    }

    /** Is what comes after him already on the screen (run through on a branch, an ending)? Then that has the sound to itself. */
    private static boolean scripted(Minecraft mc) {
        return mc.screen instanceof ImpaleScreen || mc.screen instanceof EndingScreen;
    }

    /** Is he there to be seen, this frame? (So the dark that's laid over the picture when a shader pack's in the way lets him through.) */
    static boolean showing() {
        return kind != ANY && actor != null && POSE.visible;
    }

    /** When your heart beats, after (ticks from when the dark lifts): further and further apart. */
    private static final int[] AFTER = {2, 11, 21, 32, 45, 60};

    /** The build-up: your heart, quicker; and once, something at the edge of your eye. */
    private static void building(LocalPlayer p) {
        float u = t / (float) Math.max(1, dread);
        // (quicker and quicker, and then, just before: nothing at all)
        if (dread >= 50 && t >= 16 && t >= mark[6] && t < dread - hole) {
            sound(ModSounds.HEARTBEAT.get(), 1f, 0.9f + 0.25f * u);
            mark[6] = t + Math.round(Mth.lerp(u, 24f, 10f));
        }
        // ...and then the beat that should come doesn't. Nor the hum. Nothing
        if (hole > 0 && t == dread - hole) Minecraft.getInstance().getSoundManager().stop(ModSounds.DRONE.get().getLocation(), null);
        if (t == mark[7]) {
            // there: far off, at the very edge (gone in a moment)
            Vec3 look = heading(p), to = turn(look, side * (50f + R.nextFloat() * 8f));
            double far = Math.min(14.0, clear(p, p.getEyePosition(), to, 15) - 0.8);
            spot[4] = far > 4 ? ground(p, p.getEyePosition().add(to.scale(far))) : null;
        }
    }

    /** His part begins: where he'll stand, and when things will happen. */
    private static void begin(Minecraft mc, LocalPlayer p) {
        actAt = t;
        Vec3 eye = p.getEyePosition();
        from = eye;
        floor = p.getY();
        fwd = axis = heading(p);
        right = new Vec3(-fwd.z, 0, fwd.x);
        startYaw = p.getYRot();
        spot[4] = null;
        switch (kind) {
            case RUSH -> {
                double far = Mth.clamp(clear(p, eye, fwd, 15) - 0.7, 2.6, fast ? 5.0 : 13.0);
                stops = fast ? 1 : far > 8 ? 2 + R.nextInt(2) : far > 5 ? 2 : 1;
                double[] share = stops == 3 ? new double[] {1, 0.56, 0.27} : stops == 2 ? new double[] {1, 0.4} : new double[] {1};
                int at = 0;
                for (int i = 0; i < stops; i++) {
                    spot[i] = ground(p, eye.add(fwd.scale(Math.max(2.6, far * share[i]))));
                    mark[i] = at; // (when he's first there)
                    at += fast ? 2 : (i == 0 ? 20 : i == 1 ? 13 : 9) + R.nextInt(7) + 2;
                }
                mark[stops] = at; // he draws himself up
                mark[stops + 1] = at + (fast ? 0 : 5); // he comes
                mark[stops + 2] = mark[stops + 1] + (fast ? 3 : 4); // he's there
                if (!fast) sound(ModSounds.SIGHTING_STING.get(), 0.45f, 0.6f);
            }
            case BEHIND -> {
                breathe(p, 0.7);
                mark[0] = -1; // (when you turned: not yet)
            }
            case GRAB -> {
                mark[0] = 22 + R.nextInt(6);            // they close over your eyes
                mark[1] = mark[0] + 6;                  // dark
                mark[2] = mark[1] + 10 + R.nextInt(9);  // they open
                sound(ModSounds.FOOTSTEP.get(), 0.7f, 0.5f);
            }
            case FAKEOUT -> {
                mark[0] = 34 + R.nextInt(40); // he's there, at the edge
                mark[1] = -1;                 // (when you looked)
                sound(ModSounds.BREATH_CALM.get(), 0.8f, 0.9f);
                mc.getSoundManager().stop(ModSounds.DRONE.get().getLocation(), null);
            }
            case CRAWL -> {
                double far = Mth.clamp(Math.min(clear(p, eye.add(0, -0.9, 0), fwd, 13), clear(p, eye, fwd, 13)) - 0.7, 3.2, 11.0);
                // in starts: where he's got to at the end of each, and when each begins
                stops = far > 7 ? 3 : 2;
                double[] share = stops == 3 ? new double[] {1, 0.66, 0.36} : new double[] {1, 0.5};
                int at = 12 + R.nextInt(8);
                for (int i = 0; i < stops; i++) {
                    spot[i] = ground(p, eye.add(fwd.scale(Math.max(3.0, far * share[i]))));
                    mark[i] = at; // (when he sets off from here)
                    at += 5 + (i == stops - 1 ? 0 : 6 + R.nextInt(5));
                }
                mark[stops] = at;         // the last of the way: up, and at you
                mark[stops + 1] = at + 5; // he's there
                sound(ModSounds.SIGHTING_STING.get(), 0.4f, 0.55f);
            }
            case ABOVE -> {
                double room = clear(p, eye, new Vec3(0, 1, 0), 3);
                if (room <= 1.1) {
                    // (a roof's come over you since: nowhere to hang. In front of you, then, between one blink and the next)
                    kind = last = BLINK;
                    begin(mc, p);
                    return;
                }
                mark[0] = -1; // (when you looked up)
                mark[5] = (int) (Math.min(1.5, room - 0.35) * 100); // how far over you he hangs (hundredths)
                axis = fwd.scale(0.3).add(0, 0.954, 0).normalize(); // (over you, and the least bit ahead)
                at(ModSounds.FLOOR_CREAK.get(), eye.add(0, 2.2, 0), 1f, 0.8f);
            }
            case BLINK -> {
                mark[0] = fast ? 0 : 4;                       // your eyes shut (the first time, and nothing's changed)
                mark[1] = fast ? 0 : mark[0] + 26 + R.nextInt(18); // and again
                mark[2] = mark[1] + (fast ? 3 : 6);           // they open: he's there
                mark[3] = mark[2] + (fast ? 1 : 18 + R.nextInt(12)); // and he moves
            }
            default -> {}
        }
    }

    /** His part, tick by tick: the things that happen once (a sound, the moment he strikes). {@code a}: ticks into it. */
    private static void acting(Minecraft mc, LocalPlayer p, int a) {
        switch (kind) {
            case RUSH -> {
                for (int i = 1; i < stops; i++) if (a == mark[i] - 2) sound(ModSounds.HEARTBEAT.get(), 1f, 1.2f); // (as the picture cuts)
                if (a == mark[stops + 1]) sound(ModSounds.TENDRIL_LASH.get(), 0.9f, 0.8f);
                if (a >= mark[stops + 2]) strike(mc, 1f);
            }
            case BEHIND -> {
                if (mark[0] < 0) {
                    if (a == 55 || a == 100) breathe(p, 0.55);
                    float turned = Math.abs(Mth.wrapDegrees(p.getYRot() - startYaw));
                    if (turned >= 100f || a >= 150) {
                        // there (whichever way you're facing now, or are about to be)
                        mark[0] = a;
                        fwd = axis = a >= 150 && turned < 100f ? flat(Vec3.directionFromRotation(0f, startYaw + 180f)) : heading(p);
                        right = new Vec3(-fwd.z, 0, fwd.x);
                        from = p.getEyePosition();
                        floor = p.getY();
                        mark[1] = a + (turned >= 100f ? 9 + R.nextInt(6) : 5); // (he lets you look at him, a moment)
                    }
                } else if (a >= mark[1] + 5) strike(mc, 1f);
            }
            case GRAB -> {
                if (a == 8) breathe(p, 0.5);
                if (a == mark[0]) sound(ModSounds.IMPALE_DRAG.get(), 0.7f, 1.3f);
                if (a == mark[1] + 4) breathe(p, 0.35);
                if (a == mark[1] + 3 || a == mark[1] + 9) sound(ModSounds.HEARTBEAT.get(), 1f, 1.25f);
                if (a == mark[2] - 1) aim(p); // (in front of you, wherever you've turned to in the dark)
                if (a >= mark[2] + 1) strike(mc, 1f);
            }
            case FAKEOUT -> {
                if (a == mark[0]) {
                    // he's there: just past the edge of what you can see
                    Vec3 look = heading(p), to = turn(look, side * (56f + R.nextFloat() * 6f));
                    double far = Mth.clamp(clear(p, p.getEyePosition(), to, 5) - 0.6, 1.6, 3.4);
                    spot[0] = ground(p, p.getEyePosition().add(to.scale(far)));
                }
                if (a > mark[0] && mark[1] < 0) {
                    Vec3 to = flat(spot[0].subtract(p.position()));
                    double facing = to.dot(heading(p));
                    if (facing > 0.9 || a >= mark[0] + 90) {
                        mark[1] = a; // you looked (or wouldn't)
                        aimAt(p, spot[0]);
                    }
                } else if (mark[1] >= 0 && a >= mark[1] + 6) strike(mc, 1.1f);
            }
            case CRAWL -> {
                for (int i = 0; i < stops; i++) {
                    // each start: hands and knees, quick, on the ground
                    if (a >= mark[i] && a < mark[i] + 5 && (a - mark[i]) % 2 == 0) at(ModSounds.FOOTSTEP.get(), actor != null ? actor.position() : p.position(), 0.9f, 1.5f + R.nextFloat() * 0.3f);
                }
                if (a >= mark[stops] && a < mark[stops + 1]) at(ModSounds.FOOTSTEP.get(), actor != null ? actor.position() : p.position(), 1f, 1.7f);
                if (a == mark[stops]) sound(ModSounds.TENDRIL_LASH.get(), 0.9f, 0.9f);
                if (a >= mark[stops + 1]) strike(mc, 1f);
            }
            case ABOVE -> {
                if (mark[0] < 0) {
                    if (a == 26) at(ModSounds.FLOOR_CREAK.get(), p.getEyePosition().add(0, 1.8, 0), 1f, 0.7f);
                    if (a > 6 && p.getXRot() < -48f || a >= 70) {
                        mark[0] = a; // you've looked up (or been made to)
                        mark[1] = a + 12 + R.nextInt(15); // he lets go
                    }
                } else {
                    if (a == mark[1]) sound(ModSounds.TENDRIL_LASH.get(), 0.9f, 0.75f);
                    if (a >= mark[1] + 3) strike(mc, 1.1f);
                }
            }
            case BLINK -> {
                if (a == mark[1] + 2) aim(p);
                if (a >= mark[3] + (fast ? 0 : 2)) strike(mc, 1f);
            }
            default -> {}
        }
    }

    /** In front of you as you're facing now: that's where he'll be. */
    private static void aim(LocalPlayer p) {
        fwd = axis = heading(p);
        right = new Vec3(-fwd.z, 0, fwd.x);
        from = p.getEyePosition();
        floor = p.getY();
    }

    /** He's over there: that's where he comes from. */
    private static void aimAt(LocalPlayer p, Vec3 him) {
        fwd = axis = flat(him.subtract(p.position()));
        if (fwd.lengthSqr() < 0.5) fwd = axis = heading(p); // (he's right on top of you: then the way you're facing)
        right = new Vec3(-fwd.z, 0, fwd.x);
        from = p.getEyePosition();
        floor = p.getY();
    }

    /** The moment itself: the world's noise back all at once, and his over it. */
    private static void strike(Minecraft mc, float force) {
        if (hitAt >= 0) return;
        hitAt = t;
        frozen = true;
        duck = 0f;
        gain(mc, 0f);
        mc.getSoundManager().stop(ModSounds.DRONE.get().getLocation(), null);
        // (one of four recordings, a little higher or lower each time, with the low sting under it)
        sound(ModSounds.JUMPSCARE.get(), strength <= 2 ? 0.8f : 1f, 0.94f + R.nextFloat() * 0.12f);
        sound(ModSounds.SIGHTING_STING.get(), 0.6f * force, 0.6f);
    }

    // ================================================================ each frame: where he is, how he's held, what the picture does

    private static void frame(Minecraft mc, LocalPlayer p, float partial) {
        before = now;
        now = t + (mc.isPaused() ? 0f : partial);
        float dt = Mth.clamp(now - before, 0f, 2f);
        vignette = black = lids = noise = flash = tear = zoom = trauma = recoil = 0f;
        lamps = 1f;
        bare = false;
        reset();
        Vec3 eye = p.getEyePosition(partial);
        float lash = 0f;
        if (hitAt < 0) {
            // ---- the build-up (and it stays, through his part, till he strikes)
            float u = dread > 0 ? Ease.smooth(now / dread) : 0f;
            // (and for the last of it, nothing: no heart, no hum, as near silence as there is)
            float still = hole > 0 ? Ease.out(Ease.span(now, dread - hole, dread - hole + 4f)) : 0f;
            duck = Math.max(u * 0.8f, still);
            vignette = u * 0.55f;
            lamps = 1f - 0.62f * u + 0.07f * u * Ease.noise(now * 0.6f, seed);
            // (the lamps: twice or so, nearly out, and back)
            if (u > 0.35f && still <= 0f && Ease.hash(Mth.floor(now / 2f), seed + 77) > 0.9f) lamps *= 0.3f;
            zoom = -0.055f * u;
            trauma = 0.05f * u * (1f - still); // (your hands aren't steady)
            if (actAt < 0) {
                if (mark[7] >= 0 && spot[4] != null && now >= mark[7] && now < mark[7] + 5f) {
                    stand(spot[4], flat(eye.subtract(spot[4])));
                    POSE.tilt = side * 0.5f;
                    POSE.light = 9;
                }
            } else {
                lash = act(mc, p, eye, now - actAt, dt);
            }
        } else {
            lash = hit(p, eye, now - hitAt, dt);
            bare = true;
            if (outAt >= 0) after(now - outAt);
        }
        tendrils += dt * (1f + 3f * lash);
        POSE.tendrilClock = tendrils;
        POSE.lash = lash;
    }

    /** His part, as it looks this frame. {@code a}: ticks into it. Returns how near to striking his tendrils are (0..1). */
    private static float act(Minecraft mc, LocalPlayer p, Vec3 eye, float a, float dt) {
        switch (kind) {
            case RUSH -> {
                int i = 0;
                while (i + 1 < stops && a >= mark[i + 1]) i++;
                float up = mark[stops], go = mark[stops + 1], there = mark[stops + 2];
                // (the picture cuts, and he's nearer)
                for (int k = 1; k < stops; k++) if (a >= mark[k] - 2f && a < mark[k]) black = 1f;
                if (fast && a < 1f) black = 1f;
                Vec3 at = spot[i], facing = flat(eye.subtract(at));
                if (a < go) {
                    stand(at, facing);
                    POSE.visible = black < 0.5f;
                    float since = a - mark[i];
                    // nearer each time, and each time a little more bent to you; his head over the other way
                    POSE.bow = 0.07f * i;
                    POSE.tilt = (i % 2 == 0 ? side : -side) * (0.28f + 0.12f * i) + 0.5f * side * twitch(since, 31);
                    look(eye, 1f);
                    // then: up, taller, back (before he comes down)
                    float draw = Ease.smooth(Ease.span(a, up, go));
                    POSE.stretch = 1f + 0.1f * draw;
                    POSE.bow -= 0.22f * draw;
                    POSE.tilt *= 1f - draw;
                    POSE.agitation = 0.35f + 0.25f * i + 0.4f * draw;
                    wide(at, facing, draw, 0.2f);
                    steer(p, head(at), 0.05f + 0.2f * draw, dt);
                    return 0.6f * draw;
                }
                // he comes: down out of his height, faster and faster, to your face
                float u = Ease.span(a, go, there);
                swoop(head(at), at.y, eye, u, 0.3f, 0.3f);
                POSE.agitation = 1f;
                wide(actor != null ? actor.position() : at, facing, 1f - u, 0.2f);
                bare = true;
                steer(p, eye.add(axis.scale(0.6)), 0.6f, dt);
                zoom += 0.05f * u; // (the ground going from under you)
                return 0.6f + 0.4f * u;
            }
            case BEHIND -> {
                if (mark[0] < 0) {
                    // (nothing. Only what's behind you)
                    if (a >= 150f - 6f) steer(p, eye.add(flat(Vec3.directionFromRotation(0f, startYaw + 180f)).scale(3)), 0.5f, dt);
                    return 0f;
                }
                float since = a - mark[0], goes = mark[1] - mark[0];
                // bent right down to where your face would be, his head over on its side: and still
                float snap = Ease.out(Ease.span(since, goes, goes + 2f));
                Vec3 at = eye.add(fwd.scale(1.45)).add(0, 0.16, 0);
                if (since < goes + 2f) {
                    headAt(at, fwd.scale(-1), 0.25f);
                    POSE.tilt = side * Mth.lerp(snap, 1.35f, -0.25f); // ...then it comes upright, all at once
                } else {
                    swoop(at, eye, Ease.span(since, goes + 2f, goes + 5f));
                    POSE.tilt = side * -0.25f;
                }
                look(eye, 1f);
                POSE.agitation = 0.05f + 0.95f * snap;
                POSE.feel = snap;
                tendrils -= dt * (1f - snap) * 0.9f; // (not moving: none of him)
                frozen = bare = true;
                duck = Math.max(duck, 0.9f);
                steer(p, at, since < 3f ? 0.5f : 0.15f, dt);
                return snap;
            }
            case GRAB -> {
                float shut = mark[0], dark = mark[1], open = mark[2];
                Vec3 look = p.getViewVector(1f), lookFlat = heading(p);
                Vec3 r = new Vec3(-lookFlat.z, 0, lookFlat.x), up = r.cross(look).normalize();
                if (a < open - 1f) {
                    // at your back, over you; his hands come past your face, his left a little before his right
                    stand(new Vec3(eye.x - lookFlat.x * 0.7, p.getY(), eye.z - lookFlat.z * 0.7), lookFlat);
                    POSE.bow = 0.3f;
                    POSE.light = 11;
                    float close = Ease.smooth(Ease.span(a, shut, dark));
                    for (int s = 0; s < 2; s++) {
                        float in = Ease.out(Ease.span(a, s == 1 ? 2f : 7f, s == 1 ? 17f : 21f));
                        float out = s == 0 ? 1f : -1f; // (he's behind you, facing your way: his right is your right)
                        // from beside your ear, round to in front of you; then in over your eyes
                        double sideways = Mth.lerp(close, Mth.lerp(in, 0.62f, 0.37f), 0.1f), ahead = Mth.lerp(close, Mth.lerp(in, -0.3f, 0.5f), 0.26f);
                        double high = Mth.lerp(in, 0.3f, 0.02f) + 0.012f * Ease.noise(now * 0.5f, seed + s);
                        Vec3 at = eye.add(r.scale(out * sideways)).add(look.scale(ahead)).add(up.scale(high));
                        hand(s, at, r.scale(out).add(0, 0.7, 0).subtract(lookFlat.scale(0.3)), r.scale(-out).subtract(look.scale(0.35)),
                                in, Mth.lerp(close, 0.12f, 0.34f), Mth.lerp(close, 1f, 0.5f));
                    }
                    POSE.handScale = 1.15f;
                    bare = a > 1f;
                    black = Ease.smooth(Ease.span(a, shut + 2f, dark));
                    vignette = Math.max(vignette, 0.6f + 0.4f * close);
                    if (a >= dark) frozen = true;
                    return 0.2f;
                }
                // they open: and he's in front of you
                face(p, eye, -1f, dt);
                black = 1f - Ease.out(Ease.span(a, open - 1f, open + 1f));
                frozen = bare = true;
                return 0.3f;
            }
            case FAKEOUT -> {
                // (it lets go: the lamps come up, the world comes back. Nothing)
                float let = Ease.smooth(Ease.span(a, 0f, 10f));
                duck *= 1f - 0.7f * let;
                vignette *= 1f - 0.8f * let;
                lamps = Mth.lerp(let * 0.85f, lamps, 1f);
                zoom *= 1f - let;
                trauma *= 1f - let;
                if (a < mark[0] || spot[0] == null) return 0f;
                Vec3 at = spot[0], facing = flat(eye.subtract(at));
                if (mark[1] < 0) {
                    // standing there, at the edge; he's been standing there
                    stand(at, facing);
                    look(eye, 1f);
                    POSE.tilt = side * (0.42f + 0.5f * twitch(a - mark[0], 57));
                    POSE.agitation = 0.3f;
                    POSE.light = 10;
                    return 0f;
                }
                float since = a - mark[1];
                if (since < 3f) {
                    stand(at, facing);
                    look(eye, 1f);
                    POSE.tilt = side * 0.42f * (1f - Ease.out(since / 2f));
                    POSE.stretch = 1f + 0.08f * Ease.smooth(since / 3f);
                    POSE.bow = -0.15f * Ease.smooth(since / 3f);
                    steer(p, head(at), 0.35f, dt);
                    return 0.5f;
                }
                swoop(head(at), at.y, eye, Ease.span(since, 3f, 6f), 0.3f, 0.3f);
                POSE.agitation = 1f;
                bare = true;
                steer(p, eye.add(axis.scale(0.6)), 0.6f, dt);
                return 1f;
            }
            case CRAWL -> {
                float rear = mark[stops], there = mark[stops + 1];
                // how far along the ground he's got: still, then a start (held on twos: he's there, then he's further), then still
                int i = 0;
                while (i < stops && a >= mark[i] + 5f) i++;
                Vec3 at;
                float moving = 0f;
                if (i < stops && a >= mark[i]) {
                    float u = Ease.held(a - mark[i], 2f) / 4f;
                    at = spot[i].lerp(i + 1 < stops ? spot[i + 1] : spot[i].add(flat(eye.subtract(spot[i])).scale(0.8)), Math.min(1f, u));
                    moving = 1f;
                } else {
                    at = i == 0 ? spot[0] : i < stops ? spot[i] : spot[stops - 1].add(flat(eye.subtract(spot[stops - 1])).scale(0.8));
                }
                Vec3 facing = flat(eye.subtract(at));
                if (a < rear) {
                    crawl(at, facing, eye, a, moving, 0f);
                    steer(p, at.add(0, 0.6, 0), 0.07f, dt);
                    return 0.2f + 0.5f * moving;
                }
                // the last of the way: quick over the ground, and up out of it, to your face
                float u = Ease.span(a, rear, there);
                Vec3 low = at.lerp(eye.add(fwd.scale(1.3)).add(0, floor - eye.y, 0), Ease.in(Math.min(1f, u * 1.6f)));
                float rise = Ease.smooth(Ease.span(u, 0.45f, 1f));
                if (rise <= 0f) {
                    crawl(low, facing, eye, a * 2f, 1f, 0f);
                } else {
                    crawl(low, facing, eye, a * 2f, 1f, rise);
                    Vec3 headNow = low.add(facing.scale(0.9)).add(0, 0.75, 0);
                    // (up off his hands: his hips where his knees have them now, not sunk as well)
                    swoop(headNow, low.y, eye, rise, 1.2f, 0.3f);
                    POSE.sink = 0f;
                }
                POSE.agitation = 1f;
                bare = true;
                steer(p, rise > 0f ? eye.add(axis.scale(0.6)) : low.add(0, 0.7, 0), 0.45f, dt);
                return 0.5f + 0.5f * u;
            }
            case ABOVE -> {
                float over = mark[5] / 100f;
                Vec3 hang = eye.add(axis.scale(over));
                if (mark[0] < 0) {
                    // (over you, already.) His hands come down into the edges of what you can see, and hang there
                    hung(hang, 0f);
                    POSE.light = 9;
                    look(eye, 1f);
                    POSE.agitation = 0.05f;
                    tendrils -= dt * 0.9f;
                    dangle(eye, Ease.smooth(Ease.span(a, 4f, 30f)), 0f);
                    bare = a > 3f;
                    // you've only to look up; and, soon enough, you're made to
                    float made = Ease.smooth(Ease.span(a, 46f, 70f));
                    if (made > 0f) steer(p, eye.add(fwd.scale(0.3)).add(0, 0.95, 0), 0.03f + 0.3f * made * made, dt);
                    return 0.05f;
                }
                // he's hanging there, head down, looking at you; quite still. Then draws up, a little: and lets go
                float since = a - mark[0], falls = mark[1] - mark[0];
                float gather = Ease.out(Ease.span(since, falls - 3f, falls)), drop = Ease.in(Ease.span(since, falls, falls + 3f));
                Vec3 at = hang.add(axis.scale(0.28 * gather)).lerp(eye.add(axis.scale(CLOSE)), drop);
                hung(at, since);
                look(eye, 1f);
                POSE.tilt = side * 0.9f * Ease.smooth(Ease.span(since, 3f, falls)); // (only his head, turning over, slowly)
                dangle(eye, 1f - drop, gather);
                POSE.agitation = 0.05f + 0.95f * Math.max(gather, drop);
                POSE.feel = 0.3f;
                tendrils -= dt * (1f - Math.max(gather, drop)) * 0.9f;
                frozen = since > 2f;
                bare = true;
                duck = Math.max(duck, 0.95f);
                steer(p, at, 0.3f, dt);
                return Math.max(0.6f * gather, drop);
            }
            case BLINK -> {
                // your eyes shut, a moment. And open. Nothing's changed
                lids = Math.max(blink(a - mark[0], 3f), fast ? 0f : blink(a - mark[1], 4f));
                if (fast) lids = a < 2f ? 1f : 1f - Ease.out((a - 2f) / 1.5f);
                if (a < mark[1] + (fast ? 0f : 2f)) return 0f;
                // ...and the second time, he's bent over you. Not moving. Not a sound
                float since = a - mark[2], moves = mark[3] - mark[2];
                Vec3 at = eye.add(fwd.scale(1.12)).add(0, 0.03, 0);
                float surge = Ease.in(Ease.span(since, moves, moves + 2f));
                headAt(at.lerp(eye.add(fwd.scale(CLOSE)), surge), fwd.scale(-1), 0.3f);
                look(eye, 1f);
                // (only, very slowly, his head going over)
                POSE.tilt = side * 0.5f * Ease.smooth(Ease.span(since, 2f, Math.max(4f, moves)));
                POSE.agitation = 0.15f + 0.85f * surge;
                for (int s = 0; s < 2; s++) rest(s, eye, 0.55f, 0.1f);
                duck = Math.max(duck, 0.93f * (1f - surge));
                vignette = Math.max(vignette, 0.45f);
                frozen = true;
                steer(p, at, 0.5f, dt);
                tendrils -= dt * (1f - surge) * 0.85f; // (even what grows from his back, all but stopped)
                return surge;
            }
            default -> {
                return 0f;
            }
        }
    }

    /** He's in your face. {@code h}: ticks since he struck. Returns how his tendrils are (0..1). */
    private static float hit(LocalPlayer p, Vec3 eye, float h, float dt) {
        trauma = (float) Math.exp(-h / 6f) + 0.1f;
        recoil = -5.5f * Ease.ring(h, 0.085f, 0.3f); // (your head goes back, and comes forward again)
        zoom = -0.15f * (float) Math.exp(-h / 3.5f) - 0.04f - 0.03f * Ease.smooth(h / hold);
        // (not much over the picture: it's him you're to see)
        flash = (strength >= 4 ? 0.3f : 0.18f) * (1f - Ease.span(h, 0f, 1.5f));
        noise = 0.06f + 0.2f * (float) Math.exp(-h / 4f) + 0.05f * Math.max(0f, Ease.noise(h * 0.9f, seed + 3));
        tear = 0.4f + 0.6f * (float) Math.exp(-h / 5f);
        vignette = 0.6f;
        lamps = 0.5f;
        duck = 0f;
        frozen = outAt < 0;
        if (kind == ABOVE) {
            // (still hanging: it's his head that's come down to you)
            float near = CLOSE + (NEAR - CLOSE) * Ease.spring(h, 0.12f, 0.33f) - Math.min(0.08f, h * 0.003f);
            Vec3 at = eye.add(axis.scale(near));
            hung(at, h + 20f);
            look(eye, 1f);
            POSE.tilt = side * (0.5f + 0.6f * Ease.smooth(Ease.span(h, 5f, 28f))) + 0.5f * twitch(h, 71);
            for (int s = 0; s < 2; s++) {
                // his hands: swung in from either side (one, then the other), and closing
                float out = s == 0 ? 1f : -1f, late = (s == 0) == (side > 0) ? 1f : 2.5f; // (hung facing your way: his right's your right)
                float in = Ease.outBack(Ease.span(h, late, late + 4f), 0.12f), closing = Ease.smooth(Ease.span(h, 7f, hold));
                Vec3 at2 = eye.add(axis.scale(0.55)).add(right.scale(out * (0.46f - 0.08f * closing))).add(fwd.scale(s == 0 ? 0.2 : -0.16));
                hand(s, at2, right.scale(out).add(axis.scale(0.4)), right.scale(-out).subtract(axis.scale(0.6)), in, 0.08f + 0.45f * closing, 1f);
                POSE.ripple[s] = 1f;
            }
            POSE.handScale = 1.15f;
            POSE.agitation = 1f;
            POSE.tendrilCurl = 1.1f * Ease.out(Ease.span(h, 2f, 9f));
            POSE.light = h < 3f ? 15 : 13;
            steer(p, at, h < 6f ? 0.6f : 0.12f, dt);
            return Ease.out(Ease.span(h, 1f, 6f));
        }
        face(p, eye, h, dt);
        return Ease.out(Ease.span(h, 1f, 6f));
    }

    /**
     * Face to face: bent down from his height so his head's level with yours, a hand's width away; past where he meant
     * to stop and back; his hands coming in either side of your head after it, and what grows from his back after them.
     * {@code h}: ticks since he got there (less than 0: he's there, but it's not begun).
     */
    private static void face(LocalPlayer p, Vec3 eye, float h, float dt) {
        float t0 = Math.max(0f, h);
        // (too near, then back to where he meant, ringing; and then, slowly, nearer again)
        float near = CLOSE + (NEAR - CLOSE) * Ease.spring(t0, 0.12f, 0.33f) - Math.min(0.09f, t0 * 0.0032f);
        float shiver = 0.012f + 0.03f * (float) Math.exp(-t0 / 8f);
        // (never square in the middle of the picture: a little to one side)
        Vec3 at = eye.add(axis.scale(near)).add(right.scale(0.03 * side + shiver * Ease.shake(now * 1.6f, seed + 5))).add(0, 0.02 + shiver * Ease.shake(now * 1.6f, seed + 9), 0);
        headAt(at, fwd.scale(-1), 0.3f + 0.08f * Ease.ring(t0, 0.1f, 0.3f));
        // (looking past your ear, not into your eyes: square on, a blank head's only a pale box)
        look(eye.add(right.scale(-0.09 * side)).add(0, -0.03, 0), 1f);
        // his head goes over, slowly; and now and then jerks further, and is held there
        POSE.tilt = side * (0.12f + 0.55f * Ease.smooth(Ease.span(t0, 5f, 30f))) + 0.55f * twitch(t0, 71);
        POSE.nod = 0.1f * Ease.ring(t0, 0.1f, 0.28f);
        // his hands: after his head, one and then the other; one high, one low, come in from outside what you can see,
        // open as wide as they go; and then the fingers close, one after another
        for (int s = 0; s < 2; s++) {
            boolean high = (s == 0) == (side > 0);
            float late = high ? 2f : 3.5f;
            float in = Ease.outBack(Ease.span(t0, late, late + 4f), 0.12f);
            float closing = Ease.smooth(Ease.span(t0, 9f, hold + 2f));
            float out = s == 0 ? -1f : 1f; // (he's facing you: his right is your left)
            float wander = 0.012f * Ease.noise(now * 0.4f, seed + s);
            Vec3 to = eye.add(axis.scale(high ? 0.6 : 0.54)).add(right.scale(out * ((high ? 0.56f : 0.62f) - 0.05f * closing)))
                    .add(0, (high ? 0.26 : -0.2) + wander, 0);
            // (his elbow out and up for the high one, out and down for the low: so that's where each comes from)
            Vec3 elbow = right.scale(out).add(0, high ? 0.9 : -0.7, 0).subtract(fwd.scale(high ? 0.2 : 0.0));
            hand(s, to, elbow, right.scale(-out * 0.3).subtract(axis), h < 0f ? 0f : in, 0.05f + 0.5f * closing, 1f);
            // (its palm to you, its fingers in toward your face and out at you: between you and his head, never back into it)
            point(s, right.scale(-out * 0.7).add(0, high ? -0.45 : 0.4, 0).subtract(axis.scale(0.4)));
            POSE.ripple[s] = 1f;
            POSE.kink[s] = 0.5f * (1f - Ease.out(Ease.span(t0, late + 2f, late + 4f))); // (folded up as it comes; and flicked open as it gets there)
        }
        POSE.handScale = 1.15f;
        POSE.agitation = 1f;
        POSE.tendrilCurl = 1.2f * Ease.out(Ease.span(t0, 3f, 11f));
        POSE.light = t0 < 3f && h >= 0f ? 15 : 13;
        steer(p, at.subtract(right.scale(0.045 * side)), t0 < 6f ? 0.65f : 0.12f, dt);
    }

    /**
     * After: black, all at once, and not a sound (as if it had been cut out of you). Then your eyes open, not all at
     * once, and he's not there; and the world comes back late, and muffled. {@code o}: ticks into it.
     */
    private static void after(float o) {
        POSE.visible = false;
        flash = recoil = 0f;
        frozen = false; // (you can move: there's nothing to move away from)
        bare = o < DARK + 4f;
        if (o < DARK) {
            black = 1f;
            duck = 1f;
            noise = tear = vignette = trauma = zoom = 0f;
            lamps = 0.5f;
            return;
        }
        float back = o - DARK;
        // (open; a half-blink shut again; open)
        lids = 1f - Ease.out(Ease.span(back, 0f, 8f));
        lids = Math.max(lids, 0.5f * Ease.hump(back, 12f, 14f, 19f));
        noise = 0.3f * (1f - Ease.out(Ease.span(back, 0f, 30f)));
        tear = 0.5f * (1f - Ease.span(back, 0f, 12f));
        vignette = 0.6f * (1f - Ease.smooth(Ease.span(back, 4f, OUT - DARK)));
        lamps = Mth.lerp(Ease.smooth(Ease.span(back, 16f, OUT - DARK)), 0.5f, 1f);
        if (Ease.span(back, 28f, 31f) > 0f && back < 31f) lamps *= 0.5f; // (one last gutter)
        duck = 0.75f * (1f - Ease.in(Ease.span(back, 0f, OUT - DARK)));
        trauma = 0.2f * (1f - Ease.span(back, 0f, 40f));
        zoom = 0.03f * (1f - Ease.out(Ease.span(back, 0f, 40f)));
    }

    // ================================================================ how he's held

    private static void reset() {
        ScarePose s = POSE;
        s.visible = false;
        s.light = 12;
        s.pivot = 1.64f;
        s.pitchDeg = s.rollDeg = 0f;
        s.stretch = 1f;
        s.bow = s.twist = s.lean = s.crouch = s.sink = s.legs = 0f;
        s.look = s.tilt = s.nod = 0f;
        s.reach[0] = s.reach[1] = 0f;
        s.kink[0] = s.kink[1] = 0f;
        s.ripple[0] = s.ripple[1] = 0f;
        for (int i = 0; i < 2; i++) s.pointX[i] = s.pointY[i] = s.pointZ[i] = 0f;
        s.feel = 1f;
        s.handScale = 1f;
        s.agitation = 0.3f;
        s.lash = s.tendrilCurl = 0f;
    }

    /** Where his head is when he stands at {@code feet}. */
    private static Vec3 head(Vec3 feet) {
        return feet.add(0, HEAD, 0);
    }

    /** Standing at {@code feet}, facing {@code facing} (level). */
    private static void stand(Vec3 feet, Vec3 facing) {
        POSE.visible = true;
        put(feet, facing);
    }

    private static void put(Vec3 feet, Vec3 facing) {
        if (actor == null) return;
        float yaw = (float) (Mth.atan2(-facing.x, facing.z) * Mth.RAD_TO_DEG);
        actor.setPos(feet.x, feet.y, feet.z);
        actor.xo = actor.xOld = feet.x;
        actor.yo = actor.yOld = feet.y;
        actor.zo = actor.zOld = feet.z;
        actor.setYRot(yaw);
        actor.yRotO = actor.yBodyRot = actor.yBodyRotO = yaw;
        actor.setYHeadRot(yaw);
        actor.yHeadRotO = yaw;
        actor.setXRot(0f);
        actor.xRotO = 0f;
    }

    /**
     * Bent from the hips (and the knees, {@code crouch}) so his head is at {@code at}, facing {@code facing}: his feet
     * go wherever that puts them (he doesn't walk: he's where he is).
     */
    private static void headAt(Vec3 at, Vec3 facing, float crouch) {
        headAt(at, facing, crouch, floor);
    }

    /** ...his feet at this height ({@code feetY}), or as near it as his back can bend to (so his head's where it's meant to be whatever the ground's done). */
    private static void headAt(Vec3 at, Vec3 facing, float crouch, double feetY) {
        float hip = (28f * Mth.cos(crouch) + 2f) / 16f;
        double base = Mth.clamp(feetY, at.y - hip - SPINE, at.y - hip + 0.45 * SPINE);
        float bow = (float) Math.acos(Mth.clamp((at.y - base - hip) / SPINE, -0.45, 1.0));
        double back = SPINE * Mth.sin(bow);
        POSE.visible = true;
        POSE.bow = bow;
        POSE.crouch = crouch;
        put(new Vec3(at.x - facing.x * back, base, at.z - facing.z * back), facing);
    }

    /** Coming down out of his height at you: his head from {@code high} to a hand's width off your face, {@code u} 0..1 of the way (gathering speed). */
    private static void swoop(Vec3 high, Vec3 eye, float u) {
        swoop(high, floor, eye, u, 0.3f, 0.3f);
    }

    /** ...from ground at this height ({@code ground}: where he was standing) to yours; his knees bent from {@code crouch0} to {@code crouch1}. */
    private static void swoop(Vec3 high, double ground, Vec3 eye, float u, float crouch0, float crouch1) {
        Vec3 to = eye.add(axis.scale(CLOSE));
        float along = Ease.in(u), down = Ease.smooth(Math.min(1f, u * 1.25f));
        Vec3 at = new Vec3(Mth.lerp(along, high.x, to.x), Mth.lerp(down, high.y, to.y), Mth.lerp(along, high.z, to.z));
        float crouch = crouch0 == crouch1 ? crouch1 * down : Mth.lerp(down, crouch0, crouch1);
        headAt(at, flat(eye.subtract(at)).lengthSqr() < 0.5 ? fwd.scale(-1) : flat(eye.subtract(at)), crouch, Mth.lerp(along, ground, floor));
        look(eye, 1f);
        POSE.stretch = 1f + 0.1f * (1f - down);
        POSE.light = 13;
    }

    /** His arms up and out wide, and back (before he comes): {@code w} how much. */
    private static void wide(Vec3 feet, Vec3 facing, float w, float curl) {
        if (w <= 0f) return;
        Vec3 r = new Vec3(-facing.z, 0, facing.x);
        for (int s = 0; s < 2; s++) {
            float out = s == 0 ? -1f : 1f;
            Vec3 at = feet.add(0, 3.05, 0).add(r.scale(out * -1.55)).add(facing.scale(0.35)).add(0, 0.25 * Ease.noise(now * 0.35f, seed + s), 0);
            hand(s, at, r.scale(-out).add(0, 0.8, 0), facing, w, curl, 1f);
        }
    }

    /** A hand hanging at his side (nearly), turned to you: so it's there, but not yet doing anything. */
    private static void rest(int s, Vec3 eye, float w, float curl) {
        if (actor == null) return;
        float out = s == 0 ? -1f : 1f;
        Vec3 at = eye.add(axis.scale(0.95)).add(right.scale(out * 0.72)).add(0, -0.8, 0);
        hand(s, at, right.scale(out).add(0, 0.4, 0), axis.scale(-1), w, curl, 0.8f);
    }

    /** Hanging head down, his head at {@code at} (and all the rest of him going up from it). */
    private static void hung(Vec3 at, float since) {
        POSE.visible = true;
        POSE.pivot = HEAD / 2f;
        POSE.pitchDeg = 180f;
        // (swinging, a little, as a hung thing does)
        POSE.rollDeg = 3.5f * Mth.sin(now * 0.11f) * (float) Math.exp(-since / 40f);
        POSE.light = 12;
        put(at, fwd); // (turned over, his front's the other way about)
    }

    /**
     * His arms hanging straight down from where he hangs, past your face, a hand either side of what you can see, one
     * lower than the other; limp, swinging the least bit. {@code down} 0 (still up out of sight) .. 1; {@code drawn}
     * 0..1: drawn back up, and shut (before he lets go).
     */
    private static void dangle(Vec3 eye, float down, float drawn) {
        for (int s = 0; s < 2; s++) {
            float out = s == 0 ? 1f : -1f; // (hung head down, turned over about his shoulders, facing the way you are: his right's your right)
            double sway = 0.03 * Mth.sin(now * 0.21f + s * 2.4f);
            double high = Mth.lerp(down, 0.95f, s == 0 ? -0.2f : 0.02f) + 0.5 * drawn;
            Vec3 h = eye.add(fwd.scale(0.5 + sway * 0.5)).add(right.scale(out * 0.42 + sway)).add(0, high, 0);
            hand(s, h, right.scale(out).add(fwd.scale(0.3)), fwd.scale(-1).add(right.scale(-out * 0.4)), 1f, Mth.lerp(drawn, 0.32f, 0.85f), 0.35f);
        }
        POSE.feel = 0.25f;
    }

    /**
     * On all fours: flat along the ground, his knees up past his back, his hands coming down one after the other, his
     * head lifted to you. {@code going} 0 still .. 1 at full pace; {@code rise} 0..1 as he comes up out of it.
     */
    private static void crawl(Vec3 feet, Vec3 facing, Vec3 eye, float a, float going, float rise) {
        POSE.visible = true;
        float down = 1f - rise;
        float stride = Ease.held(a, 2f) * 0.9f; // (on twos: each limb's there, then further on)
        POSE.sink = 1.28f * down + 0.03f * Mth.sin(stride) * going;
        POSE.bow = 1.42f * down;
        POSE.legs = down;
        Vec3 r = new Vec3(-facing.z, 0, facing.x);
        for (int s = 0; s < 2; s++) {
            float step = Mth.sin(stride + s * Mth.PI) * going;
            POSE.thighX[s] = -2.0f + 0.28f * step;
            POSE.thighOut[s] = 0.62f;
            POSE.knee[s] = 2.4f - 0.2f * step;
            float out = s == 0 ? -1f : 1f;
            // each hand: planted, lifted and thrown forward, planted
            float reach = Mth.sin(stride + (1 - s) * Mth.PI) * going;
            Vec3 h = feet.add(facing.scale(1.55 + 0.45 * reach)).add(r.scale(out * -0.62)).add(0, 0.02 + 0.22 * Math.max(0f, Mth.cos(stride + (1 - s) * Mth.PI)) * going, 0);
            hand(s, h, r.scale(-out).add(0, 1.2, 0), new Vec3(0, -1, 0).add(facing.scale(0.3)), down, 0.05f, 1f);
        }
        POSE.handScale = 1.2f;
        POSE.agitation = 0.5f + 0.5f * going;
        POSE.tilt = side * (0.5f + 0.5f * twitch(a, 13)) * down;
        POSE.light = 11;
        look(eye, 1f);
        put(feet, facing);
    }

    private static void look(Vec3 at, float w) {
        POSE.look = w;
        POSE.lookX = at.x;
        POSE.lookY = at.y;
        POSE.lookZ = at.z;
    }

    private static void hand(int s, Vec3 at, Vec3 elbow, Vec3 palm, float w, float curl, float spread) {
        POSE.reach[s] = Mth.clamp(w, 0f, 1f);
        POSE.handX[s] = at.x;
        POSE.handY[s] = at.y;
        POSE.handZ[s] = at.z;
        POSE.elbowX[s] = (float) elbow.x;
        POSE.elbowY[s] = (float) elbow.y;
        POSE.elbowZ[s] = (float) elbow.z;
        POSE.palmX[s] = (float) palm.x;
        POSE.palmY[s] = (float) palm.y;
        POSE.palmZ[s] = (float) palm.z;
        POSE.curl[s] = curl;
        POSE.spread[s] = spread;
        POSE.pointX[s] = POSE.pointY[s] = POSE.pointZ[s] = 0f;
    }

    /** And the way that hand points (wrist to fingers): after {@link #hand}, which leaves it to the arm. */
    private static void point(int s, Vec3 way) {
        POSE.pointX[s] = (float) way.x;
        POSE.pointY[s] = (float) way.y;
        POSE.pointZ[s] = (float) way.z;
    }

    /** Now and then (about one moment in six), -1 or 1, held for three ticks: a jerk, and it stays there. Otherwise 0. */
    private static float twitch(float time, int salt) {
        int i = Mth.floor(time / 3f);
        float v = Ease.hash(i, seed + salt);
        return Math.abs(v) > 0.84f ? Math.signum(v) : 0f;
    }

    /** Your eyes shutting and opening by themselves: {@code since} ticks since they began to, {@code shut} how long they stay shut. 0 open .. 1 shut. */
    private static float blink(float since, float shut) {
        if (since < 0f) return 0f;
        if (since < 2f) return Ease.in(since / 2f) * 0.2f + 0.8f * Ease.smooth(since / 2f);
        if (since < 2f + shut) return 1f;
        return 1f - Ease.out((since - 2f - shut) / 3f);
    }

    // ================================================================ the world round you

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 0) : f.normalize();
    }

    /** The way you're facing, level: whatever you're looking up or down at (straight up, straight down: still a way). */
    private static Vec3 heading(LocalPlayer p) {
        return Vec3.directionFromRotation(0f, p.getYRot());
    }

    /** {@code v} (level), turned {@code degrees} to the right. */
    private static Vec3 turn(Vec3 v, float degrees) {
        float r = degrees * Mth.DEG_TO_RAD, c = Mth.cos(r), s = Mth.sin(r);
        return new Vec3(v.x * c - v.z * s, 0, v.x * s + v.z * c);
    }

    /** How far it's clear from {@code from} along {@code dir}, up to {@code max}. */
    private static double clear(LocalPlayer p, Vec3 from, Vec3 dir, double max) {
        HitResult hit = p.level().clip(new ClipContext(from, from.add(dir.scale(max)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.MISS ? max : hit.getLocation().distanceTo(from);
    }

    /** The ground under {@code at} (or your own level, if there's none near): where his feet go. */
    private static Vec3 ground(LocalPlayer p, Vec3 at) {
        Vec3 top = new Vec3(at.x, at.y + 0.2, at.z);
        HitResult hit = p.level().clip(new ClipContext(top, top.add(0, -5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return new Vec3(at.x, hit.getType() == HitResult.Type.MISS ? p.getY() : hit.getLocation().y, at.z);
    }

    /** Breathing, right at your back. */
    private static void breathe(LocalPlayer p, double behind) {
        Vec3 back = p.getEyePosition().subtract(heading(p).scale(behind));
        at(ModSounds.BREATH.get(), back, 1f, 0.8f);
    }

    private static void sound(SoundEvent s, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    private static void at(SoundEvent s, Vec3 pos, float volume, float pitch) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(s, SoundSource.HOSTILE, volume, pitch, R, pos.x, pos.y, pos.z));
    }

    /** The whole world's noise, turned down ({@code down} 0 not at all .. 1 nearly to nothing): so that when it comes back, it comes back. */
    private static void gain(Minecraft mc, float down) {
        if (Math.abs(down - ducked) < 0.01f && down > 0f) return;
        if (down == 0f && ducked == 0f) return;
        float full = mc.options.getSoundSourceVolume(SoundSource.MASTER);
        if (full <= 0f) return; // (it's off anyway; and "to nothing" would stop every sound dead)
        mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, Math.max(0.02f, full * (1f - 0.86f * Mth.clamp(down, 0f, 1f))));
        ducked = down;
    }

    // ================================================================ your own head and eyes

    /** Your head, drawn round toward {@code at}: {@code pull} how hard (0.05 a suggestion .. 0.6 wrenched). You can fight it. */
    private static void steer(LocalPlayer p, Vec3 at, float pull, float dt) {
        if (dt <= 0f) return;
        Vec3 to = at.subtract(p.getEyePosition());
        if (to.lengthSqr() < 1e-4) return;
        float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG), pitch = (float) -(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
        float k = 1f - (float) Math.exp(-pull * dt);
        float dy = Mth.wrapDegrees(yaw - p.getYRot()) * k, dp = (Mth.clamp(pitch, -85f, 85f) - p.getXRot()) * k;
        p.setYRot(p.getYRot() + dy);
        p.yRotO += dy;
        p.setXRot(Mth.clamp(p.getXRot() + dp, -90f, 90f));
        p.xRotO = Mth.clamp(p.xRotO + dp, -90f, 90f);
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (kind == ANY) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        float yawWas = p.getYRot(), pitchWas = p.getXRot();
        frame(mc, p, (float) event.getPartialTick());
        // (wherever your head's been drawn to this frame, the picture goes with it at once)
        event.setYaw(event.getYaw() + Mth.wrapDegrees(p.getYRot() - yawWas));
        event.setPitch(event.getPitch() + (p.getXRot() - pitchWas) + recoil);
        if (trauma > 0.01f) {
            float amount = trauma * trauma;
            event.setYaw(event.getYaw() + 4.5f * amount * Ease.shake(now * 2.2f, seed));
            event.setPitch(event.getPitch() + 4f * amount * Ease.shake(now * 2.2f, seed + 101));
            event.setRoll(event.getRoll() + 5f * amount * Ease.shake(now * 1.7f, seed + 202));
        }
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (kind != ANY && zoom != 0f) event.setFOV(event.getFOV() * (1f + zoom));
    }

    /** You stand there (while he's on you: not for long). */
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (kind == ANY || !frozen) return;
        Input in = event.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
    }

    /** Not your hand, nor what's in it: not while he's that near. */
    public static void onRenderHand(net.neoforged.neoforge.client.event.RenderHandEvent event) {
        if (kind != ANY && bare) event.setCanceled(true);
    }

    /** Nor the hotbar, nor anything else that isn't his. */
    public static void onGuiLayer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre event) {
        if (kind == ANY || !bare || event.getName().equals(LAYER) || event.getName().equals(STATIC)) return;
        if (outAt >= 0 && event.getName().equals(DARKNESS)) return; // (he's gone: the dark's the dark again)
        event.setCanceled(true);
    }

    // ================================================================ over the picture

    public static void render(GuiGraphics g, DeltaTracker delta) {
        if (kind == ANY) return;
        int w = g.guiWidth(), h = g.guiHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (vignette > 0.01f) {
            // (the game's own: dark at the edges, the more the more of it there is; twice over when it's nearly shut)
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            for (float left = vignette * 1.6f; left > 0.01f; left -= 1f) {
                float v = Math.min(1f, left);
                g.setColor(v, v, v, 1f);
                g.blit(VIGNETTE, 0, 0, -90, 0f, 0f, w, h, w, h);
            }
            g.setColor(1f, 1f, 1f, 1f);
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
        }
        if (noise > 0.01f) {
            StaticEffect.drawNoise(g, Math.min(1f, noise));
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
        if (tear > 0.01f) {
            // the picture tearing: a few lines, somewhere else every other tick
            int when = Mth.floor(now / 2f);
            int lines = (int) (4 * tear * (0.5f + 0.5f * Math.abs(Ease.hash(when, seed + 300))));
            for (int i = 0; i < lines; i++) {
                int y = (int) ((Ease.hash(when * 7 + i, seed + 301) * 0.5f + 0.5f) * h);
                int tall = 1 + (int) (Math.abs(Ease.hash(when * 7 + i, seed + 302)) * h / 45f);
                g.fill(0, y, w, y + tall, Ease.hash(when * 7 + i, seed + 303) > 0f ? 0x70000000 : 0x48DDDDDD);
            }
        }
        if (flash > 0.01f) g.fill(0, 0, w, h, (int) (Mth.clamp(flash, 0f, 1f) * 255) << 24 | 0xFFFFFF);
        if (lids > 0.001f) {
            // your eyelids: down from the top and (less) up from the bottom, soft at their edges
            float shut = Mth.clamp(lids, 0f, 1f);
            int top = (int) (h * 0.58f * shut), bottom = (int) (h * 0.46f * shut), soft = Math.max(2, h / 14);
            g.fill(0, 0, w, top, 0xFF000000);
            g.fillGradient(0, top, w, top + soft, 0xFF000000, 0);
            g.fill(0, h - bottom, w, h, 0xFF000000);
            g.fillGradient(0, h - bottom - soft, w, h - bottom, 0, 0xFF000000);
            if (shut > 0.97f) g.fill(0, 0, w, h, 0xFF000000);
        }
        if (black > 0.004f) g.fill(0, 0, w, h, (int) (Mth.clamp(black, 0f, 1f) * 255) << 24);
        RenderSystem.disableBlend();
    }
}
