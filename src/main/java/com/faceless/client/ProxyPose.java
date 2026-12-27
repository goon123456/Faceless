package com.faceless.client;

import com.faceless.entity.ProxyEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How his people carry themselves. No two alike: each has a manner (entity/ProxyEntity), and within it its own side,
 * its own timing, a little more or less of everything.
 *
 * <ul>
 * <li>PROWL: bent low from the hips, head pushed forward and tipping slowly from side to side; long, slow, sinking
 * steps, the shoulders turning against them.
 * <li>TWITCH: head hard over on one shoulder (snapping to the other and back), never quite still, shoulders jerking;
 * quick stiff little steps that move a few at a time, arms held rigid. Seeing you, the head shakes.
 * <li>LIMP: one leg dragged behind, turned out; the body comes down onto it and off again; a hand held to their side,
 * the shoulder dropped, breathing hard.
 * <li>DRIFT: loose as a sleepwalker: swaying where they stand, head lolling, the knife dangling, feet weaving.
 * Seeing you, the head comes up and the empty hand comes out for you.
 * <li>RIGID: bolt upright and dead still, even the hands; walks without a sway or a swing, as if on rails. Seeing
 * you, the knife comes up, straight out at you, and stays there.
 * <li>BOLT: restless: from foot to foot, head going this way and that; runs bent right over with an arm thrown back.
 * </ul>
 *
 * And what they do at camp: sat on the ground by the fire (rocking a little), hands held out to it, a stick whittled.
 *
 * All of it is added to however the game and the knife ({@link KnifeBody}) have them already, so a swing of the knife
 * is still that swing, in a body that stands their own way.
 */
public final class ProxyPose {
    private ProxyPose() {}

    /** What's added to how they stand already. Angles in radians, lengths in model pixels. */
    private static final class Add {
        /** The body: bent forward at the hips, tipped to their left, turned; and all of them lower. */
        float lean, roll, twist, drop;
        /** The head: down, turned, over onto their left shoulder, pushed forward. */
        float headX, headY, headZ, headOut;
        /** The knife arm and the other: swung back (- forward), in across the body, out from the side. */
        float kArmX, kArmIn, kArmOut, oArmX, oArmIn, oArmOut;
        /** Shoulders lower (- higher). */
        float rShoulder, lShoulder;
        /** Legs: back (- forward), the foot turned out, the leg out to the side. */
        float rLegX, lLegX, rLegTurn, lLegTurn, rLegOut, lLegOut;

        void clear() {
            lean = roll = twist = drop = headX = headY = headZ = headOut = 0f;
            kArmX = kArmIn = kArmOut = oArmX = oArmIn = oArmOut = rShoulder = lShoulder = 0f;
            rLegX = lLegX = rLegTurn = lLegTurn = rLegOut = lLegOut = 0f;
        }
    }

    private static final Add ADD = new Add();

    // The game puts most of a model back where it belongs before every drawing, but not all of it: where the body and
    // head are from side to side and front to back, and how they're tipped over, are left as the last drawing had them.
    // So what we do to those is undone before the next thing's drawn (whatever it is: see mixin/LivingEntityRendererMixin).
    private static HumanoidModel<?> moved;
    private static float bodyX, bodyZ, bodyTip, headX, headZ, headTip;

    /** Before anything's posed: the last of them we stood our way has its model put back as it was. */
    public static void restore() {
        HumanoidModel<?> m = moved;
        if (m == null) return;
        moved = null;
        m.body.x = bodyX;
        m.body.z = bodyZ;
        m.body.zRot = bodyTip;
        m.head.x = headX;
        m.head.z = headZ;
        m.head.zRot = headTip;
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) pm.jacket.copyFrom(pm.body);
    }

    /** Called for every living thing that's drawn, after its model's been animated and the knife's had its say. */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
        if (!(entity instanceof ProxyEntity p) || !(model instanceof HumanoidModel<?> m)) return;
        // (not a body's stand-in, which lies as its ragdoll lies; nor one that's dying, or sat in something)
        if (!p.isAlive() || m.riding || p.isSleeping() || p.level().getEntity(p.getId()) != p) return;

        float age = p.tickCount + partial;
        int seed = p.getUUID().hashCode();
        float clock = age + (seed & 0xFFF); // (their own time: no two of them in step)
        float side = (seed & 1) == 0 ? 1f : -1f; // (the side they favour: +1 their left)
        KnifeView.Holder h = KnifeView.holder(p);
        boolean right = (h != null ? h.arm : p.getMainArm()) == HumanoidArm.RIGHT; // (the knife arm)
        float strike = h == null ? 0f : KnifeView.swinging(h, age);

        float speed = Math.min(p.walkAnimation.speed(partial), 1f), pos = p.walkAnimation.position(partial);
        float move = Math.min(speed * 2f, 1f), idle = 1f - Ease.smooth(Ease.span(speed, 0.02f, 0.3f));
        float hunt = Ease.smooth(Mth.lerp(partial, p.huntO, p.hunt)), sit = Ease.smooth(Mth.lerp(partial, p.sitO, p.sit));
        float warm = Ease.smooth(Mth.lerp(partial, p.warmO, p.warm)), carve = Ease.smooth(Mth.lerp(partial, p.carveO, p.carve));
        float noticed = age - p.noticedAt;
        // how much their hands, and their legs, are their own (not busy with the fire, the knife, the ground)
        float free = (1f - Math.max(sit, warm)) * (1f - strike), stand = 1f - sit;

        Add a = ADD;
        a.clear();

        // ---- how they walk: what the game gave their legs and arms, and what they get instead
        float freq = 1f, amp = 1f, cap = 1.4f, bob = 0.5f, armSwing = 1f, lag = 0f;
        int manner = p.manner();
        float run = Ease.smooth(Ease.span(speed, 0.45f, 0.95f));
        switch (manner) {
            case ProxyEntity.PROWL -> { freq = 0.85f; cap = 0.8f; bob = 1f; armSwing = 0.5f; lag = 0.3f; }
            case ProxyEntity.TWITCH -> { freq = 1.5f; amp = 0.62f; cap = 0.6f; bob = 0.3f; armSwing = 0.1f; }
            case ProxyEntity.LIMP -> { cap = 0.8f; bob = 0.6f; armSwing = 0.3f; }
            case ProxyEntity.DRIFT -> { freq = 0.9f; amp = 0.8f; cap = 0.7f; armSwing = 0.55f; lag = 0.9f; }
            case ProxyEntity.RIGID -> { freq = 1.3f; amp = 0.45f; cap = 0.42f; bob = 0f; armSwing = 0f; }
            default -> { freq = 1.1f; amp = 1.05f; cap = 1.05f; bob = 0.8f; armSwing = 0.9f * (1f - 0.8f * run); }
        }
        float theirs = pos * 0.6662f, phase = theirs * freq;
        // (TWITCH: a few steps of it at a time, like something filmed a frame at a time)
        if (manner == ProxyEntity.TWITCH) phase = Ease.held(phase + Mth.PI / 8f, Mth.PI / 4f) + Mth.PI / 8f;
        float reach = Math.min(1.4f * speed * amp, cap);
        float rLeg = Mth.cos(phase) * reach, lLeg = -rLeg;
        if (manner == ProxyEntity.LIMP) {
            // the bad leg takes short steps and trails behind; the body comes down onto it, and off it again quickly
            float bad = (Mth.cos(phase + (side > 0f ? Mth.PI : 0f) - 0.7f) * 0.32f + 0.3f) * reach;
            float on = 0.5f + 0.5f * Mth.cos(phase - (side > 0f ? Mth.HALF_PI : 3f * Mth.HALF_PI));
            on *= on * move;
            if (side > 0f) lLeg = bad;
            else rLeg = bad;
            a.drop += 1.8f * on;
            a.roll += side * 0.1f * on;
        }
        a.rLegX += rLeg - Mth.cos(theirs) * 1.4f * speed;
        a.lLegX += lLeg + Mth.cos(theirs) * 1.4f * speed;
        // (legs apart are shorter: they come down by as much, so their feet stay on the ground)
        a.drop += bob * 12f * (1f - Mth.cos(Math.max(Math.abs(rLeg), Math.abs(lLeg))));
        // arms: the empty one swings against its own leg's side; the knife arm a little (the knife's said how much)
        float swing = Math.min(speed, 0.6f) * armSwing;
        float gameArm = Mth.cos(theirs + (right ? 0f : Mth.PI)) * speed; // (the empty arm's, as the game has it)
        float gameKnife = Mth.cos(theirs + (right ? Mth.PI : 0f)) * speed;
        a.oArmX += Mth.cos(phase + (right ? 0f : Mth.PI) - lag) * swing - gameArm;
        a.kArmX += h != null ? 0.3f * (Mth.cos(phase + (right ? Mth.PI : 0f) - lag) * swing - gameKnife)
                : Mth.cos(phase + (right ? Mth.PI : 0f) - lag) * swing - gameKnife;

        // ---- how they stand, and what they can't help doing
        float much = 1f + 0.15f * Ease.hash(1, seed); // (more of it in some than others)
        switch (manner) {
            case ProxyEntity.PROWL -> {
                float breath = Mth.sin(clock * 0.05f);
                a.lean += (0.4f * much + 0.02f * breath + 0.12f * hunt) * (1f - 0.6f * sit);
                a.headX += 0.1f + 0.08f * hunt;
                a.headOut += 1.5f + hunt;
                // the head tips slowly over to one side, stays, and tips back
                float tip = Mth.clamp(Ease.noise(clock * 0.011f, seed + 3) * 2.5f, -1f, 1f);
                a.headZ += 0.24f * tip * (1f - 0.6f * hunt);
                a.oArmX -= 0.22f * free;
                a.oArmOut += 0.1f * free;
                a.kArmOut += 0.15f * hunt * free;
                // deep slow steps, the shoulders turning against them
                a.twist += 0.22f * Mth.sin(phase) * move;
                a.roll += 0.04f * Mth.cos(phase) * move;
            }
            case ProxyEntity.TWITCH -> {
                // head hard over on one shoulder; now and then it snaps to the other, and back
                float snap = nowAndThen(clock, 46f, 9f, 0.7f, seed + 11);
                float over = snap < 0f ? 1f : snap < 0.15f || snap > 0.85f ? 0f : -1f;
                a.headZ += side * 0.36f * much * over * (1f - hunt);
                // never quite still (and worse in fits): on twos, like the walk
                int frame = Mth.floor(clock / 2f);
                float j = Ease.hash(frame, seed + 13), j2 = Ease.hash(frame, seed + 14);
                float fit = nowAndThen(clock, 30f, 7f, 0.5f, seed + 15) >= 0f ? 1f : 0.25f;
                a.headY += 0.05f * j * fit;
                a.headX += 0.04f * j2 * fit;
                a.twist += 0.03f * j2 * fit;
                a.rShoulder -= 0.7f * Math.max(j, 0f) * fit;
                a.lShoulder -= 0.7f * Math.max(-j, 0f) * fit;
                a.lean += 0.03f;
                // arms held stiff, a little out and back
                a.oArmX += 0.12f * free;
                a.oArmOut += (0.16f + 0.05f * j * fit + 0.2f * hunt) * free;
                a.kArmOut += 0.08f * free;
                a.kArmX -= 0.25f * hunt * free;
                // seeing you: the head shakes, hard, and then is quite straight and quite still
                if (hunt > 0f && noticed < 18f) a.headY += 0.5f * Mth.sin(Mth.floor(noticed) * 2.6f) * (1f - noticed / 18f);
            }
            case ProxyEntity.LIMP -> {
                boolean leftBad = side > 0f;
                float breath = 0.5f + 0.5f * Mth.sin(clock * 0.11f);
                a.lean += (0.16f * much + 0.025f * breath + 0.08f * hunt) * (1f - 0.6f * sit);
                a.roll += side * 0.05f * stand;
                a.headX += 0.16f - 0.1f * hunt;
                a.headZ += side * 0.1f;
                // the shoulder on that side dropped; both going up and down with their breath
                a.rShoulder += (leftBad ? 0f : 1f) - 0.5f * breath;
                a.lShoulder += (leftBad ? 1f : 0f) - 0.5f * breath;
                // a hand held to their side
                a.oArmX -= 0.5f * free;
                a.oArmIn += 0.75f * free;
                // the bad leg turned out; standing, it's kept out to the side with no weight on it
                float out = (0.05f + 0.08f * idle) * stand, turn = 0.28f * stand, fore = -0.12f * idle * stand;
                if (leftBad) {
                    a.lLegOut += out;
                    a.lLegTurn += turn;
                    a.lLegX += fore;
                } else {
                    a.rLegOut += out;
                    a.rLegTurn += turn;
                    a.rLegX += fore;
                }
                a.twist += 0.08f * Mth.sin(phase) * move;
            }
            case ProxyEntity.DRIFT -> {
                float slow = Mth.sin(clock * 0.045f), n1 = Ease.noise(clock * 0.02f, seed + 21);
                float n2 = Ease.noise(clock * 0.017f, seed + 22), n3 = Ease.noise(clock * 0.013f, seed + 23);
                // swaying where they stand
                a.lean += (-0.05f + 0.03f * n2) * stand;
                a.roll += (0.07f * slow + 0.05f * n1) * much * (1f - 0.7f * sit);
                a.twist += 0.07f * n3;
                // the head lolls (it comes up when there's someone to go for)
                float lolling = 1f - 0.75f * hunt;
                a.headZ += (side * 0.38f + 0.1f * n1) * lolling;
                a.headX += (0.22f + 0.12f * n2) * lolling;
                a.headY += 0.15f * n3 * lolling;
                // the knife dangles at their side
                a.kArmX += 0.42f * (1f - hunt) * free;
                a.kArmIn -= 0.2f * (1f - hunt) * free;
                // their feet wander
                a.roll += 0.06f * Mth.sin(phase * 0.5f) * move;
                a.rLegOut += 0.07f * Mth.sin(phase * 0.5f) * move;
                a.lLegOut -= 0.07f * Mth.sin(phase * 0.5f) * move;
                // and the empty hand comes out for you
                a.oArmX -= (1.15f + 0.05f * Mth.sin(clock * 0.2f)) * hunt * free;
                a.oArmIn += 0.1f * hunt * free;
            }
            case ProxyEntity.RIGID -> {
                // none of the game's own fidgeting: the empty arm quite still
                float fidgetOut = Mth.cos(age * 0.09f) * 0.05f + 0.05f, fidgetX = Mth.sin(age * 0.067f) * 0.05f;
                a.oArmOut -= fidgetOut * free;
                a.oArmX -= (right ? -fidgetX : fidgetX) * free;
                a.lean -= 0.03f * stand;
                a.headX += 0.08f;
                a.headZ += side * 0.1f;
                // every so often the head goes slowly over onto the other side, stays, and comes back
                float t = nowAndThen(clock, 260f, 120f, 0.8f, seed + 31);
                if (t >= 0f) a.headZ -= side * 0.26f * Ease.smooth(Ease.span(t, 0f, 0.3f)) * (1f - Ease.smooth(Ease.span(t, 0.7f, 1f)));
                // the knife straight down at their side; and, seeing you, straight out at you
                a.kArmX += (0.5f * (1f - hunt) - 0.4f * hunt) * free;
                a.kArmIn -= (0.25f * (1f - hunt) + 0.2f * hunt) * free;
            }
            default -> {
                // never still: from foot to foot, the knife hand working
                float hop = Mth.sin(clock * 0.17f);
                a.roll += 0.05f * hop * idle * stand;
                a.rLegOut += 0.05f * Math.max(hop, 0f) * idle * stand;
                a.lLegOut += 0.05f * Math.max(-hop, 0f) * idle * stand;
                a.kArmX += 0.06f * Mth.sin(clock * 0.31f) * idle * free;
                // the head goes this way and that: somewhere new every so often, and there in a tick or two
                float beat = clock / 14f;
                int k = Mth.floor(beat);
                float dart = Mth.lerp(Ease.out(Ease.span(beat - k, 0f, 0.15f)), Ease.hash(k - 1, seed + 41), Ease.hash(k, seed + 41));
                a.headY += 0.45f * dart * (1f - hunt) * (1f - run);
                a.headZ += 0.08f * Ease.hash(k, seed + 42) * (1f - run);
                // running: bent right over, the empty arm thrown back
                a.lean += (0.1f + 0.48f * run * much) * stand;
                a.headOut += run;
                a.oArmX += 1.05f * run * free;
                a.oArmOut += 0.22f * run * free;
                // seeing you: down, like a runner on the line, and off
                if (hunt > 0f && noticed < 12f) a.lean += 0.35f * Ease.hump(noticed, 0f, 4f, 12f);
            }
        }

        // ---- hurt: knocked back from it
        if (p.hurtTime > 0 && p.hurtDuration > 0) {
            float hit = Mth.sin(Mth.clamp((p.hurtTime - partial) / p.hurtDuration, 0f, 1f) * Mth.PI);
            a.lean -= 0.22f * hit;
            a.headX -= 0.3f * hit;
            a.twist += 0.18f * hit * (Ease.hash(p.tickCount - p.hurtDuration + p.hurtTime, seed) > 0f ? 1f : -1f);
        }

        // ---- sorry: hit by someone they wouldn't dare hit back. Shrunk down, head bowed, the empty hand up between
        // them, the knife held away behind; shaking.
        float sorryT = age - p.sorryAt;
        if (sorryT >= 0f && sorryT < 58f) {
            float sorry = Ease.smooth(Ease.span(sorryT, 0f, 5f)) * (1f - Ease.smooth(Ease.span(sorryT, 40f, 58f)));
            float shake = Ease.shake(age * 1.9f, seed) * sorry, hands = sorry * (1f - strike);
            a.lean += 0.3f * sorry * (1f - 0.6f * sit);
            a.drop += 1.2f * sorry * stand;
            a.headX += (0.48f + 0.04f * shake) * sorry;
            a.headY += 0.06f * shake;
            a.rShoulder -= 0.8f * sorry;
            a.lShoulder -= 0.8f * sorry;
            a.oArmX -= (1.55f + 0.06f * shake) * hands;
            a.oArmIn += 0.3f * hands;
            a.kArmX += 0.45f * hands;
            a.kArmOut += 0.25f * hands;
        }

        // ---- at camp
        if (sit > 0f) {
            // down on the ground, legs out in front, rocking a little
            a.drop += 10f * sit;
            a.rLegX -= 1.42f * sit;
            a.lLegX -= 1.42f * sit;
            a.rLegTurn += (0.24f + 0.05f * Ease.hash(5, seed)) * sit;
            a.lLegTurn += (0.24f + 0.05f * Ease.hash(6, seed)) * sit;
            a.lean += (0.2f + 0.045f * Mth.sin(clock * 0.055f) * (1f - carve)) * sit;
            // a hand on each knee
            a.oArmX -= 0.8f * sit * (1f - carve) * (1f - strike);
            a.oArmIn += 0.12f * sit * (1f - strike);
            a.kArmX -= 0.2f * sit * (1f - strike);
        }
        if (warm > 0f) {
            // the empty hand held out to the fire, turning in the heat
            a.oArmX -= (1.2f + 0.05f * Mth.sin(clock * 0.21f)) * warm;
            a.oArmIn += (0.2f + 0.08f * Mth.sin(clock * 0.13f)) * warm;
            a.lean += 0.08f * warm;
        }
        if (carve > 0f) {
            // the stick held up in front of them; the knife drawn back, pushed away down it, brought back
            float t = age - p.strokeAt;
            float back = Ease.smooth(Ease.span(t, 0f, 3f)) * (1f - Ease.smooth(Ease.span(t, 3f, 5.5f)));
            float push = Ease.out(Ease.span(t, 3f, 5.5f)) * (1f - Ease.smooth(Ease.span(t, 6.5f, 13f)));
            a.oArmX -= 0.95f * carve;
            a.oArmIn += 0.45f * carve;
            a.kArmX += (-0.3f + 0.22f * back - 0.28f * push) * carve;
            a.kArmIn += (0.3f + 0.1f * back - 0.12f * push) * carve;
            a.headX += (0.12f + 0.05f * push) * carve;
        }

        float low = Ease.smooth(Mth.lerp(partial, p.crouchO, p.crouch));
        if (low > 0f) {
            // keeping low: down on one knee, near enough, and peering out from under
            a.drop += 5.2f * low;
            a.lean += (0.42f + 0.03f * Mth.sin(clock * 0.07f)) * low;
            a.rLegX -= (side > 0f ? 1.25f : -0.95f) * low;
            a.lLegX -= (side > 0f ? -0.95f : 1.25f) * low;
            a.headX -= 0.3f * low;
            a.oArmX -= 0.55f * low * (1f - strike);
            a.oArmIn += 0.25f * low * (1f - strike);
        }
        gesture(a, p, age - p.gestureAt, 1f - strike);

        apply(m, a, right);
    }

    /** What they mean by it: a nod, a shrug, an arm put out to point at the thing. {@code t}: how long since it started. */
    private static void gesture(Add a, ProxyEntity p, float t, float hands) {
        if (t < 0f || t > 60f) return;
        switch (p.gesture) {
            case ProxyEntity.NOD -> {
                float on = in(t, 3f, 20f, 6f);
                a.headX += (0.16f + 0.24f * Mth.sin(t * 0.62f)) * on;
            }
            case ProxyEntity.SHAKE -> a.headY += 0.42f * Mth.sin(t * 0.55f) * in(t, 4f, 24f, 7f);
            case ProxyEntity.SHRUG -> {
                float on = in(t, 5f, 16f, 8f);
                a.rShoulder -= 1.4f * on;
                a.lShoulder -= 1.4f * on;
                a.headZ += 0.16f * on;
                a.oArmX -= 0.55f * on * hands;
                a.kArmX -= 0.35f * on * hands;
                a.oArmOut += 0.42f * on * hands;
                a.kArmOut += 0.32f * on * hands;
            }
            case ProxyEntity.WAVE -> {
                float on = in(t, 6f, 32f, 8f);
                a.oArmX -= 2.45f * on * hands;
                a.oArmOut += (0.35f + 0.28f * Mth.sin(t * 0.55f)) * on * hands;
            }
            case ProxyEntity.POINT -> {
                float on = in(t, 5f, 34f, 9f);
                a.oArmX -= 1.5f * on * hands;
                a.oArmIn += 0.08f * on * hands;
                a.headOut += 0.4f * on;
                a.lean += 0.06f * on;
            }
            case ProxyEntity.BECKON -> {
                float on = in(t, 6f, 34f, 8f);
                a.oArmX -= (1.35f + 0.42f * Mth.sin(t * 0.42f)) * on * hands;
                a.oArmIn += 0.2f * on * hands;
            }
            case ProxyEntity.OFFER -> {
                float on = in(t, 5f, 18f, 8f);
                a.oArmX -= 1.2f * on * hands;
                a.oArmIn += 0.2f * on * hands;
                a.lean += 0.12f * on;
                a.headX += 0.1f * on;
            }
            default -> {}
        }
    }

    /** Up over {@code up} ticks, held till {@code until}, and let go over {@code down}. */
    private static float in(float t, float up, float until, float down) {
        return Ease.smooth(Ease.span(t, 0f, up)) * (1f - Ease.smooth(Ease.span(t, until, until + down)));
    }

    /**
     * Now and then: how far (0..1) through the one that's going on, or -1 if none is. Each lasts {@code len} ticks; there's
     * room for one every {@code every} ticks, and that often ({@code chance}, 0..1) there is one.
     */
    private static float nowAndThen(float clock, float every, float len, float chance, int seed) {
        int i = Mth.floor(clock / every);
        if (Ease.hash(i, seed) * 0.5f + 0.5f > chance) return -1f;
        float start = i * every + (Ease.hash(i, seed + 7) * 0.5f + 0.5f) * (every - len);
        float t = (clock - start) / len;
        return t < 0f || t > 1f ? -1f : t;
    }

    private static void apply(HumanoidModel<?> m, Add a, boolean right) {
        moved = m;
        bodyX = m.body.x;
        bodyZ = m.body.z;
        bodyTip = m.body.zRot;
        headX = m.head.x;
        headZ = m.head.z;
        headTip = m.head.zRot;

        // the legs
        m.rightLeg.xRot += a.rLegX;
        m.leftLeg.xRot += a.lLegX;
        m.rightLeg.yRot += a.rLegTurn;
        m.leftLeg.yRot -= a.lLegTurn;
        m.rightLeg.zRot += a.rLegOut;
        m.leftLeg.zRot -= a.lLegOut;

        // The body. The model's turns about its neck; people bend at the hips. So: where the hips are now, and where
        // the head and shoulders sit on the body; then the body's turned, and put back so the hips haven't moved,
        // and the head and shoulders go where it took them.
        ModelPart body = m.body;
        Quaternionf was = new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot);
        Vector3f hips = was.transform(new Vector3f(0f, 12f, 0f)).add(body.x, body.y, body.z);
        Quaternionf back = new Quaternionf(was).conjugate();
        Vector3f head = back.transform(new Vector3f(m.head.x - body.x, m.head.y - body.y, m.head.z - body.z));
        Vector3f rArm = back.transform(new Vector3f(m.rightArm.x - body.x, m.rightArm.y - body.y, m.rightArm.z - body.z));
        Vector3f lArm = back.transform(new Vector3f(m.leftArm.x - body.x, m.leftArm.y - body.y, m.leftArm.z - body.z));
        body.xRot += a.lean;
        body.yRot += a.twist;
        body.zRot += a.roll;
        Quaternionf now = new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot);
        Vector3f at = hips.sub(now.transform(new Vector3f(0f, 12f, 0f)));
        body.setPos(at.x, at.y, at.z);
        put(m.head, now, at, head);
        put(m.rightArm, now, at, rArm);
        put(m.leftArm, now, at, lArm);
        m.rightArm.yRot += a.twist;
        m.leftArm.yRot += a.twist;

        // all of them lower
        for (ModelPart part : new ModelPart[] {m.head, body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) part.y += a.drop;

        // the head
        m.head.xRot += a.headX;
        m.head.yRot += a.headY;
        m.head.zRot += a.headZ;
        m.head.z -= a.headOut;

        // the arms
        ModelPart knife = right ? m.rightArm : m.leftArm, other = right ? m.leftArm : m.rightArm;
        float in = right ? -1f : 1f; // (which way is "in across the body" for the knife arm)
        knife.xRot += a.kArmX;
        knife.yRot += in * a.kArmIn;
        knife.zRot -= in * a.kArmOut;
        other.xRot += a.oArmX;
        other.yRot -= in * a.oArmIn;
        other.zRot += in * a.oArmOut;
        m.rightArm.y += a.rShoulder;
        m.leftArm.y += a.lShoulder;

        // (the game has already laid their hat, jacket, sleeves and trousers over the parts as they were)
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    private static void put(ModelPart part, Quaternionf turn, Vector3f bodyAt, Vector3f onBody) {
        Vector3f v = turn.transform(new Vector3f(onBody)).add(bodyAt);
        part.setPos(v.x, v.y, v.z);
    }
}
