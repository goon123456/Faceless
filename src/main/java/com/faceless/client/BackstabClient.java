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
 * move. Everyone near sees the stabs land (the victim jolts forward each time) and the victim fall forward
 * onto their face. If you're the one who dies, your death screen waits until you've hit the ground.
 */
public final class BackstabClient {
    private BackstabClient() {}

    public static final ResourceLocation LETTERBOX = Faceless.id("letterbox");
    private static final Method SET_POSITION = ObfuscationReflectionHelper.findMethod(Camera.class, "setPosition", Vec3.class);

    /** Attacker id -> victim id, and victim id -> the tick (ours) it started: every backstab we can see. */
    private static final Map<Integer, Integer> ATTACKERS = new HashMap<>();
    private static final Map<Integer, Integer> VICTIMS = new HashMap<>();
    private static int ticks;

    // our own scene (we're in it)
    private static boolean watching;

    /** Is a knife scene being shown to you right now (it has the camera)? */
    public static boolean watching() {
        return watching;
    }
    private static int start, attackerId, victimId;
    private static CameraType savedCamera;
    private static float lockYaw, lockPitch;
    private static Vec3 center = Vec3.ZERO, side = Vec3.ZERO;
    private static float distance;
    private static Screen heldDeathScreen;
    private static int deathScreenAt = -1;
    // letterbox: sliding in (bars on) or out (off) since barsAt. Off, and long gone, to begin with.
    private static boolean bars;
    private static int barsAt = -100;
    // this frame's camera
    private static Vec3 camPos = Vec3.ZERO;

    /** How many ticks into the scene this attacker is (with the partial tick), or -1 if they aren't stabbing anyone. */
    public static float sceneTime(LivingEntity attacker, float partial) {
        Integer victim = ATTACKERS.get(attacker.getId());
        Integer start = victim == null ? null : VICTIMS.get(victim);
        return start == null ? -1f : ticks - start + partial;
    }

    /** Is this entity stabbing someone in the back right now? (Its swings are all stabs.) */
    public static boolean stabbing(LivingEntity e) {
        return ATTACKERS.containsKey(e.getId());
    }

    // ================================================================ starting and ending

    public static void onPayload(int attacker, int victim, boolean begin) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.level == null) return;
        if (begin) {
            ATTACKERS.put(attacker, victim);
            VICTIMS.put(victim, ticks);
            if (me.getId() == attacker || me.getId() == victim) startWatching(mc, me, attacker, victim);
            return;
        }
        ATTACKERS.remove(attacker);
        VICTIMS.remove(victim);
        // the one who died keeps watching until they've hit the ground (then their death screen)
        if (watching && attackerId == attacker && !(me.getId() == victim && (me.isDeadOrDying() || heldDeathScreen != null))) {
            stopWatching(mc);
        }
    }

    private static void startWatching(Minecraft mc, LocalPlayer me, int attacker, int victim) {
        Entity a = mc.level.getEntity(attacker), v = mc.level.getEntity(victim);
        if (a == null || v == null) return;
        // whatever you had open (a conversation, your inventory) is gone: this is happening now
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen)) mc.setScreen(null);
        if (!watching) savedCamera = mc.options.getCameraType();
        watching = true;
        start = ticks;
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
        center = a.position().add(v.position()).scale(0.5).add(0, 1.02, 0);
        Vec3 left = new Vec3(-dir.z, 0, dir.x), right = left.scale(-1);
        float roomLeft = room(mc, me, left), roomRight = room(mc, me, right);
        side = roomRight >= roomLeft - 0.3f ? right : left;
        distance = Mth.clamp(Math.max(roomLeft, roomRight) - 0.45f, 1.2f, 3.1f);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static float room(Minecraft mc, Entity me, Vec3 way) {
        Vec3 to = center.add(way.scale(3.6)).add(0, 0.3, 0);
        var hit = mc.level.clip(new ClipContext(center, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
        return (float) hit.getLocation().distanceTo(center);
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
        for (Iterator<Map.Entry<Integer, Integer>> it = VICTIMS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Integer> e = it.next();
            if (ticks - e.getValue() > Backstab.LENGTH + 100) {
                it.remove();
                ATTACKERS.values().remove(e.getKey());
            }
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        if (watching) stopWatching(Minecraft.getInstance());
        ATTACKERS.clear();
        VICTIMS.clear();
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

    private static float seconds(float partial) {
        return (ticks - start + partial) / 20f;
    }

    private static float ease(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    /** Beside the two of them, slowly closing in; a jolt each time the knife goes in; down with them at the end. */
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (!watching || mc.player == null) return;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        // you don't turn your head either
        LocalPlayer me = mc.player;
        me.setYRot(lockYaw);
        me.setXRot(lockPitch);
        me.yRotO = lockYaw;
        me.xRotO = lockPitch;

        float partial = (float) event.getPartialTick();
        float t = (ticks - start) + partial; // ticks
        float drop = ease((t - Backstab.KILL) / 24f);
        float orbit = (Mth.clamp(t / Backstab.LENGTH, 0f, 1f) - 0.5f) * 14f * Mth.DEG_TO_RAD;
        Vec3 way = side.yRot(orbit);
        float dist = distance * (1.06f - 0.14f * ease(t / 70f));
        camPos = center.add(way.scale(dist)).add(0, 0.22 - 0.38 * drop, 0);
        Vec3 look = center.add(0, -0.30 * drop, 0).subtract(camPos);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
        float shake = 0f;
        for (int i = 0; i < Backstab.STABS.length; i++) {
            float since = t - Backstab.STABS[i];
            if (since >= 0f) shake += (i == Backstab.STABS.length - 1 ? 2.4f : 1.0f) * (float) Math.exp(-since / 3.2f) * Mth.sin(since * 2.3f);
        }
        event.setYaw(yaw + shake * 0.4f);
        event.setPitch(pitch + shake);
        event.setRoll(shake * 0.6f);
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
        event.setFOV(Math.min(event.getFOV(), 58.0));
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
        float since = ease((ticks - barsAt + partial) / 8f);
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

    // ================================================================ the victim: jolts, then face down

    private static boolean pushed;
    private static int heldDeathTime;

    /** (Lowest priority, and only if nobody else cancelled it, so the matching Post always comes.) */
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        Integer since = VICTIMS.get(p.getId());
        pushed = false;
        if (since == null) return;
        float partial = event.getPartialTick();
        float angle;
        float lift = 0f;
        if (p.deathTime > 0) {
            // forward, onto their face (instead of the usual topple sideways)
            float f = Mth.clamp((p.deathTime + partial - 1f) / 13f, 0f, 1f);
            angle = 90f * f * f;
            lift = 0.14f * f;
            heldDeathTime = p.deathTime;
            p.deathTime = 0;
        } else {
            float t = ticks - since + partial;
            angle = 0f;
            for (int i = 0; i < Backstab.STABS.length; i++) {
                float s = t - Backstab.STABS[i];
                if (s >= 0f) angle += (i == Backstab.STABS.length - 1 ? 14f : 9f) * (float) Math.exp(-s / 4f) * Math.min(1f, s / 1.5f);
            }
            heldDeathTime = -1;
        }
        if (angle <= 0.01f && heldDeathTime < 0) return;
        float body = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot) * Mth.DEG_TO_RAD;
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
