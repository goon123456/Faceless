package com.faceless.client;

import com.faceless.haunt.PlayerGestures;
import com.faceless.item.CamcorderItem;
import com.faceless.item.FlashlightItem;
import com.faceless.item.WalkieTalkieItem;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * How a player carries themselves, as everyone sees them (and as they see themselves from outside).
 *
 * <p>Hurt: under half their health they start to stoop, a hand goes to the wound, the head hangs, and they limp (one
 * leg takes short steps, and the whole of them drops onto it); near the end they sway where they stand. Being hit
 * knocks them: the head goes back, the arms come away from the body, and they fold over it after.
 *
 * <p>Out of breath: sprint for long enough and it shows in the run (the head goes down, the shoulders roll); stop,
 * and they bend over with their hands on their knees, heaving, until they've got it back.
 *
 * <p>Sick: a cough doubles them over, a fist up at the mouth; one that brings blood up keeps them down there longer.
 *
 * <p>What's in their hands: a lit flashlight is held up and out where they're looking (lower at a run); the camcorder
 * is brought up to the eye in both hands; the walkie-talkie is lifted to the mouth to talk, to the ear when someone
 * answers, and looked at when its dial's turned; a page is held up in both hands, head down over it.
 *
 * <p>All of it worked out here, on each player's own game, from what every game already knows about the others (their
 * health, whether they're running, what they hold), plus a word from the server for the things it can't see (see
 * haunt/PlayerGestures). Nothing here changes how anyone moves or what they can do.
 */
public final class PlayerPose {
    private PlayerPose() {}

    /** Under this much of their health it starts to show; at {@link #HURT_WORST} it's as bad as it gets. */
    public static final float HURT_FROM = 0.5f, HURT_WORST = 0.15f;
    /** Ticks of sprinting to be as out of breath as you get, and of rest to get all of it back. */
    private static final float WIND_UP = 200f, WIND_DOWN = 280f;
    /** Out of breath enough to have to stop and bend over for it. */
    public static final float BENT_FROM = 0.4f;
    private static final float FLINCH_TICKS = 13f;
    private static final float NEVER = -1000f;

    /** Everything about one player that isn't the game's to know. */
    public static final class State {
        Player of;
        /** 0..1: out of breath; how hurt it shows; standing still. (And each a tick ago.) */
        float winded, windedO, hurt, hurtO, still, stillO;
        /** 0..1: the flashlight up; the camcorder at the eye. */
        float light, lightO, cam, camO;
        /** When they were last hit (by their own age), and which way it knocked them (-1..1). */
        float flinchAt = NEVER, flinchSide;
        int lastHurtTime;
        /** What they're doing (haunt/PlayerGestures), since when and until when (their own age); -1: nothing. */
        int gesture = -1;
        float gestureAt = NEVER, gestureEnd = NEVER;
        /** Which leg's the bad one: +1 their left. */
        float side = 1f;

        public float winded(float partial) {
            return Mth.lerp(partial, windedO, winded);
        }

        public float hurt(float partial) {
            return Mth.lerp(partial, hurtO, hurt);
        }

        public float still(float partial) {
            return Ease.smooth(Mth.lerp(partial, stillO, still));
        }

        /** 0..1: how far over they're bent, getting their breath back. */
        public float bent(float partial) {
            return Ease.smooth(Ease.span(winded(partial), BENT_FROM, BENT_FROM + 0.25f)) * still(partial);
        }

        public float light(float partial) {
            return Ease.smooth(Mth.lerp(partial, lightO, light));
        }

        public float cam(float partial) {
            return Ease.smooth(Mth.lerp(partial, camO, cam));
        }

        /** 0..1: how much of {@code kind} is on at this age (it comes in and goes over a few ticks). */
        public float doing(int kind, float age) {
            if (gesture != kind) return 0f;
            return Ease.smooth(Ease.span(age, gestureAt, gestureAt + 5f)) * (1f - Ease.smooth(Ease.span(age, gestureEnd - 6f, gestureEnd)));
        }

        /** Ticks into a cough (or -1), and whether it's the bad kind. */
        public float coughing(float age) {
            if (gesture != PlayerGestures.COUGH && gesture != PlayerGestures.COUGH_BLOOD) return -1f;
            float t = age - gestureAt;
            return t < 0f || age > gestureEnd ? -1f : t;
        }

        public boolean blood() {
            return gesture == PlayerGestures.COUGH_BLOOD;
        }

        /** Ticks since they were last hit (a long time, if not lately). */
        public float sinceHit(float age) {
            return age - flinchAt;
        }
    }

    private static final Map<Integer, State> STATES = new HashMap<>();

    /** How hurt someone with this much of their health left (0..1) looks, 0..1. */
    public static float hurtAt(float healthLeft) {
        return Ease.smooth(Ease.span(HURT_FROM - healthLeft, 0f, HURT_FROM - HURT_WORST));
    }

    /** How a cough goes, tick by tick, 0..1 (folded right over): two hacks, and for blood a third and a while down there. */
    public static float coughFold(float t, boolean blood) {
        if (t < 0f) return 0f;
        float fold = 0.55f * Ease.hump(t, 0f, 3f, 9f) + 0.5f * Ease.hump(t, 6f, 9f, blood ? 15f : 18f);
        if (blood) fold += 0.62f * Ease.hump(t, 12f, 16f, 30f);
        return Math.min(fold, 1f);
    }

    /** The jerk of each hack in a cough: sharp, and gone. */
    public static float coughJerk(float t, boolean blood) {
        if (t < 0f) return 0f;
        float jerk = Ease.hump(t, 0f, 1.5f, 5f) + 0.8f * Ease.hump(t, 6f, 7.5f, 11f);
        if (blood) jerk += 0.9f * Ease.hump(t, 12f, 13.5f, 18f);
        return jerk;
    }

    @Nullable
    public static State state(@Nullable Player p) {
        if (p == null) return null;
        State s = STATES.get(p.getId());
        return s != null && s.of == p ? s : null;
    }

    /** From the server: this player's doing this, for this long (see network/GesturePayload). */
    public static void gesture(int player, int kind, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(player) instanceof Player p)) return;
        State s = make(p);
        if (ticks <= 0 && kind == PlayerGestures.READ) { // (put down)
            if (s.gesture == kind) s.gestureEnd = Math.min(s.gestureEnd, p.tickCount + 6f);
            return;
        }
        // (a cough takes over from whatever they were doing; nothing takes over from a cough)
        boolean coughing = s.coughing(p.tickCount) >= 0f, cough = kind == PlayerGestures.COUGH || kind == PlayerGestures.COUGH_BLOOD;
        if (coughing && !cough) return;
        // (already at it: carry on from where they are, not from the start)
        s.gestureAt = s.gesture == kind && p.tickCount < s.gestureEnd - 6f && !cough ? s.gestureAt : p.tickCount;
        s.gesture = kind;
        s.gestureEnd = p.tickCount + (ticks > 0 ? ticks : PlayerGestures.length(kind));
    }

    private static State make(Player p) {
        State s = STATES.get(p.getId());
        if (s == null || s.of != p) {
            if (STATES.size() > 512) STATES.clear();
            s = new State();
            s.of = p;
            s.side = (p.getUUID().hashCode() & 1) == 0 ? 1f : -1f;
            s.hurt = s.hurtO = hurtAt(left(p));
            s.lastHurtTime = p.hurtTime;
            STATES.put(p.getId(), s);
        }
        return s;
    }

    private static float left(Player p) {
        return p.getMaxHealth() <= 0f ? 1f : Mth.clamp(p.getHealth() / p.getMaxHealth(), 0f, 1f);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        for (Player p : mc.level.players()) {
            State s = make(p);
            s.windedO = s.winded;
            s.hurtO = s.hurt;
            s.stillO = s.still;
            s.lightO = s.light;
            s.camO = s.cam;
            boolean up = p.isAlive() && !p.isSpectator() && !p.isCreative();
            s.winded = Mth.clamp(s.winded + (up && p.isSprinting() && !p.isInWater() && !p.isFallFlying() && !p.isPassenger() ? 1f / WIND_UP : -1f / WIND_DOWN), 0f, 1f);
            // (how hurt they look follows how hurt they are, a little behind)
            float hurt = up ? hurtAt(left(p)) : 0f;
            s.hurt += Mth.clamp(hurt - s.hurt, -0.04f, 0.08f);
            double dx = p.getX() - p.xo, dz = p.getZ() - p.zo;
            boolean moving = dx * dx + dz * dz > 0.0004 || !p.onGround() && !p.isPassenger() || p.swinging || p.isUsingItem();
            s.still = Mth.clamp(s.still + (moving ? -0.2f : 0.1f), 0f, 1f);
            boolean lit = FlashlightItem.isLit(p.getMainHandItem()) || FlashlightItem.isLit(p.getOffhandItem());
            s.light = Mth.clamp(s.light + (lit ? 0.17f : -0.2f), 0f, 1f);
            s.cam = Mth.clamp(s.cam + (CamcorderItem.recording(p) ? 0.2f : -0.25f), 0f, 1f);
            // hit: the hurt clock's been wound back up
            if (p.hurtTime > s.lastHurtTime && p.hurtTime > 0 && up) {
                s.flinchAt = p.tickCount;
                s.flinchSide = Ease.hash(p.tickCount, p.getId());
            }
            s.lastHurtTime = p.hurtTime;
            if (s.gesture >= 0 && p.tickCount > s.gestureEnd) s.gesture = -1;
            // (the walkie-talkie's gone from their hand: so has whatever they were doing with it)
            if (s.gesture >= PlayerGestures.RADIO_TALK && s.gesture <= PlayerGestures.RADIO_LOOK && radioHand(p) == null) s.gesture = -1;
        }
        if (mc.level.getGameTime() % 200 == 0) STATES.values().removeIf(s -> s.of.isRemoved() || s.of.level() != mc.level);
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }

    @Nullable
    static InteractionHand radioHand(LivingEntity e) {
        if (e.getMainHandItem().getItem() instanceof WalkieTalkieItem) return InteractionHand.MAIN_HAND;
        if (e.getOffhandItem().getItem() instanceof WalkieTalkieItem) return InteractionHand.OFF_HAND;
        return null;
    }

    private static HumanoidArm arm(Player p, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? p.getMainArm() : p.getMainArm().getOpposite();
    }

    // ================================================================ putting things back

    // (the game doesn't put these back itself between one creature and the next: the model's shared)
    private static HumanoidModel<?> moved;
    private static float bodyZ, bodyTip, headZ, headTip;

    /** Before the next creature's posed: whatever was done to the last one's model that the game won't undo. */
    public static void restore() {
        HumanoidModel<?> m = moved;
        if (m == null) return;
        moved = null;
        m.body.z = bodyZ;
        m.body.zRot = bodyTip;
        m.head.z = headZ;
        m.head.zRot = headTip;
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) pm.jacket.copyFrom(pm.body);
    }

    // ================================================================ the pose

    /** Called for every living thing that's drawn, right after its model's been animated (see mixin/LivingEntityRendererMixin). */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
        if (!(entity instanceof Player p) || !(model instanceof HumanoidModel<?> m)) return;
        State s = state(p);
        if (s == null || !p.isAlive() || p.isSpectator()) return;
        // (only on their feet: not asleep, swimming, gliding or crawling; nor run through, nor in a backstab)
        Pose pose = p.getPose();
        if (pose != Pose.STANDING && pose != Pose.CROUCHING) return;
        if (ImpalePose.on(p) || BackstabClient.sceneOf(p) != null) return;

        float age = p.tickCount + partial;
        int id = p.getId();
        float hurt = s.hurt(partial), winded = s.winded(partial), bent = s.bent(partial);
        float cough = s.coughing(age);
        float fold = PlayerPose.coughFold(cough, s.blood()), jerk = PlayerPose.coughJerk(cough, s.blood());
        float light = s.light(partial), cam = s.cam(partial);
        float talk = s.doing(PlayerGestures.RADIO_TALK, age), hear = s.doing(PlayerGestures.RADIO_HEAR, age), look = s.doing(PlayerGestures.RADIO_LOOK, age);
        float read = s.doing(PlayerGestures.READ, age);
        float hit = s.sinceHit(age);
        float flinch = hit < FLINCH_TICKS ? Ease.hump(hit, 0f, 2f, FLINCH_TICKS) : 0f;
        if (hurt <= 0f && winded <= 0.02f && cough < 0f && light <= 0f && cam <= 0f && talk + hear + look + read <= 0f && flinch <= 0f) return;

        float speed = m.riding ? 0f : Math.min(p.walkAnimation.speed(partial), 1f), walk = p.walkAnimation.position(partial);
        float standing = m.riding ? 0f : 1f;
        boolean sprint = p.isSprinting();

        // ---- which arm does what
        HumanoidArm main = p.getMainArm();
        boolean mainFull = !p.getMainHandItem().isEmpty(), offFull = !p.getOffhandItem().isEmpty();
        // the hand that goes to a wound, or up to the mouth: an empty one if there is one (the off hand first)
        HumanoidArm spare = !offFull || mainFull ? main.getOpposite() : main;
        boolean spareFree = !offFull || !mainFull;
        InteractionHand lightHand = FlashlightItem.isLit(p.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : FlashlightItem.isLit(p.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        InteractionHand radioHand = radioHand(p);

        // ---- the stoop: how far the back's bent over (and the breath in it)
        float pant = Mth.sin(age * 0.34f + id), slow = Mth.sin(age * 0.13f + id * 0.7f);
        float heave = 0.045f * pant * Math.max(bent, 0.6f * winded) + 0.02f * slow * hurt;
        float stoop = 0.17f * hurt + 0.62f * bent + 0.07f * winded * (sprint ? 1f : 0.4f) * (1f - bent) + heave;
        stoop = Math.max(stoop, 0f) * (1f - fold) + fold * (0.72f + 0.1f * jerk) + 0.12f * jerk * (1f - fold);
        // a knock: back first, and then over it
        float knock = hit < FLINCH_TICKS ? Ease.hump(hit, 0f, 1.6f, 5f) : 0f, over = hit < FLINCH_TICKS ? Ease.hump(hit, 3f, 6.5f, FLINCH_TICKS) : 0f;
        stoop += -0.16f * knock + 0.13f * over;
        // reading: a little over the page
        stoop += 0.06f * read;

        // ---- the limp: the bad leg takes short steps, and they come down onto it
        float limp = hurt * Math.min(speed * 2.5f, 1f) * standing;
        float bad = walk * 0.6662f + (s.side > 0f ? Mth.PI : 0f); // (the bad leg's own swing: forward at 0)
        float onIt = 0.5f + 0.5f * Mth.cos(bad - 2.2f); // (weight coming onto it as it passes under them)
        float drop = limp * onIt;
        // near the end they sway where they stand
        float faint = Ease.smooth(Ease.span(hurt, 0.75f, 1f)) * standing;
        float sway = faint * (0.05f * Ease.noise(age * 0.035f, id + 3) + 0.02f * Mth.sin(age * 0.11f));
        float tip = s.side * 0.09f * drop + sway + 0.1f * s.flinchSide * knock;

        bend(m, stoop * (m.crouching ? 0.45f : 1f), m.crouching ? 0f : 0.62f, standing);
        float sink = 0.9f * drop + 0.5f * bent * (0.5f + 0.5f * pant) * 0.3f;
        lower(m, sink);
        if (tip != 0f) {
            remember(m);
            m.body.zRot += tip;
            m.head.zRot += tip * 0.7f;
            // (the shoulders go with it)
            m.rightArm.y -= tip * 5f;
            m.leftArm.y += tip * 5f;
        }
        ModelPart badLeg = s.side > 0f ? m.leftLeg : m.rightLeg;
        badLeg.xRot *= 1f - 0.55f * limp;

        // ---- the head
        float hang = 0.14f * hurt + 0.32f * bent + 0.5f * fold + 0.1f * jerk + 0.12f * winded * (sprint ? 1f : 0f) * (1f - bent)
                - 0.3f * knock + 0.2f * over + 0.03f * pant * bent;
        m.head.xRot = m.head.xRot * (1f - 0.5f * Math.max(bent, fold)) + hang;
        m.head.yRot *= 1f - 0.5f * fold;
        if (flinch > 0f) {
            remember(m);
            m.head.zRot += 0.16f * s.flinchSide * knock;
        }

        ModelPart right = m.rightArm, left = m.leftArm;
        ModelPart spareArm = spare == HumanoidArm.RIGHT ? right : left;
        float spareIn = spare == HumanoidArm.RIGHT ? -1f : 1f;

        // ---- hit: the arms come away from the body
        if (knock > 0f) {
            right.zRot += 0.32f * knock;
            left.zRot -= 0.32f * knock;
            right.xRot -= 0.18f * knock;
            left.xRot -= 0.18f * knock;
        }

        // ---- out of breath: hands on the knees (whatever's in them)
        if (bent > 0f) {
            float push = 0.03f * pant;
            toKnee(m, right, -1f, bent, push);
            toKnee(m, left, 1f, bent, push);
        } else if (winded > 0.02f && !sprint) {
            // walking it off: the arms hang, and swing less
            right.xRot *= 1f - 0.35f * winded;
            left.xRot *= 1f - 0.35f * winded;
        }

        // ---- a hand to the wound (if there's one to spare, and it isn't busy)
        float clutch = spareFree ? Ease.smooth(Ease.span(hurt, 0.12f, 0.55f)) * (1f - bent) * (1f - fold) : 0f;
        clutch = Math.max(clutch, spareFree ? 0.85f * over : 0f);
        if (clutch > 0f) {
            float press = 0.03f * slow + 0.05f * drop;
            set(spareArm, clutch, -0.52f - stoop * 0.5f + press, spareIn * 1.05f + m.body.yRot, spareIn * -0.06f);
        }

        // ---- a cough: a fist up at the mouth
        if (fold > 0f || cough >= 0f) {
            float up = cough < 0f ? 0f : Ease.smooth(Ease.span(cough, 0f, 3f)) * (1f - Ease.smooth(Ease.span(age, s.gestureEnd - 5f, s.gestureEnd)));
            set(spareArm, up, -1.95f - 0.3f * stoop - 0.08f * jerk, spareIn * 0.62f, 0f);
            ModelPart other = spareArm == right ? left : right;
            // (the other arm's pulled in across them)
            other.xRot += up * (-0.25f - 0.1f * jerk);
            other.yRot += up * -spareIn * 0.3f;
        }

        // ---- the flashlight: up and out, where they're looking
        if (light > 0f && lightHand != null) {
            HumanoidArm a = arm(p, lightHand);
            ModelPart part = a == HumanoidArm.RIGHT ? right : left;
            float in = a == HumanoidArm.RIGHT ? -1f : 1f;
            float pitch = p.getViewXRot(partial) * Mth.DEG_TO_RAD;
            float up = light * (1f - 0.45f * Math.min(speed * (sprint ? 1.6f : 0.5f), 1f)) * (1f - 0.8f * Math.max(bent, fold));
            float stride = Mth.cos(walk * 0.6662f + (a == HumanoidArm.RIGHT ? Mth.PI : 0f)) * speed;
            float shake = 0.012f * Ease.noise(age * 0.3f, id + 9) * (1f + 3f * hurt);
            set(part, up, -1.32f + 0.85f * pitch - stoop * 0.6f + 0.12f * stride + shake + 0.012f * slow,
                    in * 0.1f + Mth.clamp(m.head.yRot, -0.6f, 0.6f) * 0.7f + m.body.yRot, in * -0.03f);
        }

        // ---- the camcorder: up to the eye, in both hands
        if (cam > 0f) {
            HumanoidArm a = arm(p, p.getUsedItemHand());
            ModelPart hold = a == HumanoidArm.RIGHT ? right : left, help = a == HumanoidArm.RIGHT ? left : right;
            float in = a == HumanoidArm.RIGHT ? -1f : 1f;
            float pitch = Mth.clamp(m.head.xRot, -1.2f, 1.2f), turn = m.head.yRot;
            float tremble = 0.01f * Ease.noise(age * 0.25f, id + 21);
            // (the game's put the holding arm where it holds a spyglass: start from where an arm hangs, not from there)
            if (p.isUsingItem()) rest(hold, a == HumanoidArm.RIGHT, walk, speed);
            // (where the game holds a spyglass: the camera's own model is made to sit at the eye from there)
            set(hold, cam, Mth.clamp(pitch - 1.92f, -2.4f, 3.3f) + tremble, in * 0.26f + turn, 0f);
            // and the other hand comes up under it, if it's empty
            if (a == p.getMainArm() ? !offFull : !mainFull) set(help, cam, -1.5f + pitch * 0.9f - tremble, -in * 0.8f + turn, 0f);
            m.head.xRot += cam * 0.04f;
        }

        // ---- the walkie-talkie
        if (radioHand != null && talk + hear + look > 0f) {
            HumanoidArm a = arm(p, radioHand);
            ModelPart part = a == HumanoidArm.RIGHT ? right : left;
            float in = a == HumanoidArm.RIGHT ? -1f : 1f;
            float nod = 0.02f * Mth.sin(age * 0.5f + id); // (talking: it moves with the jaw)
            set(part, talk, -1.86f + m.head.xRot * 0.6f + nod, in * 0.6f + m.head.yRot * 0.8f, 0f);
            set(part, hear, -2.3f + m.head.xRot * 0.5f, in * 0.12f + m.head.yRot * 0.8f, in * -0.2f);
            set(part, look, -0.95f, in * 0.5f, 0f);
            m.head.xRot += 0.08f * talk + 0.34f * look;
            m.head.yRot += in * (0.1f * talk - 0.16f * look);
            if (hear > 0f) {
                remember(m);
                m.head.zRot += in * -0.17f * hear; // (the head goes over to it)
            }
        }

        // ---- reading: the page held up in both hands, the head down over it
        if (read > 0f) {
            float tremble = 0.008f * Ease.noise(age * 0.2f, id + 31) * (1f + 3f * hurt);
            set(right, read, -1.02f + tremble - stoop * 0.5f, -0.42f + m.body.yRot, 0f);
            set(left, read, -1.02f - tremble - stoop * 0.5f, 0.42f + m.body.yRot, 0f);
            m.head.xRot = Mth.lerp(read, m.head.xRot, 0.55f + 0.02f * slow);
            m.head.yRot *= 1f - 0.8f * read;
        }

        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    /** 0..1: how far up this player's page is (for the sheet of paper in their hands). */
    static float reading(Player p, float partial) {
        State s = state(p);
        return s == null ? 0f : s.doing(PlayerGestures.READ, p.tickCount + partial);
    }

    // ================================================================ the page in their hands

    private static final net.minecraft.resources.ResourceLocation PAPER = com.faceless.Faceless.id("textures/gui/page_paper.png");

    public static void onAddLayers(net.neoforged.neoforge.client.event.EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) renderer.addLayer(new Paper(renderer));
        }
    }

    /** The sheet of paper between a reader's two hands: tipped back toward their face. */
    private static final class Paper extends net.minecraft.client.renderer.entity.layers.RenderLayer<net.minecraft.client.player.AbstractClientPlayer,
            PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> {
        Paper(net.minecraft.client.renderer.entity.RenderLayerParent<net.minecraft.client.player.AbstractClientPlayer,
                PlayerModel<net.minecraft.client.player.AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(com.mojang.blaze3d.vertex.PoseStack ps, net.minecraft.client.renderer.MultiBufferSource buffers, int light,
                           net.minecraft.client.player.AbstractClientPlayer p, float limb, float limbAmount, float partial, float age, float yaw, float pitch) {
            float read = reading(p, partial);
            if (read < 0.45f || p.isInvisible()) return;
            PlayerModel<?> m = getParentModel();
            org.joml.Vector3f r = hand(m.rightArm, -1f), l = hand(m.leftArm, 1f);
            // across: from one hand to the other; up the sheet: away from them and up, so it faces their eyes
            org.joml.Vector3f across = new org.joml.Vector3f(l).sub(r);
            float wide = across.length();
            if (wide < 0.01f) return;
            across.div(wide);
            org.joml.Vector3f up = new org.joml.Vector3f(0f, -0.42f, -0.9f);
            up.sub(new org.joml.Vector3f(across).mul(up.dot(across))).normalize();
            org.joml.Vector3f normal = new org.joml.Vector3f(across).cross(up).normalize();
            float half = wide / 2f + 0.07f, tall = (wide + 0.14f) * 1.33f * Ease.smooth(Ease.span(read, 0.45f, 1f));
            org.joml.Vector3f mid = new org.joml.Vector3f(r).add(l).mul(0.5f).sub(new org.joml.Vector3f(up).mul(0.1f));
            var buffer = buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(PAPER));
            var pose = ps.last();
            float[][] corners = {{-half, 0f, 0f, 1f}, {half, 0f, 1f, 1f}, {half, tall, 1f, 0f}, {-half, tall, 0f, 0f}};
            for (float[] c : corners) {
                float x = mid.x + across.x * c[0] + up.x * c[1], y = mid.y + across.y * c[0] + up.y * c[1], z = mid.z + across.z * c[0] + up.z * c[1];
                buffer.addVertex(pose, x, y, z).setColor(-1).setUv(c[2], c[3]).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                        .setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
            }
        }

        /** Where the end of this arm is, in the body's own space. */
        private static org.joml.Vector3f hand(ModelPart arm, float side) {
            com.mojang.blaze3d.vertex.PoseStack at = new com.mojang.blaze3d.vertex.PoseStack();
            arm.translateAndRotate(at);
            return at.last().pose().transformPosition(new org.joml.Vector3f(side * 1f / 16f, 9.5f / 16f, -1.5f / 16f));
        }
    }

    private static void remember(HumanoidModel<?> m) {
        if (moved == m) return;
        restore();
        moved = m;
        bodyZ = m.body.z;
        bodyTip = m.body.zRot;
        headZ = m.head.z;
        headTip = m.head.zRot;
    }

    /** An arm, {@code much} of the way from wherever it is to here. */
    private static void set(ModelPart arm, float much, float x, float y, float z) {
        if (much <= 0f) return;
        arm.xRot = Mth.lerp(much, arm.xRot, x);
        arm.yRot = Mth.lerp(much, arm.yRot, y);
        arm.zRot = Mth.lerp(much, arm.zRot, z);
    }

    /** An arm put back where an empty one hangs and swings (near enough). */
    private static void rest(ModelPart arm, boolean right, float walk, float speed) {
        arm.xRot = Mth.cos(walk * 0.6662f + (right ? Mth.PI : 0f)) * speed;
        arm.yRot = 0f;
        arm.zRot = right ? 0.05f : -0.05f;
    }

    /**
     * Bent forward at the hips by {@code a}: the back goes over, the hips go back ({@code back} of the way; the rest
     * of it the shoulders go forward) and the legs lean to keep the feet where they were.
     */
    private static void bend(HumanoidModel<?> m, float a, float back, float standing) {
        if (a == 0f) return;
        remember(m);
        float sin = Mth.sin(a), cos = Mth.cos(a);
        float hipBack = 12f * sin * back * standing;
        float legLean = (float) Math.asin(Mth.clamp(hipBack / 12f, -0.9f, 0.9f));
        float hipDrop = 12f * (1f - Mth.cos(legLean));
        // (where the top of the back ends up, from where it was)
        float dy = hipDrop + 12f * (1f - cos), dz = hipBack - 12f * sin;
        m.body.xRot += a;
        m.body.y += dy;
        m.body.z += dz;
        m.head.y += dy;
        m.head.z += dz;
        for (ModelPart arm : new ModelPart[] {m.rightArm, m.leftArm}) {
            arm.y += dy - 2f * (1f - cos);
            arm.z += dz + 2f * sin;
            arm.xRot += a * 0.35f; // (they hang from the shoulders: not all the way with the back)
        }
        for (ModelPart leg : new ModelPart[] {m.rightLeg, m.leftLeg}) {
            leg.z += hipBack;
            leg.y += hipDrop;
            leg.xRot -= legLean;
        }
    }

    /** Everything above the legs, down by this much (their weight coming down on a bad leg). */
    private static void lower(HumanoidModel<?> m, float by) {
        if (by == 0f) return;
        m.body.y += by;
        m.head.y += by;
        m.rightArm.y += by;
        m.leftArm.y += by;
    }

    /** A hand down onto the knee on its own side: the arm straight from the shoulder to it. */
    private static void toKnee(HumanoidModel<?> m, ModelPart arm, float side, float much, float push) {
        ModelPart leg = side < 0f ? m.rightLeg : m.leftLeg;
        // (as far down the thigh as the hand reaches, on the front of it)
        float kx = leg.x + side * 0.6f, ky = leg.y + 4.4f * Mth.cos(leg.xRot), kz = leg.z + 4.4f * Mth.sin(leg.xRot) - 2.2f;
        float dx = kx - arm.x, dy = ky - arm.y, dz = kz - arm.z;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.001f) return;
        float x = (float) Math.asin(Mth.clamp(dz / len, -1f, 1f)), z = (float) Math.atan2(-dx, dy);
        set(arm, much, x + push, 0f, z);
    }
}
