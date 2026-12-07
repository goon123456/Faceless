package com.faceless.client;

import com.faceless.haunt.Backstab;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * A backstab, as the two in it move (haunt/Backstab runs it; {@link BackstabClient} keeps its clock and the camera).
 *
 * The one with the knife: steps in behind them, leaning in; his other hand goes out to their shoulder and grips.
 * Each stab he draws the knife back (you see it coming), drives it in with his whole body (shoulders first, the arm
 * after), and it's in on the very tick you hear it. It stays in a moment, shaking; then he works it out again, which
 * takes longer and goes a different way (out wide and low). The first is slow, the next two close together, the
 * third wild; the last is slow and deep, left in, then twisted, and that's the end of them. He lets go as they drop,
 * looks down at what he's done, shoulders heaving, the knife sinking to his side.
 *
 * The one it's done to: starts at the hand, tries to pull away; at each stab their back arches (hips forward, chest
 * out, head thrown back), arms flung out and then curling in; their knees start to go, and between stabs they hang
 * lower each time, held up by the hand on their shoulder. The twist jerks them rigid; then they're a body.
 *
 * All of it is worked out from how far into the scene it is (never added up frame by frame), so it's the same however
 * often they're drawn, and everything eases in from, and back out to, however the game had them standing.
 */
public final class BackstabPose {
    private BackstabPose() {}

    // ================================================================ where it's drawn

    /** A model's feet, below where its neck stands (in the renderer's own terms: down is +y, in front is -z). */
    private static final float FEET = 1.501f;

    /** What's being drawn right now, and onto what (kept from just before it's drawn: see {@link #onRenderPre}). */
    @Nullable private static PoseStack stack;
    @Nullable private static LivingEntity stackFor;
    /** A head we tilted to one side: nothing in the game puts that back, so we do, before anything else is drawn. */
    @Nullable private static ModelPart tilted;

    public static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
        stack = event.getPoseStack();
        stackFor = event.getEntity();
    }

    public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        stack = null;
        stackFor = null;
        putBack();
    }

    /** Whatever the last one drawn left turned that the game won't turn back itself (models are shared). */
    private static void putBack() {
        if (tilted != null) tilted.zRot = 0f;
        tilted = null;
        VillagerKnife.putBack();
    }

    /** Called for every living thing that's drawn, right after its model's been animated (see mixin/LivingEntityRendererMixin). */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
        putBack();
        BackstabClient.Scene scene = BackstabClient.sceneOf(entity);
        // (their whole body's moved on what they're being drawn onto: it's put back by the renderer itself when it's done)
        if (scene == null || stack == null || stackFor != entity) return;
        PoseStack ps = stack;
        measure(scene, partial);
        if (scene.attacker == entity.getId()) {
            if (entity instanceof Villager v && model instanceof VillagerModel<?> vm) VillagerKnife.pose(v, vm, ps, scene, partial);
            else if (model instanceof HumanoidModel<?> m) stabber(entity, m, ps, scene, partial);
        } else if (model instanceof HumanoidModel<?> m) {
            person(entity, m, ps, scene, partial);
        } else {
            creature(entity, model, ps, scene, partial);
        }
    }

    /**
     * How the two of them stand to each other, kept on the scene while both are there to be measured (so nothing jumps
     * when the one who died is gone): how far apart, which way the knife points, how tall and how thick the victim is.
     */
    private static void measure(BackstabClient.Scene scene, float partial) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null || scene.time(partial) > Backstab.KILL + 1f) return;
        if (!(level.getEntity(scene.attacker) instanceof LivingEntity a) || !(level.getEntity(scene.victim) instanceof LivingEntity v)) return;
        Vec3 to = v.getPosition(partial).subtract(a.getPosition(partial));
        double flat = to.horizontalDistance();
        if (flat < 0.05) return;
        scene.apart = Mth.clamp((float) flat, 0.6f, 1.6f);
        scene.rise = Mth.clamp((float) to.y, -0.6f, 0.6f);
        scene.facing = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        scene.tall = v.getBbHeight();
        // (someone standing up is much thinner than the box the game gives them; an animal about fills its own)
        scene.upright = v.getBbWidth() <= 0.75f && v.getBbHeight() >= 1.3f;
        scene.back = scene.upright ? 0.12f : v.getBbWidth() * 0.5f;
        scene.leftHanded = a.getMainArm() == HumanoidArm.LEFT;
        scene.attackerIsVillager = a instanceof Villager;
        scene.measured = true;
    }

    /** How far round to turn them (radians, for the renderer) so they face the way the knife points, not just roughly. */
    static float square(BackstabClient.Scene scene, LivingEntity e, float partial) {
        if (!scene.measured) return 0f;
        float body = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
        return Mth.clamp(Mth.wrapDegrees(scene.facing - body), -75f, 75f) * Mth.DEG_TO_RAD;
    }

    /** Model pixels to a block, for this one (people and villagers are drawn a little smaller than their model). */
    static float pixels(LivingEntity e) {
        return 16f / (0.9375f * Math.max(e.getScale(), 0.1f));
    }

    // ================================================================ the beats

    static final int N = Backstab.STABS.length, LAST = N - 1;
    /** Ticks: drawing the knife back, driving it in, how long it stays in (the last stays in till the kill), working it out. */
    private static final float[] COIL = {4.0f, 3.0f, 2.2f, 6.5f}, DRIVE = {1.4f, 1.2f, 1.0f, 1.5f}, STAY = {4.0f, 2.2f, 1.5f},
            PULL = {4.0f, 3.0f, 2.6f, 2.2f};

    static float pick(float[] of, int i) {
        return of[Math.min(i, of.length - 1)];
    }

    static float driveStart(int i) {
        return Backstab.STABS[i] - pick(DRIVE, i);
    }

    static float coilStart(int i) {
        return driveStart(i) - pick(COIL, i);
    }

    /** When it starts coming out again. */
    static float pullStart(int i) {
        return i == LAST ? Backstab.KILL : Backstab.STABS[i] + pick(STAY, i);
    }

    /** Drawn back for stab {@code i}: 0, up to 1 (held there a moment, longest before the last), gone again as it's driven in. */
    static float coil(int i, float t) {
        float top = driveStart(i) - (i == LAST ? 1.0f : 0.4f);
        return Ease.smooth(Ease.span(t, coilStart(i), top)) * (1f - Ease.in(Ease.span(t, driveStart(i), Backstab.STABS[i])));
    }

    /**
     * Driven in for stab {@code i}: gathering speed all the way to 1 exactly on its tick, a little past and back (it
     * stops hard), held; then out, stuck at first, then all at once.
     */
    static float strike(int i, float t) {
        float hit = Backstab.STABS[i];
        if (t <= hit) return Ease.in(Ease.span(t, driveStart(i), hit));
        float in = 1f + 0.12f * Ease.ring(t - hit, 0.2f, 0.55f);
        float pull = pullStart(i);
        if (t <= pull) return in;
        float r = Ease.span(t, pull, pull + pick(PULL, i));
        float freed = r < 0.4f ? 0.15f * Ease.smooth(r / 0.4f) : 0.15f + 0.85f * Ease.out((r - 0.4f) / 0.6f);
        return in * (1f - freed);
    }

    /** The way back out after stab {@code i} isn't the way in: 0, up to 1 as it comes free (out wide and low), and gone. */
    static float out(int i, float t) {
        float pull = pullStart(i), took = pick(PULL, i);
        return Ease.hump(t, pull + 0.3f * took, pull + took, pull + took + 3f);
    }

    /**
     * The last one, twisted: a little the other way first (below 0: you see it coming), then wrenched round to 1 on
     * the kill, and gone as it comes out.
     */
    static float wrench(float t) {
        float kill = Backstab.KILL;
        float wind = Ease.smooth(Ease.span(t, kill - 5f, kill - 2.4f)), turn = Ease.in(Ease.span(t, kill - 1.8f, kill));
        float gone = 1f - Ease.smooth(Ease.span(t, kill, kill + 2.5f));
        return (-0.35f * wind * (1f - turn) + turn * (1f + 0.15f * Ease.ring(t - kill, 0.2f, 0.5f))) * gone;
    }

    // ================================================================ the one it's done to, in numbers

    /** How hard each stab takes them, and how much lower they hang after each. */
    private static final float[] HARD = {0.85f, 0.7f, 1.0f, 1.2f}, SAG = {0.24f, 0.26f, 0.34f, 0.16f};

    /**
     * How the one with the knife in their back is at one moment. The first lot run from 0 (standing as they were) to
     * about 1; the second lot is what that does to someone person-shaped, in model pixels and radians. The one holding
     * them reads this too: his hand stays on a shoulder that's moving, and the blade stays in a back that is.
     */
    static final class Hurt {
        /** How much of all this shows at all: in over the first ticks, gone a little after the kill (if they outlive it). */
        float weight;
        /** The hand landing; pulling away from it; back arched (and the same a tick later, for the head); arms flung out. */
        float grab, strain, arch, late, fling;
        /** Arms curling in; knees going; hanging off the hand; being hauled back up by it; shaking. */
        float curl, knees, sag, haul, shake;
        /** Shoved forward (pixels); tipped forward about the feet; bent forward at the hips; sunk; up on their toes; shoulders hunched. */
        float fwd, pitch, bend, drop, lift, hunch;
        /** How far each leg's swung (one forward, one back) for the knees to have gone that much. */
        float legs;

        /** How far forward the small of their back has gone (pixels). */
        float backFwd() {
            return fwd + 16f * Mth.sin(pitch) + 4f * Mth.sin(bend);
        }

        float shoulderFwd() {
            return fwd + 22f * Mth.sin(pitch) + 10f * Mth.sin(bend);
        }

        float shoulderDown() {
            return drop - lift + 10f * (1f - Mth.cos(bend)) - hunch;
        }
    }

    /** One stab's jolt, {@code d} ticks after it: there within a tick, then easing off (down to {@code kept} of it). */
    private static float jolt(float d, float kept) {
        return Ease.out(d) * (1f - (1f - kept) * Ease.smooth(Ease.span(d, 1.6f, 7.5f)));
    }

    static Hurt hurt(float t, int seed) {
        Hurt h = new Hurt();
        float kill = Backstab.KILL, grip = Backstab.GRIP;
        h.weight = Ease.smooth(t / 4f) * (1f - Ease.smooth(Ease.span(t, kill, kill + 5f)));
        // the twist jerks them bolt upright: by the kill they're all but standing straight (their body starts from standing)
        float rigid = Ease.in(Ease.span(t, kill - 3f, kill)), soft = 1f - 0.95f * rigid;
        h.grab = Ease.hump(t, grip - 0.6f, grip + 1.2f, grip + 5.5f);
        float arch = 0f, late = 0f, fling = 0f, curl = 0f, knees = 0f, sag = 0f, haul = 0f;
        for (int i = 0; i < N; i++) {
            float d = t - Backstab.STABS[i], hard = pick(HARD, i) * (1f + 0.12f * Ease.hash(i, seed + 11));
            float kept = i == LAST ? 0.5f : 0f; // (the last one's left in: they stay strung up on it)
            arch += hard * jolt(d, kept);
            late += hard * jolt(d - 0.9f, kept);
            fling += hard * Ease.out(d / 0.8f) * (1f - Ease.smooth(Ease.span(d, 1.2f, 4.5f)));
            curl += 0.4f * Ease.smooth(Ease.span(d, 2f, 5.5f));
            knees += 0.3f * hard * Ease.hump(d, 0.3f, 2.2f, 6.5f);
            sag += pick(SAG, i) * Ease.smooth(Ease.span(d, 2.5f, 8f));
            // (as he draws back for the next, he hauls them up straight by the shoulder)
            haul = Math.max(haul, Ease.hump(t, coilStart(i) - 1f, driveStart(i), Backstab.STABS[i] + 0.6f));
        }
        h.haul = haul;
        h.sag = Math.min(sag, 1.1f) * (1f - 0.35f * haul) * soft;
        h.arch = Math.min(arch, 1.4f) * soft;
        h.late = Math.min(late, 1.4f) * soft + 0.3f * Ease.hump(t, kill - 3f, kill - 1.2f, kill);
        h.fling = Math.min(fling, 1.3f) * soft;
        h.curl = Math.min(curl, 1f) * soft;
        h.knees = Math.min(h.sag + knees * soft, 1.15f);
        float strung = Ease.smooth(Ease.span(t, Backstab.STABS[LAST], Backstab.STABS[LAST] + 2f)) * (1f - Ease.span(t, kill, kill + 1f));
        h.shake = Ease.shake(t * 2.1f, seed) * (0.3f + 0.7f * strung);
        h.strain = Ease.smooth(Ease.span(t, grip + 0.5f, grip + 4.5f)) * (1f - 0.6f * Math.min(sag, 1f)) * soft;

        h.pitch = h.strain * (0.035f + 0.015f * Ease.noise(t * 0.8f, seed + 2)) - 0.03f * haul * soft;
        h.fwd = 1.8f * h.arch + 0.5f * h.strain - 0.9f * h.grab - 0.7f * haul * soft + 0.3f * h.shake * strung;
        h.bend = -0.3f * h.arch + 0.2f * h.sag + 0.012f * Mth.sin(t * 0.4f);
        h.legs = 0.68f * Mth.sqrt(h.knees);
        h.drop = 12f * (1f - Mth.cos(h.legs));
        h.lift = 0.7f * h.fling;
        h.hunch = 0.9f * h.grab + 0.5f * h.arch;
        return h;
    }

    // ================================================================ a person-shaped model, put where it's wanted

    /** Where a person-shaped model's to be at this moment. Angles in radians, lengths in model pixels. */
    private static final class Rig {
        /** The whole of them, about their feet (these are used as they are: the rest is eased in by the weight given). */
        float yaw, shift, drop, pitch, roll;
        /** The body: bent forward at the hips, and turned (the model's own way round: + takes the right shoulder back). */
        float bend, twist;
        float headX, headY, headZ;
        float rArmX, rArmY, rArmZ, lArmX, lArmY, lArmZ, rShoulder, lShoulder;
        float rLeg, lLeg;
    }

    /** Puts the model there: {@code w} of the way from however the game had it (0: untouched, 1: all ours). */
    private static void apply(HumanoidModel<?> m, PoseStack ps, float w, Rig r) {
        ps.translate(0f, FEET, 0f);
        ps.mulPose(Axis.YP.rotation(r.yaw));
        ps.translate(0f, r.drop / 16f, -r.shift / 16f);
        ps.mulPose(Axis.XP.rotation(r.pitch));
        ps.mulPose(Axis.ZP.rotation(r.roll));
        ps.translate(0f, -FEET, 0f);
        // The model's body bends at the neck; people bend at the hips. So it's bent at the neck, and all of them moved
        // to put the hips back where they were (the legs moved the other way, to stay where they were).
        float bend = Mth.lerp(w, m.body.xRot, r.bend), twist = Mth.lerp(w, m.body.yRot, r.twist), was = 1f - w;
        float sb = Mth.sin(bend), cb = Mth.cos(bend), st = Mth.sin(twist), ct = Mth.cos(twist);
        ps.translate(0f, 12f * (1f - cb) / 16f, -12f * sb / 16f);
        m.body.xRot = bend;
        m.body.yRot = twist;
        m.body.y *= was;
        m.head.y *= was;
        for (ModelPart leg : new ModelPart[] {m.rightLeg, m.leftLeg}) {
            leg.y = 12f * cb + was * (leg.y - 12f);
            leg.z = 12f * sb + was * leg.z;
        }
        m.rightLeg.xRot = Mth.lerp(w, m.rightLeg.xRot, r.rLeg);
        m.leftLeg.xRot = Mth.lerp(w, m.leftLeg.xRot, r.lLeg);
        // the shoulders go with the body
        m.rightArm.x = -5f * ct + 2f * sb * st;
        m.rightArm.z = 5f * st + 2f * sb * ct;
        m.rightArm.y = 2f * cb + w * r.rShoulder + was * (m.rightArm.y - 2f);
        m.leftArm.x = 5f * ct + 2f * sb * st;
        m.leftArm.z = -5f * st + 2f * sb * ct;
        m.leftArm.y = 2f * cb + w * r.lShoulder + was * (m.leftArm.y - 2f);
        m.rightArm.xRot = Mth.lerp(w, m.rightArm.xRot, r.rArmX);
        m.rightArm.yRot = Mth.lerp(w, m.rightArm.yRot, r.rArmY);
        m.rightArm.zRot = Mth.lerp(w, m.rightArm.zRot, r.rArmZ);
        m.leftArm.xRot = Mth.lerp(w, m.leftArm.xRot, r.lArmX);
        m.leftArm.yRot = Mth.lerp(w, m.leftArm.yRot, r.lArmY);
        m.leftArm.zRot = Mth.lerp(w, m.leftArm.zRot, r.lArmZ);
        m.head.xRot = Mth.lerp(w, m.head.xRot, r.headX);
        m.head.yRot = Mth.lerp(w, m.head.yRot, r.headY);
        m.head.zRot = w * r.headZ;
        tilted = m.head;
        // (their hat, sleeves and trouser legs were already laid over them as they were: again, as they are now)
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.jacket.copyFrom(pm.body);
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    // ================================================================ the one with the knife

    /**
     * The knife, in a hand at the end of an arm: its point is this far (model pixels) from the shoulder, and this far
     * round (radians) in front of where the arm hangs. So the arm's swung to put the point where it's wanted.
     */
    private static final float TIP = 16.4f, TIP_ANGLE = 0.8816f;
    /** How far past their back the point is (model pixels; below 0: short of it): between stabs; as it's worked free. */
    static final float READY = -2.5f, FREED = -6f;
    /** Each stab: how far back it's drawn; how deep it goes; how far it's angled in toward their spine. */
    static final float[] DRAWN = {-13f, -11f, -15f, -14f}, DEPTH = {3.4f, 2.8f, 4.2f, 6.5f}, AIM = {0.3f, 0.22f, 0.42f, 0.33f};
    /** Each stab, as his body goes into it: the knife shoulder turned forward, bent over, leant in, weight forward (pixels). */
    private static final float[] TWIST = {-0.12f, -0.18f, 0.04f, 0.14f}, BEND = {0.05f, 0.03f, 0.08f, 0.1f}, PITCH = {0f, 0f, 0.02f, 0.03f},
            SHIFT = {0.5f, 0.3f, 0.9f, 1.5f};

    /** How much of the one with the knife's part shows: in over the first ticks, and eased away again before the end. */
    static float part(float t) {
        return Ease.smooth(t / 3f) * (1f - Ease.smooth(Ease.span(t, Backstab.LENGTH - 12f, Backstab.LENGTH - 2f)));
    }

    /** How far back from his place he still is (0..1): he's only just been put behind them, and comes the last step himself. */
    static float steppingIn(float t) {
        return 1f - Ease.smooth(t / 8f);
    }

    private static void stabber(LivingEntity e, HumanoidModel<?> m, PoseStack ps, BackstabClient.Scene scene, float partial) {
        float t = scene.time(partial), fade = scene.fade(partial), kill = Backstab.KILL, grip = Backstab.GRIP;
        int seed = scene.seed;
        float w = part(t) * fade, stepBack = 5.5f * steppingIn(t) * fade;
        if (w <= 0.001f && stepBack <= 0.01f) return;
        float side = scene.leftHanded ? -1f : 1f; // (+: the knife's in his right hand, the other hand's his left)
        float px = pixels(e);
        float back = Math.max((scene.apart - scene.back) * px, 4f);
        float low = Mth.clamp((1.5f - scene.tall) / 0.9f, 0f, 1f); // (something small: he bends down to it)
        Hurt h = hurt(t, seed);
        float theirs = h.weight * fade;

        // ---- his body: it goes first (just ahead of the arm, his head a tick behind), and turning comes before weight
        float in = Ease.smooth(Ease.span(t, 2f, 9f)), after = Ease.smooth(Ease.span(t, kill + 2f, kill + 10f));
        // (on the way out it's the other way round: the knife comes first and his body follows it back)
        float tb = t + 0.4f, ts = t + 0.1f, th = t - 0.6f, tl = t - 0.7f;
        float twist = -0.3f * in, bend = (0.12f + 0.3f * low) * in, pitch = 0.08f * in, shift = 0f, lunge = 0f;
        for (int i = 0; i < N; i++) {
            float c = coil(i, tb), s = Math.min(Math.max(strike(i, tb), strike(i, tl)), 1.1f), o = out(i, tl);
            float v = 1f + 0.15f * Ease.hash(i, seed + 3); // (no two alike)
            twist += -0.26f * c + (pick(TWIST, i) + 0.3f) * v * s - 0.16f * o;
            bend += -0.08f * c + pick(BEND, i) * v * s - 0.05f * o;
            pitch += -0.03f * c + pick(PITCH, i) * s - 0.02f * o;
            lunge += s;
            shift += -0.6f * coil(i, ts) + pick(SHIFT, i) * Math.min(Math.max(strike(i, ts), strike(i, tl)), 1.1f) - 0.4f * out(i, tl);
        }
        // after: he straightens, bent a little over what's at his feet, and breathes hard
        float calm = Mth.sin(t * 0.33f), pant = Mth.sin((t - kill) * 0.6f);
        float heave = Mth.lerp(after, 0.012f * calm, 0.045f * pant * (1f - 0.4f * Ease.smooth(Ease.span(t, kill + 16f, Backstab.LENGTH - 10f))));
        twist = Mth.lerp(after, twist, -0.04f);
        bend = Mth.lerp(after, bend, 0.14f + 0.3f * low) + heave;
        pitch = Mth.lerp(after, pitch, 0.02f);
        // the step in: one leg out in front, leaning into it, down a little as he lands on it
        float stride = Ease.hump(t, 0f, 3.2f, 8.5f);
        bend += 0.14f * Ease.hump(t, 0f, 4f, 10f);
        float lead = -0.55f * stride - 0.1f * lunge, trail = 0.45f * stride + 0.16f * lunge;
        float drop = 12f * (1f - Mth.cos((Math.abs(lead) + Math.abs(trail)) * 0.5f));
        shift -= stepBack;

        // where that puts his shoulders (pixels forward of where they'd be standing straight, and down)
        float lean = 22f * Mth.sin(pitch) + 10f * Mth.sin(bend) + shift;
        float knifeFwd = lean + 5f * Mth.sin(twist), offFwd = lean - 5f * Mth.sin(twist);
        float shoulderY = 2f + drop + 10f * (1f - Mth.cos(bend));

        // ---- the knife arm: swung to put the point just where it's wanted, whatever the rest of him is doing
        float depth = READY, wide = 0.1f, aim = 0f, into = 0f;
        for (int i = 0; i < N; i++) {
            float c = coil(i, t), s = strike(i, t), o = out(i, t), s1 = Math.min(s, 1f);
            float deep = pick(DEPTH, i) * (1f + 0.12f * Ease.hash(i, seed + 5));
            // (the last is pushed slowly further in while it's held)
            if (i == LAST) deep *= 1f + 0.15f * Ease.smooth(Ease.span(t, Backstab.STABS[i] + 1f, Backstab.STABS[i] + 5f));
            depth += c * (pick(DRAWN, i) - READY) + s * (deep - READY) + o * (FREED - READY);
            wide += 0.22f * c + 0.38f * o - 0.08f * s1;
            aim += s1 * (pick(AIM, i) + 0.06f * Ease.hash(i, seed + 7));
            into += s1;
        }
        into = Math.min(into, 1f);
        float turn = wrench(t);
        depth += 0.25f * Ease.shake(t * 2.3f, seed + 13) * into + 0.5f * Math.abs(turn);
        wide = Math.min(wide, 0.62f) + 0.4f * turn;
        float reach = (back + h.backFwd() * theirs - knifeFwd + depth) / (TIP * Mth.cos(aim));
        // (never quite at full stretch; and between stabs it's kept low and behind him, however far off their back is)
        float knifeX = TIP_ANGLE - (float) Math.asin(Mth.clamp(reach, -0.75f, 0.94f));
        knifeX = Math.max(knifeX, Mth.lerp(into, 0.3f, -1f)) - pitch;
        knifeX += (0.012f + 0.02f * into) * Ease.noise(t * 1.9f, seed + 17);
        float knifeY = -side * ((1f - into) * twist + aim + 0.12f * turn);
        // after: it sinks to his side, slowly
        float lower = Ease.smooth(Ease.span(t, kill + 5f, kill + 26f));
        knifeX = Mth.lerp(lower, knifeX, 0.07f - 0.5f * heave);
        wide = Mth.lerp(lower, wide, 0.07f);

        // ---- the other hand: out to their shoulder, on it (wherever it goes), and off it as they drop
        float on = Ease.smooth(Ease.span(t, grip - 6.5f, grip));
        float falling = Ease.in(Ease.span(t, kill, kill + 3f));
        float hold = on * (1f - Ease.smooth(Ease.span(t, kill + 1f, kill + 7f)));
        float top = 24f - (scene.rise + (scene.upright ? 0.78f : 0.92f) * scene.tall) * px + 0.5f;
        float gy = top + h.shoulderDown() * theirs + 7f * falling - shoulderY;
        float gz = (scene.upright ? scene.apart * px : back + 2f) + h.shoulderFwd() * theirs + 4f * falling - offFwd;
        float gx = side * ((scene.upright ? 4.6f : 3f) - 5f * Mth.cos(twist));
        float flat = Mth.sqrt(gx * gx + gz * gz);
        float gripX = (float) Math.atan2(-flat, gy) - pitch + 0.02f * Ease.noise(t * 1.3f, seed + 19);
        float gripY = (float) Math.atan2(-gx, gz);
        // (hanging, it swings a little as it comes to rest)
        float hangX = 0.05f - 0.5f * heave + 0.16f * Ease.ring(t - (kill + 6f), 0.08f, 0.22f);
        float offX = Mth.lerp(hold, hangX, gripX), offY = hold * gripY;
        float offOut = Mth.lerp(hold, 0.06f, 0f) + 0.22f * Ease.hump(t, grip - 6.5f, grip - 3f, grip);

        // ---- his head: a tick behind his body. On the back of their neck; down to the knife as it's drawn; then at the body
        float headX = 0.34f, headY = side * 0.08f * in, headZ = -side * 0.06f * in;
        for (int i = 0; i < N; i++) {
            float c = coil(i, th), s = Math.min(strike(i, th), 1.1f), o = out(i, th);
            headX += 0.2f * c + 0.1f * s - 0.12f * o;
            headY += side * (0.14f * c - 0.05f * s);
        }
        float down = Ease.smooth(Ease.span(t, kill + 1.5f, kill + 9f));
        headX = Mth.lerp(down, headX, 0.9f) + 0.025f * Ease.noise(t * 0.6f, seed + 21) - 0.6f * heave;
        headY = Mth.lerp(down, headY, -side * 0.05f) + 0.03f * Ease.noise(t * 0.45f, seed + 23);
        headZ = Mth.lerp(down, headZ, side * 0.09f);

        Rig r = new Rig();
        r.yaw = square(scene, e, partial) * w;
        r.shift = shift * Math.max(w, steppingIn(t) * fade); // (the step in is there from the first frame)
        r.drop = drop * w;
        r.pitch = pitch * w;
        r.bend = bend;
        r.twist = -side * twist;
        r.headX = headX;
        r.headY = headY;
        r.headZ = headZ;
        r.rShoulder = r.lShoulder = 16f * heave;
        boolean right = side > 0f;
        // (the right arm's out to the side with +z, the left with -z)
        r.rArmX = right ? knifeX : offX;
        r.rArmY = right ? knifeY : offY;
        r.rArmZ = right ? wide : offOut;
        r.lArmX = right ? offX : knifeX;
        r.lArmY = right ? offY : knifeY;
        r.lArmZ = right ? -offOut : -wide;
        r.rLeg = right ? trail : lead;
        r.lLeg = right ? lead : trail;
        apply(m, ps, w, r);
    }

    // ================================================================ the one it's done to

    /** A player, or anything else built like one. */
    private static void person(LivingEntity e, HumanoidModel<?> m, PoseStack ps, BackstabClient.Scene scene, float partial) {
        float t = scene.time(partial);
        int seed = scene.seed;
        Hurt h = hurt(t, seed);
        float w = h.weight * scene.fade(partial);
        if (w <= 0.001f) return;
        // which shoulder the hand's on (+: their left; one of his villagers has no hand to spare), and which leg goes forward
        float held = scene.attackerIsVillager ? 0f : scene.leftHanded ? -1f : 1f;
        float front = Ease.hash(1, seed) >= 0f ? 1f : -1f;
        float way = Ease.hash(2, seed) >= 0f ? 1f : -1f;

        Rig r = new Rig();
        r.yaw = square(scene, e, partial) * w;
        r.shift = h.fwd * w;
        r.drop = (h.drop - h.lift) * w;
        r.pitch = h.pitch * w;
        // (hanging from the one shoulder: the other drops, and comes forward)
        r.roll = -held * 0.04f * h.sag * w;
        r.bend = h.bend;
        r.twist = -held * 0.22f * h.sag + way * 0.08f * h.arch;
        r.rLeg = -front * h.legs;
        r.lLeg = front * h.legs;
        // head: thrown back a tick after their back arches, hanging forward (and to one side) more each time
        r.headX = Mth.clamp(-0.75f * h.late + 0.55f * h.sag - 0.3f * h.grab + 0.04f * h.shake, -1.0f, 0.9f);
        r.headY = 0.3f * h.strain * Ease.noise(t * 0.35f, seed + 4);
        r.headZ = -(held == 0f ? way : held) * 0.28f * h.sag + way * 0.1f * h.arch;
        // arms: clawing at the air in front as they pull away; flung out and back at the stab; curling in over it after
        float reach = 0.5f * h.strain * (1f - h.curl);
        float out = 0.08f + 0.95f * h.fling + 0.15f * reach, in = 0.55f * h.curl;
        r.rArmX = -reach * (0.9f + 0.5f * Ease.noise(t * 0.9f, seed + 6)) + 0.45f * h.fling - 0.8f * h.curl + 0.05f * h.shake;
        r.lArmX = -reach * (0.9f + 0.5f * Ease.noise(t * 0.9f, seed + 7)) + 0.45f * h.fling - 0.72f * h.curl - 0.05f * h.shake;
        r.rArmY = -in;
        r.lArmY = in;
        r.rArmZ = out;
        r.lArmZ = -0.9f * out;
        // shoulders up round their ears at the hand, and at each stab; the one that's held stays up as the other sinks
        r.rShoulder = -h.hunch + 0.6f * h.sag * held;
        r.lShoulder = -h.hunch - 0.6f * h.sag * held;
        apply(m, ps, w, r);
    }

    /**
     * Anything else. A villager: head thrown back and lolling, the crossed arms coming apart at each stab, sagging at
     * the hips. An animal has only its whole body to do it with: shoved forward and up at each stab, listing over
     * further each time, shaking.
     */
    private static void creature(LivingEntity e, EntityModel<?> model, PoseStack ps, BackstabClient.Scene scene, float partial) {
        float t = scene.time(partial);
        int seed = scene.seed;
        Hurt h = hurt(t, seed);
        float w = h.weight * scene.fade(partial);
        if (w <= 0.001f) return;
        float way = Ease.hash(2, seed) >= 0f ? 1f : -1f;
        if (model instanceof VillagerModel<?> vm) {
            ModelPart root = vm.root(), head = vm.getHead(), rightLeg = root.getChild("right_leg"), leftLeg = root.getChild("left_leg");
            float legs = 0.7f * h.legs * w, bend = h.bend * w;
            ps.translate(0f, FEET, 0f);
            ps.translate(0f, (12f * (1f - Mth.cos(legs)) - h.lift * w) / 16f, -h.fwd * w / 16f);
            ps.mulPose(Axis.XP.rotation(h.pitch * w));
            ps.mulPose(Axis.ZP.rotation(way * 0.04f * h.sag * w));
            ps.translate(0f, -FEET, 0f);
            // (bent at the hips: all of them turned about their hips, and the legs turned back to stand as they were)
            ps.translate(0f, 0.75f, 0f);
            ps.mulPose(Axis.XP.rotation(bend));
            ps.translate(0f, -0.75f, 0f);
            float front = Ease.hash(1, seed) >= 0f ? 1f : -1f;
            rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, 0f) - front * legs - bend;
            leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, 0f) + front * legs - bend;
            head.xRot = Mth.lerp(w, head.xRot, Mth.clamp(-0.75f * h.late + 0.55f * h.sag - 0.3f * h.grab, -1.0f, 0.9f));
            head.yRot = Mth.lerp(w, head.yRot, 0.3f * h.strain * Ease.noise(t * 0.35f, seed + 4));
            head.zRot = Mth.lerp(w, head.zRot, way * (0.28f * h.sag + 0.1f * h.arch) + 0.04f * h.shake);
            // their arms come uncrossed (thrown down and apart as far as that goes), and hang lower as they weaken
            VillagerKnife.arms(vm, (0.5f * h.fling + 0.22f * h.sag + 0.03f * h.shake) * w, (0.8f * h.sag - 0.9f * h.hunch) * w, -1.2f * h.fling * w);
            return;
        }
        ps.translate(0f, FEET, 0f);
        ps.translate(0f, -1.6f * h.lift * w / 16f, -(h.fwd + 1.2f * h.arch) * w / 16f);
        ps.mulPose(Axis.XP.rotation((0.09f * h.fling + 0.05f * h.arch - 0.04f * h.sag) * w));
        ps.mulPose(Axis.ZP.rotation(way * (0.11f * h.sag + 0.02f * h.shake) * w));
        ps.translate(0f, -FEET, 0f);
    }
}
