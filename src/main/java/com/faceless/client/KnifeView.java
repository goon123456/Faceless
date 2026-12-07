package com.faceless.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

/**
 * How the knife moves. Swings take turns: a slash (wound up, one fast cut across, carried on past the end of it and
 * brought back the slow way; down from the outside one time, up from across the body the next), then a stab (drawn
 * back with the blade turned flat, driven in, held there, pulled out low and wide).
 *
 * A swing is longer than the game's own (which is over in six ticks), so each has its own clock, started when the
 * swing does. Your hand in first person is here; what everyone else sees of the same swing, on the same clock, is in
 * {@link KnifeBody}. None of it changes when the hit lands or how hard: it is only how it looks.
 */
public final class KnifeView {
    private KnifeView() {}

    // ================================================================ the timing of a swing (ticks from when it began)

    // a stab: drawn back by WIND, in by HIT, held to HOLD, out again by BACK, settled by END
    static final float STAB_WIND = 2.4f, STAB_HIT = 3.8f, STAB_HOLD = 5.3f, STAB_BACK = 9.2f, STAB_END = 10.4f;
    // a slash: wound up by WIND, through the middle at HIT, as far past as it goes by PAST, back by BACK, settled by END
    static final float SLASH_WIND = 2.4f, SLASH_HIT = 3.3f, SLASH_PAST = 5.4f, SLASH_BACK = 9f, SLASH_END = 9.6f;
    /** Clicking again before a swing is done: the new one takes over from wherever the old one had got to, over this long. */
    private static final float BLEND = 2f;
    /** A blade that meets someone all but stops there for a moment (it goes on at this much of its speed). */
    private static final float CREEP = 0.12f;
    /** Taking the knife out or putting it away: the stance comes and goes over this long. */
    private static final float FADE = 3f;
    /** Drawing it from the hip takes this long; putting it back there and letting go of it, this long. */
    static final float DRAW = 9f, PUT = 12f;
    private static final float NEVER = -1000f;

    /** One swing: when it began (by the swinger's own age, in ticks), which kind, and what makes it this one and no other. */
    static final class Swing {
        float start = NEVER;
        int seed;
        boolean stab, backhand, hit;
    }

    /** One holder of a knife: its swings (this one and the one before), which arm, and since when it's been at the ready. */
    static final class Holder {
        /** Whose this is (the one being drawn: after you've died and come back, or changed worlds, that's someone new with the same number). */
        LivingEntity of;
        int swings, lastSwingTime, seen = -1;
        boolean wasSwinging, hadKnife;
        Swing now = new Swing(), before = new Swing();
        HumanoidArm arm = HumanoidArm.RIGHT;
        boolean ready;
        float readyAt = NEVER, readyWas;
        /** When it was last taken out, and last put away (by their own age). */
        float drawnAt = NEVER, putAt = NEVER;

        /**
         * 0..1: how far the hand is back at the hip, where the knife's kept: it starts there when the knife's drawn
         * (and comes forward a little too far, and settles), and goes back there to put it away.
         */
        float tucked(float age) {
            float drawn = age - drawnAt, put = age - putAt;
            float out = drawn >= 0f && drawn < DRAW ? 1f - Ease.outBack(Ease.span(drawn, 0f, DRAW), 0.08f) : 0f;
            float away = put >= 0f && put < PUT ? Ease.hump(put, 0f, 5f, PUT) : 0f;
            return Math.max(out, away);
        }

        /** 0 (no knife stance at all) .. 1 (all of it), at this age: it comes and goes over a few ticks. */
        float ready(float age) {
            float d = Math.max(age - readyAt, 0f) / FADE;
            return Ease.smooth(Mth.clamp(ready ? readyWas + d : readyWas - d, 0f, 1f));
        }
    }

    private static final Map<Integer, Holder> HOLDERS = new HashMap<>();

    @Nullable
    private static InteractionHand knifeHand(LivingEntity e) {
        if (e.getMainHandItem().is(com.faceless.registry.ModItems.KNIFE.get())) return InteractionHand.MAIN_HAND;
        if (e.getOffhandItem().is(com.faceless.registry.ModItems.KNIFE.get())) return InteractionHand.OFF_HAND;
        return null;
    }

    /** Everything about {@code e} and its knife, up to date; null if it has none and hasn't had one lately. */
    @Nullable
    static Holder holder(LivingEntity e) {
        Holder h = HOLDERS.get(e.getId());
        if (h != null && h.of != e) {
            if (e.level().getEntity(e.getId()) != e) return null; // (a stand-in with a borrowed number: not its to take)
            HOLDERS.remove(e.getId());
            h = null;
        }
        if (h == null) {
            // (nor a body's stand-in, which is never in the world itself)
            if (knifeHand(e) == null || e.level().getEntity(e.getId()) != e) return null;
            if (HOLDERS.size() > 512) HOLDERS.clear();
            h = new Holder();
            h.of = e;
            h.readyAt = e.tickCount + 1; // (first seen with it between two ticks: the stance starts from the next one)
            HOLDERS.put(e.getId(), h);
        }
        update(h, e);
        return h;
    }

    /** Once a tick for each holder (asking again within the tick changes nothing, however often it's drawn). */
    private static void update(Holder h, LivingEntity e) {
        if (h.seen == e.tickCount) return;
        h.seen = e.tickCount;
        InteractionHand hand = knifeHand(e);
        boolean ready = hand != null && ready(e);
        if (ready != h.ready) {
            float d = Math.max(e.tickCount - h.readyAt, 0f) / FADE;
            h.readyWas = Mth.clamp(h.ready ? h.readyWas + d : h.readyWas - d, 0f, 1f);
            h.readyAt = Math.max(h.readyAt, e.tickCount);
            h.ready = ready;
        }
        if (hand != null) h.arm = hand == InteractionHand.MAIN_HAND ? e.getMainArm() : e.getMainArm().getOpposite();
        if (hand != null && !h.hadKnife) h.drawnAt = e.tickCount;
        if (hand == null && h.hadKnife) h.putAt = e.tickCount;
        boolean swinging = e.swinging && hand != null && (e.swingingArm == InteractionHand.OFF_HAND) == (hand == InteractionHand.OFF_HAND);
        // a new swing: one begun from rest, or one begun before the last was over (and begun with the knife: not a
        // swing of something else that the knife was drawn in the middle of)
        if (swinging && (!h.wasSwinging || e.swingTime < h.lastSwingTime) && h.hadKnife) begin(h, e);
        h.hadKnife = hand != null;
        h.lastSwingTime = e.swingTime;
        h.wasSwinging = swinging;
    }

    private static void begin(Holder h, LivingEntity e) {
        Swing s = h.before;
        h.before = h.now;
        h.now = s;
        h.swings++;
        s.start = e.tickCount - e.swingTime; // (the tick the arm first moves on, whenever in it we came to notice)
        s.seed = h.swings * 31 + e.getId();
        s.stab = (h.swings & 1) == 0 || BackstabClient.stabbing(e);
        s.backhand = (h.swings & 2) != 0;
        s.hit = aimedAtSomeone(e);
    }

    /** Standing with the knife at the ready: not while doing something else with their hands, or their whole body. */
    private static boolean ready(LivingEntity e) {
        return e.isAlive() && !e.isUsingItem() && !e.isSleeping() && !e.isFallFlying() && !e.isVisuallySwimming() && !e.isAutoSpinAttack()
                && !ImpalePose.on(e) && !(e instanceof Player p && com.faceless.death.Carrying.clientCarried(p) != null) && !inScene(e);
    }

    /** In a backstab (the one with the knife, or the one it's going into): the scene poses the two of them, not us. */
    private static boolean inScene(LivingEntity e) {
        if (BackstabClient.stabbing(e)) return true;
        // (all we ask the scene is who's stabbing: the one being stabbed is whoever has one of those right at their back)
        return !e.level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(1.0), o -> o != e && BackstabClient.stabbing(o)).isEmpty();
    }

    /** Is there someone on the end of this swing? (You: what's under your crosshair. Anyone else: what they're facing, within reach.) */
    private static boolean aimedAtSomeone(LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        if (e == mc.player) return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity;
        Vec3 from = e.getEyePosition(), reach = e.getViewVector(1f).scale(3.2);
        return ProjectileUtil.getEntityHitResult(e, from, from.add(reach), e.getBoundingBox().expandTowards(reach).inflate(1.0),
                o -> o instanceof LivingEntity living && living.isAlive() && !o.isSpectator(), 3.2 * 3.2) != null;
    }

    /** 0..1: how much this holder is in the middle of a swing at this age (for whoever else wants a say in that arm). */
    static float swinging(Holder h, float age) {
        float t = age - h.now.start, len = length(h.now);
        if (t < 0f || t >= len) return 0f;
        return Ease.smooth(Ease.span(t, 0f, 1.5f)) * (1f - Ease.smooth(Ease.span(t, len - 2.5f, len)));
    }

    /** How many knife swings this entity has made that we've seen (each new one, including one begun before the last finished). */
    static int swingNumber(LivingEntity e) {
        Holder h = holder(e);
        return h == null ? 0 : h.swings;
    }

    /** Is the swing this entity is on a stab? (Every second one is; in a backstab they all are.) */
    static boolean stab(LivingEntity e) {
        Holder h = holder(e);
        return h != null && h.now.stab || BackstabClient.stabbing(e);
    }

    /** Every tick: each holder's swings are counted on the tick they begin (not whenever a frame happens to look). */
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            HOLDERS.clear();
            return;
        }
        if (mc.isPaused()) return;
        if (mc.player != null) holder(mc.player);
        HOLDERS.entrySet().removeIf(entry -> {
            Entity e = mc.level.getEntity(entry.getKey());
            if (!(e instanceof LivingEntity living)) return true;
            Holder h = entry.getValue();
            if (h.of != living) return true;
            update(h, living);
            return !h.ready && !h.hadKnife && living.tickCount - h.readyAt > 200; // (put away long since)
        });
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        HOLDERS.clear();
    }

    // ================================================================ a swing, moment by moment

    private static float stall(Swing s) {
        return s.stab ? 1.6f : 1.1f;
    }

    /** How long this swing lasts (longer for the moment the blade spends in someone). */
    private static float length(Swing s) {
        return (s.stab ? STAB_END : SLASH_END) + (s.hit ? stall(s) * (1f - CREEP) : 0f);
    }

    /** The swing's own time: the clock's, except that where the blade meets someone it all but stops for a moment. */
    private static float warp(Swing s, float t) {
        if (!s.hit) return t;
        float at = s.stab ? STAB_HIT : SLASH_HIT, stall = stall(s);
        if (t <= at) return t;
        if (t < at + stall) return at + (t - at) * CREEP;
        return t - stall * (1f - CREEP);
    }

    /** 0..1: the blade is in someone and not moving on (the hand shakes with it). */
    private static float bite(Swing s, float t) {
        if (!s.hit) return 0f;
        float at = s.stab ? STAB_HIT : SLASH_HIT, stall = stall(s);
        return Ease.span(t, at, at + 0.2f) * (1f - Ease.span(t, at + stall - 0.4f, at + stall));
    }

    /** A cut: 0 wound up, 1 at the end of it, and on to 1.15 (carried past). Slow away, quickest near the middle, a long drift out. */
    static float cut(float u) {
        float left = 1f - Ease.span(u, SLASH_WIND, SLASH_PAST);
        return 1.15f * Ease.smooth(1f - (float) Math.pow(left, 1.6));
    }

    /** The blade in a cut: it sets off after the hand, catches it up and goes further round (to 1.22). */
    private static float whip(float u) {
        float left = 1f - Ease.span(u, SLASH_WIND + 0.45f, SLASH_PAST - 0.2f);
        return 1.22f * Ease.smooth(1f - (float) Math.pow(left, 1.6));
    }

    // ================================================================ first person

    /**
     * How fast the hand you see may go down (to change what's in it) or come up this tick: the game's own speed
     * ({@code usual}), unless it's the knife being put away or drawn, which takes its time (see
     * mixin/ItemInHandRendererMixin). {@code toGo}: how far it still has to go (down: less than 0).
     */
    public static float handRate(ItemStack shown, float toGo, float usual) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !shown.is(com.faceless.registry.ModItems.KNIFE.get())) return usual;
        boolean held = p.getMainHandItem() == shown;
        if (toGo < 0f && !held) return 0.9f / (PUT - 3f); // put away: all the way down in a few ticks less than the body takes
        Holder h = HOLDERS.get(p.getId());
        if (toGo > 0f && held && h != null && h.of == p && p.tickCount - h.drawnAt < DRAW + 2f) return 1f / (DRAW - 2f);
        return usual;
    }

    // what the hand does: across (outward), up, toward you; then turned (inward), tipped over (inward), tipped back,
    // rolled about its own length; and how busy it is (1: swinging; the game's lowering of a spent weapon waits)
    private static final int X = 0, Y = 1, Z = 2, YAW = 3, ROLL = 4, PITCH = 5, TWIST = 6, BUSY = 7, HAND_N = 8;
    private static final float[] HAND_NOW = new float[HAND_N], HAND_WAS = new float[HAND_N];

    public static final IClientItemExtensions HAND = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
            return entity.isUsingItem() ? null : KnifePose.KNIFE.getValue();
        }

        @Override
        public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack,
                                               float partialTick, float equip, float swing) {
            if (player.isUsingItem()) return false;
            int side = arm == HumanoidArm.RIGHT ? 1 : -1;
            float age = player.tickCount + partialTick;
            float[] k = HAND_NOW;
            Holder h = holder(player);
            if (h != null && h.arm == arm) hand(h, age, k);
            else Arrays.fill(k, 0f);
            // Where the game holds things, and its dip after a hit (while the knife is ready again): but not while
            // it's swinging, or the swing would happen below the bottom of the screen.
            float dip = equip * 0.6f * (1f - 0.9f * k[BUSY]);
            // Put away, and drawn: not just dropped out of sight and brought back. The blade's flipped over, point
            // down, and goes down beside you to the hip; it comes out the same way, a little slower.
            boolean leaving = !(player.getMainHandItem() == stack || player.getOffhandItem() == stack);
            float tuck = h == null ? 0f : Math.max(leaving ? equip : 0f, age - h.drawnAt < DRAW + 2f ? Math.max(equip, h.tucked(age)) : 0f);
            if (tuck > 0f) dip *= 1f - Math.min(tuck * 1.5f, 1f);
            // (never quite still: the hand breathes)
            float breath = Mth.sin(age * 0.09f), drift = Ease.noise(age * 0.05f, 7);
            // (the flip first, where you can see it, the hand lifting a little to make room; then down)
            float flip = Ease.smooth(Ease.span(tuck, 0f, 0.55f)), lift = Ease.hump(tuck, 0f, 0.3f, 0.7f);
            float lower = Ease.smooth(Ease.span(tuck, 0.45f, 1f));
            pose.translate(side * (0.56f + k[X] + 0.003f * drift + -0.15f * lift + 0.1f * lower),
                    -0.52f - dip + k[Y] + 0.004f * breath + 0.16f * lift - 0.62f * lower, -0.72f + k[Z] + 0.1f * lower);
            pose.mulPose(Axis.YP.rotationDegrees(side * k[YAW]));
            pose.mulPose(Axis.ZP.rotationDegrees(side * (k[ROLL] + 0.5f * drift + 125f * flip)));
            pose.mulPose(Axis.XP.rotationDegrees(k[PITCH] + 0.5f * Mth.sin(age * 0.09f + 1f) + 15f * flip));
            pose.mulPose(Axis.YP.rotationDegrees(side * k[TWIST]));
            return true;
        }
    };

    /** Where the hand is in its swing right now; coming out of the swing before, if that one was cut short. */
    private static void hand(Holder h, float age, float[] out) {
        Arrays.fill(out, 0f);
        Swing now = h.now, before = h.before;
        float t = age - now.start;
        if (t >= 0f && t < length(now)) hand(now, t, age, out);
        if (t >= BLEND || now.start - before.start >= length(before)) return;
        Arrays.fill(HAND_WAS, 0f);
        float was = age - before.start;
        if (was < length(before)) hand(before, was, age, HAND_WAS);
        float mix = Ease.smooth(Ease.span(t, 0f, BLEND));
        for (int i = 0; i < HAND_N; i++) out[i] = Mth.lerp(mix, HAND_WAS[i], out[i]);
    }

    private static void hand(Swing s, float t, float age, float[] o) {
        if (s.stab) stabHand(s, t, age, o);
        else slashHand(s, t, age, o);
        o[BUSY] = Ease.smooth(Ease.span(t, 0f, 1f)) * (1f - Ease.smooth(Ease.span(t, length(s) - 3f, length(s))));
    }

    private static void stabHand(Swing s, float t, float age, float[] o) {
        float u = warp(s, t);
        // (no two alike: how far in, where to, how flat the blade)
        float reach = 1f + 0.07f * Ease.hash(s.seed, 1), offX = 0.03f * Ease.hash(s.seed, 2), offY = 0.025f * Ease.hash(s.seed, 3);
        float flat = 38f + 9f * Ease.hash(s.seed, 4);
        // drawn back and down beside you, the blade rolling flat: quick at first, slowing to a stop
        float back = Ease.out(Ease.span(u, 0f, STAB_WIND));
        // driven in, slow off the mark and fastest as it lands; the point turns toward the target before the hand gets there
        float turn = Ease.in(Ease.span(u, STAB_WIND - 0.5f, STAB_HIT - 0.4f));
        float go = Ease.in(Ease.span(u, STAB_WIND, STAB_HIT));
        // it stops dead, a little too far, and springs back to where it meant to be (harder out of someone it's been held up in)
        float jolt = Ease.ring(u - STAB_HIT, 0.3f, 0.8f) * (s.hit ? 1.6f : 1f);
        // held there; then out again, slower: the hand first and the point after it, by a lower and wider way than it went in
        float out = Ease.smooth(Ease.span(u, STAB_HOLD, STAB_BACK));
        float unturn = Ease.smooth(Ease.span(u, STAB_HOLD + 0.7f, STAB_BACK + 0.5f));
        float low = Ease.hump(u, STAB_HOLD, STAB_HOLD + 1.7f, STAB_BACK + 0.2f);
        // a little past where it rests, and back up to it
        float past = Ease.hump(u, STAB_BACK - 1.5f, STAB_BACK + 0.1f, STAB_END);
        float wound = back * (1f - go), cocked = back * (1f - turn), in = go * (1f - out), aimed = turn * (1f - unturn);
        float depth = (s.hit ? 0.36f : 0.42f) * reach; // (into someone: not as far as into the air)
        // (drawn back it's still in front of you: closer, a little in and up, the point already tipping forward)
        o[X] = -0.08f * wound - (0.26f + offX) * in + 0.09f * low;
        o[Y] = 0.05f * wound + (0.16f + offY) * in + 0.008f * jolt * in - 0.10f * low - 0.015f * past;
        o[Z] = 0.12f * wound - depth * in - 0.06f * jolt * (1f - out) + 0.035f * past;
        o[YAW] = 4f * cocked + 20f * aimed;
        o[ROLL] = 6f * cocked + 7f * low;
        o[PITCH] = -24f * cocked - 88f * aimed - 4f * jolt * (1f - unturn) + 5f * past;
        o[TWIST] = -flat * back * (1f - unturn);
        // all the way in, the hand's straining: it trembles (hard, while the blade's stuck)
        float grip = in * (0.35f + bite(s, t));
        o[X] += 0.004f * grip * Ease.noise(age * 2.6f, s.seed + 1);
        o[Y] += 0.004f * grip * Ease.noise(age * 2.6f, s.seed + 2);
        o[PITCH] += 1.2f * grip * Ease.noise(age * 2.2f, s.seed + 3);
        o[TWIST] += 2.5f * grip * Ease.noise(age * 1.9f, s.seed + 4);
    }

    private static void slashHand(Swing s, float t, float age, float[] o) {
        float u = warp(s, t);
        // (no two alike: how big, how the blade's tilted, how high it starts)
        float size = 1f + 0.08f * Ease.hash(s.seed, 5), tilt = 7f * Ease.hash(s.seed, 6), high = 0.025f * Ease.hash(s.seed, 7);
        // wound up (the blade laid back a moment after the hand)
        float wind = Ease.out(Ease.span(u, 0f, SLASH_WIND)), lay = Ease.out(Ease.span(u, 0.3f, SLASH_WIND + 0.3f));
        // the cut: the hand goes, the blade trails it and then whips through and round past it
        float hand = cut(u), blade = whip(u);
        // brought back, slower, the blade last, by a different way
        float ret = Ease.smooth(Ease.span(u, SLASH_PAST, SLASH_BACK)), retBlade = Ease.smooth(Ease.span(u, SLASH_PAST + 0.4f, SLASH_BACK + 0.4f));
        float low = Ease.hump(u, SLASH_PAST, SLASH_PAST + 1.6f, SLASH_BACK + 0.2f);
        float up = wind * (1f - Math.min(hand, 1f)), laid = lay * (1f - Math.min(blade, 1f));
        float across = hand * (1f - ret), round = blade * (1f - retBlade);
        float push = Mth.sin(Mth.PI * Mth.clamp(hand, 0f, 1f)) * (1f - ret); // (an arc: furthest from you in the middle of it)
        if (!s.backhand) {
            // from up beside you, down across in front of you to the other side (all of it where you can see it: the
            // blade never laid back past your eyes, and the cut ending above your hands, not below the screen)
            o[X] = size * (-0.08f * up - 0.46f * across);
            o[Y] = size * ((0.24f + high) * up + 0.10f * across) - 0.06f * low;
            o[Z] = 0.02f * up - 0.16f * across - 0.10f * push + 0.03f * low;
            o[YAW] = -8f * laid + 30f * round;
            o[ROLL] = (-22f + tilt) * laid + (78f + tilt) * round;
            o[PITCH] = -6f * laid - 46f * round - 8f * push;
        } else {
            // the back of the hand: from low across your body, up and out to its own side
            o[X] = size * (-0.42f * up - 0.10f * across) + 0.05f * low;
            o[Y] = size * (0.06f * up + (0.26f + high) * across) - 0.04f * low;
            o[Z] = -0.10f * up - 0.08f * across - 0.10f * push + 0.05f * low;
            o[YAW] = 20f * laid - 20f * round;
            o[ROLL] = (85f + tilt) * laid + (-30f + tilt) * round;
            o[PITCH] = -30f * laid - 30f * round - 6f * push;
        }
        o[TWIST] = 0f;
        // dragging through someone: it judders
        float bite = bite(s, t);
        o[X] += 0.005f * bite * Ease.noise(age * 2.6f, s.seed + 1);
        o[Y] += 0.005f * bite * Ease.noise(age * 2.6f, s.seed + 2);
        o[ROLL] += 2f * bite * Ease.noise(age * 2.2f, s.seed + 3);
    }

    // ================================================================ your view

    /**
     * A swing nudges your view as it lands: a dip of the head into a stab, a tilt along a cut (more if it lands in
     * someone). Under a degree, and gone in a few ticks. Not during a jumpscare or a backstab: those have the camera.
     */
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.getCameraEntity() != p || !mc.options.getCameraType().isFirstPerson()) return;
        if (BackstabClient.watching() || Jumpscares.active()) return;
        Holder h = HOLDERS.get(p.getId());
        if (h == null) return;
        float age = p.tickCount + (float) event.getPartialTick();
        float[] k = NUDGE;
        k[0] = k[1] = 0f;
        nudge(h.now, age - h.now.start, k);
        // (the swing before, if it had landed before this one cut in: what's left of its nudge dies away as it would have)
        if (h.before.start + landing(h.before) < h.now.start) nudge(h.before, age - h.before.start, k);
        if (k[0] == 0f && k[1] == 0f) return;
        event.setPitch(event.getPitch() + k[0]);
        event.setRoll(event.getRoll() + (h.arm == HumanoidArm.RIGHT ? k[1] : -k[1]));
    }

    private static final float[] NUDGE = new float[2];

    private static float landing(Swing s) {
        return s.stab ? STAB_HIT : SLASH_HIT;
    }

    private static void nudge(Swing s, float t, float[] k) {
        if (t < 0f || t > landing(s) + 8f) return;
        // (a knock: there within a tick, back past level, and still; at its most, a bit over half of what's written here)
        float knock = Ease.ring(t - landing(s), 0.3f, 0.7f);
        float gather = Ease.hump(t, 0f, STAB_WIND, landing(s)); // (and the least lean away from it, winding up)
        if (s.stab) {
            k[0] += (s.hit ? 1.3f : 0.6f) * knock - 0.12f * gather;
            k[1] += 0.3f * Ease.hash(s.seed, 8) * knock;
        } else {
            float way = s.backhand ? -1f : 1f;
            k[0] += way * (0.3f * knock - 0.1f * gather);
            k[1] += way * ((s.hit ? 1.4f : 0.7f) * knock - 0.12f * gather);
        }
    }

    // ================================================================ as others see you

    // what the body does in a swing (on top of how it stands with a knife: see KnifeBody). The knife arm: swung back,
    // turned inward, lifted out sideways. The shoulders: turned (knife side forward), leaning (forward), sunk (model
    // pixels). The head: bowed, turned with the shoulders. The legs (back is +): knife side, other side. The other arm:
    // swung back, lifted out sideways. And the knife shoulder pushed forward (model pixels).
    static final int ARM_X = 0, ARM_IN = 1, ARM_OUT = 2, TWIST_BODY = 3, LEAN = 4, SINK = 5, HEAD_X = 6, HEAD_TURN = 7,
            LEG = 8, OFF_LEG = 9, OFF_X = 10, OFF_OUT = 11, REACH = 12, BODY_N = 13;
    private static final float[] BODY_NOW = new float[BODY_N], BODY_WAS = new float[BODY_N];

    /** Where the body is in its swing right now (the same swing, on the same clock, as the hand in first person). */
    static float[] body(Holder h, float age) {
        float[] out = BODY_NOW;
        Arrays.fill(out, 0f);
        Swing now = h.now, before = h.before;
        float t = age - now.start;
        if (t >= 0f && t < length(now)) body(now, t, age, out);
        if (t >= BLEND || now.start - before.start >= length(before)) return out;
        Arrays.fill(BODY_WAS, 0f);
        float was = age - before.start;
        if (was < length(before)) body(before, was, age, BODY_WAS);
        float mix = Ease.smooth(Ease.span(t, 0f, BLEND));
        for (int i = 0; i < BODY_N; i++) out[i] = Mth.lerp(mix, BODY_WAS[i], out[i]);
        return out;
    }

    private static void body(Swing s, float t, float age, float[] o) {
        if (s.stab) stabBody(s, t, age, o);
        else slashBody(s, t, age, o);
    }

    private static void stabBody(Swing s, float t, float age, float[] o) {
        float u = warp(s, t);
        float force = 1f + 0.08f * Ease.hash(s.seed, 1), high = 0.10f * Ease.hash(s.seed, 3); // (no two alike: how hard, how high)
        // Coiling: the shoulders turn away first, the arm comes back half a tick behind them, the head ducks last.
        float coil = Ease.out(Ease.span(u, 0f, STAB_WIND - 0.3f));
        float draw = Ease.out(Ease.span(u, 0.5f, STAB_WIND + 0.2f));
        float duck = Ease.smooth(Ease.span(u, 1f, STAB_WIND + 0.7f));
        // Driving: the shoulders come round (while the arm's still going back), the arm after them, landing on the
        // beat, fastest as it lands; the head goes in a tick behind.
        float turn = Ease.in(Ease.span(u, STAB_WIND - 0.4f, STAB_HIT - 0.5f));
        float go = Ease.in(Ease.span(u, STAB_WIND + 0.1f, STAB_HIT));
        float nod = Ease.smooth(Ease.span(u, STAB_WIND + 0.6f, STAB_HIT + 0.5f));
        float jolt = Ease.ring(u - STAB_HIT, 0.3f, 0.8f) * (s.hit ? 1.5f : 1f);
        // Out again: the arm pulls it free (elbow out wide), then the shoulders unwind, then the head comes up.
        float out = Ease.smooth(Ease.span(u, STAB_HOLD, STAB_BACK - 0.6f));
        float unturn = Ease.smooth(Ease.span(u, STAB_HOLD + 0.9f, STAB_BACK + 0.4f));
        float unnod = Ease.smooth(Ease.span(u, STAB_HOLD + 1.4f, STAB_BACK + 0.8f));
        float wide = Ease.hump(u, STAB_HOLD, STAB_HOLD + 1.5f, STAB_BACK);
        float past = Ease.hump(u, STAB_BACK - 1.6f, STAB_BACK, STAB_END); // (back past where it's held, then up to it)
        float wound = coil * (1f - turn), cocked = draw * (1f - go), ducked = duck * (1f - nod);
        float lunge = turn * (1f - unturn), in = go * (1f - out), bowed = nod * (1f - unnod);
        // (the blade stands forward of the fist: an arm thrown straight out would point it at the sky. So it's driven
        // in low, underhand, the point level; the shoulder and the weight behind it are what carry it forward)
        o[ARM_X] = 0.85f * cocked - (0.26f + high) * force * in - 0.07f * jolt * (1f - out) + 0.14f * past;
        o[REACH] = -1.2f * cocked + 2.6f * force * in;
        o[ARM_IN] = -0.22f * cocked + 0.06f * in - 0.10f * wide;
        o[ARM_OUT] = 0.28f * cocked + 0.24f * wide + 0.05f * past;
        o[TWIST_BODY] = -0.27f * wound + 0.5f * force * lunge + 0.05f * jolt * (1f - unturn) - 0.06f * past;
        o[LEAN] = -0.05f * wound + 0.2f * lunge + 0.03f * jolt * (1f - unturn);
        o[SINK] = 0.5f * wound + 0.9f * lunge;
        o[HEAD_X] = 0.06f * ducked + 0.13f * bowed;
        o[HEAD_TURN] = -0.07f * ducked + 0.10f * bowed;
        // weight on the back leg coiling; a lunge off it driving
        o[LEG] = 0.16f * wound + 0.26f * lunge;
        o[OFF_LEG] = -0.10f * wound - 0.22f * lunge;
        // the other arm: forward as the knife goes back, thrown back as it goes in
        o[OFF_X] = -0.30f * wound + 0.42f * lunge;
        o[OFF_OUT] = 0.10f * wound + 0.18f * lunge;
        // held in: the arm shakes with the effort (hard, while the blade's stuck in someone)
        float grip = in * (0.5f + bite(s, t));
        o[ARM_X] += 0.025f * grip * Ease.noise(age * 2.3f, s.seed + 1);
        o[ARM_OUT] += 0.02f * grip * Ease.noise(age * 2.3f, s.seed + 2);
        o[HEAD_X] += 0.012f * grip * Ease.noise(age * 1.7f, s.seed + 3);
    }

    private static void slashBody(Swing s, float t, float age, float[] o) {
        float u = warp(s, t);
        float size = 1f + 0.08f * Ease.hash(s.seed, 5); // (no two alike)
        // Winding up: shoulders first, the arm half a tick behind, the eyes last.
        float coil = Ease.out(Ease.span(u, 0f, SLASH_WIND - 0.3f));
        float raise = Ease.out(Ease.span(u, 0.5f, SLASH_WIND + 0.2f));
        float look = Ease.smooth(Ease.span(u, 1f, SLASH_WIND + 0.7f));
        // The cut, and on past the end of it: the shoulders lead it, the arm comes through after, the head follows both.
        float body = cut(u + 0.4f), arm = cut(u - 0.1f), head = cut(u - 0.6f);
        // Back, slower: the arm, then the shoulders, then the head; the arm by a wider way than it came.
        float retArm = Ease.smooth(Ease.span(u, SLASH_PAST, SLASH_BACK - 0.4f));
        float retBody = Ease.smooth(Ease.span(u, SLASH_PAST + 0.6f, SLASH_BACK + 0.3f));
        float retHead = Ease.smooth(Ease.span(u, SLASH_PAST + 1f, SLASH_BACK + 0.5f));
        float wide = Ease.hump(u, SLASH_PAST, SLASH_PAST + 1.5f, SLASH_BACK);
        float wound = coil * (1f - Math.min(body, 1f)), up = raise * (1f - Math.min(arm, 1f)), eyes = look * (1f - Math.min(head, 1f));
        float through = body * (1f - retBody), across = arm * (1f - retArm), after = head * (1f - retHead);
        if (!s.backhand) {
            // the arm up and out, the shoulders turned away from it; then down across the body, the shoulders round the other way
            o[ARM_X] = -1.35f * size * up + 0.12f * across + 0.08f * wide;
            o[ARM_IN] = -0.45f * up + 0.45f * across;
            o[ARM_OUT] = 0.45f * up - 0.25f * across + 0.15f * wide;
            o[TWIST_BODY] = -0.28f * wound + 0.38f * through;
            o[LEAN] = -0.04f * wound + 0.10f * through;
            o[SINK] = 0.3f * wound + 0.7f * through;
            o[HEAD_X] = -0.05f * eyes + 0.08f * after;
            o[HEAD_TURN] = -0.06f * eyes + 0.10f * after;
            o[LEG] = 0.12f * wound + 0.18f * through;
            o[OFF_LEG] = -0.08f * wound - 0.16f * through;
            o[OFF_X] = -0.20f * wound + 0.32f * through;
            o[OFF_OUT] = 0.12f * wound + 0.20f * through;
        } else {
            // the arm low across the body, the shoulders wrapped round after it; then up and out, the chest opening
            o[ARM_X] = -0.20f * up - 1.25f * size * across - 0.10f * wide;
            o[ARM_IN] = 0.60f * up - 0.55f * across;
            o[ARM_OUT] = -0.30f * up + 0.50f * across + 0.10f * wide;
            o[TWIST_BODY] = 0.32f * wound - 0.30f * through;
            o[LEAN] = 0.06f * wound - 0.05f * through;
            o[SINK] = 0.6f * wound + 0.1f * through;
            o[HEAD_X] = 0.05f * eyes - 0.07f * after;
            o[HEAD_TURN] = 0.08f * eyes - 0.08f * after;
            o[LEG] = -0.06f * wound + 0.14f * through;
            o[OFF_LEG] = 0.05f * wound - 0.12f * through;
            o[OFF_X] = 0.18f * wound - 0.28f * through;
            o[OFF_OUT] = 0.06f * wound + 0.22f * through;
        }
        // dragging through someone: the arm judders
        float bite = bite(s, t);
        o[ARM_X] += 0.03f * bite * Ease.noise(age * 2.3f, s.seed + 1);
        o[ARM_OUT] += 0.02f * bite * Ease.noise(age * 2.3f, s.seed + 2);
    }

    /**
     * The knife arm as the game poses it (players only; it asks while it animates the model): held like anything
     * else, and never the game's own sword swing. The stance and the swings are put on afterwards, body and all, by
     * {@link KnifeBody}; in a backstab this plain hold is all that's ours, and the scene does the rest.
     */
    static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        ModelPart part = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        part.xRot = part.xRot * 0.5f - Mth.PI / 10f;
        part.yRot = 0f;
        HumanoidArm swinging = entity.swingingArm == InteractionHand.OFF_HAND ? entity.getMainArm().getOpposite() : entity.getMainArm();
        if (swinging == arm) {
            // (the game's own sword swing goes only when ours is drawn in its place, or a knife scene has the arm:
            // swimming, crawling, gliding there's no stance, and the plain swing is better than none)
            Holder h = holder(entity);
            if (h != null && h.ready || BackstabClient.stabbing(entity)) model.attackTime = 0f;
        }
    }
}
