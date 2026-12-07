package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.haunt.Backstab;
import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Quaternionf;

/**
 * A backstab, on screen. If it's yours (either end of the knife), your camera leaves your eyes and
 * watches the two of you from the side, black bars top and bottom, nothing else on screen, and you can't
 * move. Everyone near sees it: how the two of them move is {@link BackstabPose} (and {@link VillagerKnife} for one of
 * his villagers), all of it timed from the moment it began. If you're the one who dies, your death screen waits
 * until you've hit the ground.
 */
public final class BackstabClient {
    private BackstabClient() {}

    public static final ResourceLocation LETTERBOX = Faceless.id("letterbox");
    private static final Method SET_POSITION = ObfuscationReflectionHelper.findMethod(Camera.class, "setPosition", Vec3.class);

    /** How long (ticks) a scene that's called off early takes to let go of the two of them: they ease out of it. */
    private static final float FADE = 6f;

    /** One backstab we can see. */
    static final class Scene {
        final int attacker, victim;
        /** The tick (ours) it began, and the tick it was called off (-1: still going). */
        final int start;
        int end = -1;
        /** Something of its own, so no two go quite the same way. */
        final int seed;
        /**
         * How the two of them stand to each other (measured while both are there: see BackstabPose): blocks apart, how
         * much higher the victim's feet are, the way the knife points (degrees), how tall the victim is, whether they
         * stand upright like a person, how far their back is from their middle, and who's holding the knife.
         */
        float apart = 0.85f, rise, facing, tall = 1.8f, back = 0.12f;
        boolean upright = true, leftHanded, attackerIsVillager, measured;

        Scene(int attacker, int victim, int start) {
            this.attacker = attacker;
            this.victim = victim;
            this.start = start;
            this.seed = start * 31 + attacker * 7 + victim;
        }

        /** Ticks since it began (with the partial tick). */
        float time(float partial) {
            return ticks - start + partial;
        }

        /** 1 while it's going; called off early, down to 0 over a few ticks (so nobody snaps back to standing). */
        float fade(float partial) {
            return end < 0 ? 1f : 1f - Ease.smooth((ticks - end + partial) / FADE);
        }

        /** The other one in it, if we can see them. */
        @javax.annotation.Nullable
        LivingEntity other(LivingEntity e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) return null;
            return mc.level.getEntity(e.getId() == attacker ? victim : attacker) instanceof LivingEntity l ? l : null;
        }
    }

    /** Every backstab we can see, under its attacker's id and under its victim's. */
    private static final Map<Integer, Scene> SCENES = new HashMap<>();
    private static int ticks;

    // our own scene (we're in it)
    private static boolean watching;

    /** Is a knife scene being shown to you right now (it has the camera)? */
    public static boolean watching() {
        return watching;
    }
    private static int start, seed, attackerId, victimId;
    private static CameraType savedCamera;
    private static float lockYaw, lockPitch;
    private static Vec3 center = Vec3.ZERO, side = Vec3.ZERO, forward = Vec3.ZERO;
    private static float distance;
    private static Screen heldDeathScreen;
    private static int deathScreenAt = -1;
    // letterbox: sliding in (bars on) or out (off) since barsAt. Off, and long gone, to begin with.
    private static boolean bars;
    private static int barsAt = -100;
    // this frame's camera (and how much the picture's pushed in by a stab)
    private static Vec3 camPos = Vec3.ZERO;
    private static float fovPunch;

    /** The backstab this one's in (either end of the knife), or null. */
    @javax.annotation.Nullable
    static Scene sceneOf(LivingEntity e) {
        return SCENES.isEmpty() ? null : SCENES.get(e.getId());
    }

    /** How many ticks into the scene this attacker is (with the partial tick), or -1 if they aren't stabbing anyone. */
    public static float sceneTime(LivingEntity attacker, float partial) {
        Scene s = sceneOf(attacker);
        return s == null || s.attacker != attacker.getId() ? -1f : s.time(partial);
    }

    /** Is this entity stabbing someone in the back right now? */
    public static boolean stabbing(LivingEntity e) {
        Scene s = sceneOf(e);
        return s != null && s.attacker == e.getId() && s.end < 0;
    }

    // ================================================================ starting and ending

    public static void onPayload(int attacker, int victim, boolean begin) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null) return;
        if (begin) {
            Scene s = new Scene(attacker, victim, ticks);
            SCENES.put(attacker, s);
            SCENES.put(victim, s);
            if (me.getId() == attacker || me.getId() == victim) startWatching(mc, me, s);
            return;
        }
        // (it isn't forgotten at once: the two of them ease out of whatever they were in the middle of)
        Scene s = SCENES.get(attacker);
        if (s != null && s.victim == victim && s.end < 0) s.end = ticks;
        // the one who died keeps watching until they've hit the ground (then their death screen)
        if (watching && attackerId == attacker && !(me.getId() == victim && (me.isDeadOrDying() || heldDeathScreen != null))) {
            stopWatching(mc);
        }
    }

    private static void startWatching(Minecraft mc, LocalPlayer me, Scene scene) {
        int attacker = scene.attacker, victim = scene.victim;
        Entity a = mc.level.getEntity(attacker), v = mc.level.getEntity(victim);
        if (a == null || v == null) return;
        // whatever you had open (a conversation, your inventory) is gone: this is happening now
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)) mc.setScreen(null);
        if (!watching) savedCamera = mc.options.getCameraType();
        watching = true;
        start = ticks;
        seed = scene.seed;
        attackerId = attacker;
        victimId = victim;
        lockYaw = me.getYRot();
        lockPitch = me.getXRot();
        bars = true;
        barsAt = ticks;
        deathScreenAt = -1;
        heldDeathScreen = null;
        // beside the two of them, on whichever side has room
        Vec3 dir = v.position().subtract(a.position()).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, a.getYRot()) : dir.normalize();
        forward = dir;
        center = a.position().add(v.position()).scale(0.5).add(0, 1.02, 0);
        // (the knife's side, if there's about as much room there: that's where there's something to see)
        boolean leftHanded = a instanceof LivingEntity l && l.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        Vec3 knife = new Vec3(-dir.z, 0, dir.x).scale(leftHanded ? -1 : 1), other = knife.scale(-1);
        float roomKnife = room(mc, me, center, knife), roomOther = room(mc, me, center, other);
        side = roomKnife >= roomOther - 0.3f ? knife : other;
        distance = Mth.clamp(Math.max(roomKnife, roomOther) - 0.45f, 1.2f, 3.1f);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    /** How far it's clear from {@code from}, going {@code way} (and a little up), out to 3.6 blocks. */
    private static float room(Minecraft mc, Entity me, Vec3 from, Vec3 way) {
        Vec3 to = from.add(way.scale(3.6)).add(0, 0.3, 0);
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
        return (float) hit.getLocation().distanceTo(from);
    }

    private static void stopWatching(Minecraft mc) {
        if (!watching) return;
        watching = false;
        bars = false;
        barsAt = ticks;
        if (savedCamera != null) mc.options.setCameraType(savedCamera);
        savedCamera = null;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        ticks++;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (watching && deathScreenAt >= 0 && ticks >= deathScreenAt) {
            Screen screen = heldDeathScreen;
            heldDeathScreen = null;
            deathScreenAt = -1;
            stopWatching(mc);
            if (screen != null && mc.player.isDeadOrDying()) mc.setScreen(screen);
        }
        // something went wrong (we never heard the end): don't stay stuck in it
        if (watching && ticks - start > Backstab.LENGTH + 80) stopWatching(mc);
        for (Iterator<Scene> it = SCENES.values().iterator(); it.hasNext(); ) {
            Scene s = it.next();
            if ((s.end >= 0 && ticks - s.end > FADE) || ticks - s.start > Backstab.LENGTH + 100) it.remove();
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (watching) stopWatching(Minecraft.getInstance());
        SCENES.clear();
        heldDeathScreen = null;
        deathScreenAt = -1;
    }

    /**
     * Your death screen waits until you've fallen. (While you're dead with no screen up, the game asks for
     * a new one every tick: those are turned away too, and the first one, with how you died on it, kept.)
     */
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!watching || !(event.getNewScreen() instanceof DeathScreen)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.getId() != victimId) return;
        if (heldDeathScreen == null) {
            heldDeathScreen = event.getNewScreen();
            deathScreenAt = ticks + 28;
        }
        event.setCanceled(true);
    }

    // ================================================================ the camera

    /** How hard each stab hits the picture (the third's wild, the last is the heavy one), and the twist that ends it. */
    private static final float[] HIT = {0.8f, 0.7f, 1.0f, 1.25f};
    private static final float TWIST = 1.5f;

    /**
     * Beside the two of them, slowly closing in until the last stab; each stab knocks it (in a touch, and a roll that
     * rings off), on the very tick it lands; after the kill it sinks with the body and comes to rest. Never quite
     * still: someone's holding it.
     */
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (!watching || mc.player == null || mc.level == null) return;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        // you don't turn your head either
        LocalPlayer me = mc.player;
        me.setYRot(lockYaw);
        me.setXRot(lockPitch);
        me.yRotO = lockYaw;
        me.xRotO = lockPitch;
        // (and being stabbed doesn't tip the whole picture over the way being hit does: the knocks are below)
        if (me.getId() == victimId) me.hurtTime = 0;

        float partial = (float) event.getPartialTick();
        float t = (ticks - start) + partial; // ticks
        int last = Backstab.STABS.length - 1;
        // round them a little, slow to start and to stop; in close by the last stab; down and back out a little after
        float orbit = (Ease.smooth(t / Backstab.LENGTH) - 0.5f) * 14f * Mth.DEG_TO_RAD;
        float opening = 1f - Ease.out(Ease.span(t, 0f, 8f));
        float closing = Ease.smooth(Ease.span(t, Backstab.GRIP, Backstab.STABS[last])) + 0.12f * Ease.smooth(Ease.span(t, Backstab.STABS[last], Backstab.KILL));
        float settle = Ease.smooth(Ease.span(t, Backstab.KILL + 1f, Backstab.KILL + 24f));
        float dist = 1.08f - 0.05f * opening - 0.2f * closing + 0.15f * settle;

        // the knocks: all at once on the tick, then dying away
        float yaw = 0f, pitch = 0f, roll = 0f, punch = 0f;
        fovPunch = 0f;
        for (int i = 0; i <= Backstab.STABS.length; i++) {
            float since = t - (i <= last ? Backstab.STABS[i] : Backstab.KILL);
            if (since < 0f || since > 16f) continue;
            float hard = i <= last ? HIT[i % HIT.length] : TWIST;
            float way = Ease.hash(i, seed) >= 0f ? 1f : -1f; // (no two the same way round)
            float in = (float) Math.exp(-since * 0.42f);
            punch += 0.05f * hard * in;
            fovPunch += 1.2f * hard * (float) Math.exp(-since / 2.8f);
            roll += 1.1f * hard * way * Ease.ring(since + 0.55f, 0.21f, 0.36f);
            pitch += 0.5f * hard * Ease.ring(since + 0.3f, 0.27f, 0.4f);
            yaw -= 0.3f * hard * way * Ease.ring(since + 0.2f, 0.17f, 0.4f);
        }
        // a hand holding it
        float hand = 1f + 0.5f * closing;
        yaw += 0.2f * hand * Ease.shake(t * 0.7f, seed);
        pitch += 0.16f * hand * Ease.shake(t * 0.7f, seed + 5);
        roll += 0.1f * hand * Ease.shake(t * 0.55f, seed + 9);

        // what it looks at: the two of them, then where the body's gone down (in front of where they stood)
        Vec3 target = center.add(forward.scale(0.5 * settle)).add(0, -0.34 * settle, 0);
        Vec3 way = side.yRot(orbit);
        Vec3 want = center.add(way.scale(distance * (dist - punch))).add(0, 0.22 - 0.4 * settle, 0);
        // (never through a wall: only as far out from them as there's room, this very frame)
        Vec3 out = want.subtract(target);
        double far = out.length();
        var hit = mc.level.clip(new ClipContext(target, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
        double clear = hit.getLocation().distanceTo(target) - 0.3;
        camPos = clear < far && far > 1e-3 ? target.add(out.scale(Math.max(clear, 0.5) / far)) : want;

        Vec3 look = target.subtract(camPos);
        event.setYaw((float) Math.toDegrees(Math.atan2(-look.x, look.z)) + yaw);
        event.setPitch((float) Math.toDegrees(Math.atan2(-look.y, Math.sqrt(look.x * look.x + look.z * look.z))) + pitch);
        event.setRoll(roll);
    }

    /** (The game puts the camera in place after the angles; this comes right after that.) */
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!watching || !event.usedConfiguredFov()) return;
        try {
            SET_POSITION.invoke(event.getCamera(), camPos);
        } catch (ReflectiveOperationException e) {
            Faceless.LOGGER.warn("Backstab camera", e);
            stopWatching(Minecraft.getInstance());
            return;
        }
        event.setFOV(Math.min(event.getFOV(), 58.0) - fovPunch);
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (watching) event.setCanceled(true);
    }

    /** No names floating over anyone's head in the shot. */
    public static void onNameTag(net.neoforged.neoforge.client.event.RenderNameTagEvent event) {
        if (watching) event.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    // ================================================================ on screen: just the two of you

    public static void onGuiLayer(RenderGuiLayerEvent.Pre event) {
        if (watching && !event.getName().equals(LETTERBOX)) event.setCanceled(true);
    }

    public static void renderLetterbox(GuiGraphics g, DeltaTracker delta) {
        float partial = delta.getGameTimeDeltaPartialTick(false);
        float since = Ease.smooth((ticks - barsAt + partial) / 8f);
        float k = bars ? since : 1f - since;
        if (k <= 0.001f) return;
        int w = g.guiWidth(), h = g.guiHeight();
        int bar = Math.round(h * 0.12f * k);
        g.fill(0, 0, w, bar, 0xFF000000);
        g.fill(0, h - bar, w, h, 0xFF000000);
    }

    // ================================================================ you can't move

    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!watching) return;
        Input in = event.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!watching) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    // ================================================================ the victim, where bodies aren't left lying

    private static boolean pushed;
    private static int heldDeathTime;

    /**
     * Only seen in a world without bodies (with them, the one who died isn't drawn: their body is, and it's that which
     * falls): forward onto their face instead of the game's topple sideways, gathering speed, a small bounce as they
     * land. What they do while they're alive is all in {@link BackstabPose}.
     * (Lowest priority, and only if nobody else cancelled it, so the matching Post always comes.)
     */
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        pushed = false;
        heldDeathTime = -1;
        if (p.deathTime <= 0 || sceneOf(p) == null || sceneOf(p).victim != p.getId()) return;
        float fallen = p.deathTime + event.getPartialTick() - 1f;
        float angle = 90f * Ease.in(fallen / 11f) - 6f * Ease.ring(fallen - 11f, 0.12f, 0.45f);
        float lift = 0.14f * Ease.smooth(fallen / 11f);
        heldDeathTime = p.deathTime;
        p.deathTime = 0;
        float body = Mth.rotLerp(event.getPartialTick(), p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
        float fx = -Mth.sin(body), fz = Mth.cos(body); // the way they face
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(0f, lift, 0f);
        ps.mulPose(new Quaternionf().rotationAxis(angle * Mth.DEG_TO_RAD, fz, 0f, -fx));
        pushed = true;
    }

    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (heldDeathTime > 0) event.getEntity().deathTime = heldDeathTime;
        heldDeathTime = -1;
        if (pushed) event.getPoseStack().popPose();
        pushed = false;
    }
}
