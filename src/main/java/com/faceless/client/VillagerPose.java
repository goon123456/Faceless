package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A frightened villager, as you see them (how frightened is worked out by village/Nerves).
 *
 * A villager's arms are one piece, folded for good. When they need them, that piece isn't drawn and they're given two
 * of their own (the same sleeves, an elbow, and a hand out of the cuff), which unfold from where the folded ones were.
 *
 * Running, their arms are up and going (or their hands are on their head, or one arm's pumping: no two the same), they
 * lean into it, and they look back over their shoulder. On the ground they're either folded over their knees with
 * their arms over their head, or fallen back on one hand with the other arm up in front of their face; shaking,
 * flinching. Pointing, they've turned to it and stepped back, one arm straight at it and a hand to their mouth.
 * Begging, they're on their knees to you, hands up together, bowing to the ground and up again. Uneasy, they stand
 * hunched, arms held tighter, and keep snatching looks behind them.
 */
public final class VillagerPose {
    private VillagerPose() {}

    public static final int NONE = 0, NERVOUS = 1, PANIC = 2, COWER = 3, POINT = 4, BEG = 5, MOODS = 6;
    /** How fast each comes on, and goes (a tick's worth, of the whole way). */
    private static final float[] IN = {0f, 0.09f, 0.2f, 0.17f, 0.24f, 0.1f}, OUT = {0f, 0.07f, 0.13f, 0.1f, 0.16f, 0.09f};

    // the folded arms, as the villager model has them; and their hips
    private static final float ARMS_Y = 3f, ARMS_Z = -1f, ARMS_X = -0.75f, HIP = 12f;
    /** On the ground: how far down the whole of them comes (their legs laid flat). */
    private static final float DOWN = 10f;

    private static final class State {
        int mood, target = -1;
        final float[] w = new float[MOODS], wO = new float[MOODS];
        int since, unseen;
        /** Which way what they're afraid of is (the way they'd face to look at it), and how far up; where it last was, once it's gone. */
        float way, wayO, up, upO;
        boolean aimed;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();

    /** From the server: how this villager is, and what of. */
    static void set(int id, int mood, int target) {
        if (mood < 0 || mood >= MOODS) return;
        State s = STATES.get(id);
        if (s == null) {
            if (mood == NONE) return;
            s = new State();
            STATES.put(id, s);
        }
        if (s.mood != mood) s.since = 0;
        s.mood = mood;
        s.target = target;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || STATES.isEmpty() || mc.isPaused()) return;
        for (Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, State> e = it.next();
            State s = e.getValue();
            boolean any = false;
            for (int m = 1; m < MOODS; m++) {
                s.wO[m] = s.w[m];
                s.w[m] = m == s.mood ? Math.min(1f, s.w[m] + IN[m]) : Math.max(0f, s.w[m] - OUT[m]);
                any |= s.w[m] > 0f || s.wO[m] > 0f;
            }
            s.since++;
            Entity self = mc.level.getEntity(e.getKey());
            s.unseen = self instanceof Villager ? 0 : s.unseen + 1;
            // they turn to what it is (they don't snap round to it), and keep looking where it was if it's gone
            s.wayO = s.way;
            s.upO = s.up;
            Entity what = s.target >= 0 ? mc.level.getEntity(s.target) : null;
            if (self instanceof Villager v && what != null && what != v) {
                double dx = what.getX() - v.getX(), dz = what.getZ() - v.getZ();
                double dy = what.getY() + what.getBbHeight() * (what instanceof FacelessEntity ? 0.88 : 0.82) - (v.getY() + v.getBbHeight() * 0.68);
                float way = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f, up = (float) Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz));
                if (!s.aimed) {
                    s.way = s.wayO = way;
                    s.up = s.upO = up;
                    s.aimed = true;
                } else {
                    s.way += Mth.wrapDegrees(way - s.way) * 0.3f;
                    s.up += (up - s.up) * 0.3f;
                }
            } else if (s.target < 0 && !any) {
                s.aimed = false;
            }
            if ((s.mood == NONE && !any) || s.unseen > 200) it.remove();
        }
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.clear();
    }

    // ================================================================ the pose

    /** Everything a mood can ask of them, added up over the moods they're in (each by how far in it they are). */
    private static final class Rig {
        float drop, yaw, back, lean, roll, twist;
        // their head: set outright (by `headOver` of the way), and nudged on top of that
        float headX, headY, headZ, headOver, nodX, nodY, nodZ;
        float legR, legL, legRy, legLy, legOver, legMore;
        // their own two arms, out of the fold (by `free`): which way each upper arm goes from the shoulder, and each
        // forearm from the elbow (as they stand: x to their left, y down, z behind them)
        float free;
        final float[] right = new float[6], left = new float[6];
        // the folded arms, while they're still folded
        float armsTurn, armsDown;

        void clear() {
            drop = yaw = back = lean = roll = twist = 0f;
            headX = headY = headZ = headOver = nodX = nodY = nodZ = 0f;
            legR = legL = legRy = legLy = legOver = legMore = 0f;
            free = armsTurn = armsDown = 0f;
            java.util.Arrays.fill(right, 0f);
            java.util.Arrays.fill(left, 0f);
        }

        void head(float w, float x, float y, float z) {
            headOver += w;
            headX += w * x;
            headY += w * y;
            headZ += w * z;
        }

        void legs(float w, float right, float left, float rightOut, float leftOut) {
            legOver += w;
            legR += w * right;
            legL += w * left;
            legRy += w * rightOut;
            legLy += w * leftOut;
        }

        /**
         * One arm ({@code mine}: their right; otherwise their left): the upper arm goes out from their side by {@code uo},
         * down by {@code ud}, forward by {@code uf} (only the direction counts), and the forearm from there the same way.
         */
        void arm(float w, boolean mine, float uo, float ud, float uf, float fo, float fd, float ff) {
            float[] a = mine ? right : left;
            float side = mine ? -1f : 1f;
            float ul = w / Math.max(Mth.sqrt(uo * uo + ud * ud + uf * uf), 1e-4f), fl = w / Math.max(Mth.sqrt(fo * fo + fd * fd + ff * ff), 1e-4f);
            a[0] += side * uo * ul;
            a[1] += ud * ul;
            a[2] -= uf * ul;
            a[3] += side * fo * fl;
            a[4] += fd * fl;
            a[5] -= ff * fl;
        }
    }

    private static final Rig RIG = new Rig();
    private static final Matrix4f TURN = new Matrix4f();
    private static final Vector3f AT = new Vector3f();

    /** The model we've moved about (it's everyone's: put back when this one's drawn). */
    @Nullable private static VillagerModel<?> posed;
    /** This frame's arms, for the villager being drawn. */
    private static int armsFor = -1;
    private static float armsFree, armsTurn, armsDown;
    private static final float[] RIGHT = new float[6], LEFT = new float[6];

    /** Called for every living thing that's drawn, right after its model's been animated (see mixin/LivingEntityRendererMixin). */
    public static void afterSetupAnim(LivingEntity entity, EntityModel<?> model, float partial) {
        if (STATES.isEmpty() || !(entity instanceof Villager v) || !(model instanceof VillagerModel<?> m)) return;
        State s = STATES.get(v.getId());
        if (s == null || !v.isAlive() || v.isSleeping() || BackstabClient.sceneOf(v) != null) return;
        // (not a body's stand-in, which lies as its ragdoll lies)
        if (v.level().getEntity(v.getId()) != v) return;
        float[] w = new float[MOODS];
        float total = 0f;
        for (int i = 1; i < MOODS; i++) {
            w[i] = Ease.smooth(Mth.lerp(partial, s.wO[i], s.w[i]));
            total += w[i];
        }
        if (total <= 0.001f) return;
        if (total > 1f) {
            for (int i = 1; i < MOODS; i++) w[i] /= total;
        }

        float age = v.tickCount + partial, since = s.since + partial;
        int seed = v.getId() * 31 + 7;
        float walk = Math.min(v.walkAnimation.speed(partial), 1f), stride = v.walkAnimation.position(partial) * 0.6662f;

        // what they're afraid of: which way it is from the way they're standing, and how far up
        boolean has = s.aimed;
        float turn = !has ? 0f : Mth.wrapDegrees(Mth.rotLerp(partial, s.wayO, s.way) - Mth.rotLerp(partial, v.yBodyRotO, v.yBodyRot)) * Mth.DEG_TO_RAD;
        float up = has ? Mth.lerp(partial, s.upO, s.up) : 0f;

        ModelPart root = m.root(), head = m.getHead(), body = root.getChild("body"), arms = root.getChild("arms");
        ModelPart rightLeg = root.getChild("right_leg"), leftLeg = root.getChild("left_leg");
        Rig r = RIG;
        r.clear();
        if (w[NERVOUS] > 0f) nervous(r, w[NERVOUS], age, seed, has, turn - head.yRot);
        if (w[PANIC] > 0f) panic(r, w[PANIC], age, seed, walk, stride);
        if (w[COWER] > 0f) cower(r, w[COWER], age, since, seed, has && !v.isBaby(), turn, up);
        if (w[POINT] > 0f) point(r, w[POINT], age, since, seed, turn, up);
        if (w[BEG] > 0f) beg(r, w[BEG], age, seed, turn, up);

        // ---- the whole of them: down, turned to it, a step back
        root.y += r.drop;
        root.z += r.back;
        root.yRot += r.yaw;

        // ---- their body, about their hips; their head and their folded arms go with it
        TURN.identity().translate(0f, HIP, 0f).rotateZYX(r.roll, r.twist, r.lean).translate(0f, -HIP, 0f);
        TURN.transformPosition(AT.set(0f, 0f, 0f));
        body.x = AT.x;
        body.y = AT.y;
        body.z = AT.z;
        body.xRot = r.lean;
        body.yRot = r.twist;
        body.zRot = r.roll;
        head.x = AT.x;
        head.y = AT.y;
        head.z = AT.z;
        float over = Math.min(r.headOver, 1f);
        head.xRot = Mth.lerp(over, head.xRot, r.headX) + r.nodX + r.lean;
        head.yRot = Mth.lerp(over, head.yRot, r.headY) + r.nodY + r.twist;
        head.zRot = Mth.lerp(over, head.zRot, r.headZ) + r.nodZ + r.roll;
        TURN.transformPosition(AT.set(0f, ARMS_Y + r.armsDown, ARMS_Z));
        arms.x = AT.x;
        arms.y = AT.y;
        arms.z = AT.z;
        arms.xRot = ARMS_X + r.armsTurn + r.lean;
        arms.yRot = r.twist;
        arms.zRot = r.roll;

        // ---- their legs: thrown further when they run; laid flat when they're down
        float legs = Math.min(r.legOver, 1f);
        rightLeg.xRot = Mth.lerp(legs, Mth.clamp(rightLeg.xRot * (1f + r.legMore), -1.25f, 1.25f), r.legR);
        leftLeg.xRot = Mth.lerp(legs, Mth.clamp(leftLeg.xRot * (1f + r.legMore), -1.25f, 1.25f), r.legL);
        rightLeg.yRot = r.legRy;
        leftLeg.yRot = r.legLy;

        // ---- their own arms, out of the fold (drawn by the layer below, in place of the folded ones)
        float free = Ease.smooth(Math.min(r.free, 1f));
        if (free > 0.001f) {
            System.arraycopy(r.right, 0, RIGHT, 0, 6);
            System.arraycopy(r.left, 0, LEFT, 0, 6);
            armsFree = free;
            armsTurn = r.armsTurn;
            armsDown = r.armsDown;
            armsFor = v.getId();
            arms.visible = false;
        }
        posed = m;
    }

    /** After each one's drawn: the model's everyone's, and the game puts none of this back itself. */
    public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        armsFor = -1;
        if (posed == null) return;
        ModelPart root = posed.root();
        root.resetPose();
        posed.getHead().resetPose();
        root.getChild("body").resetPose();
        ModelPart arms = root.getChild("arms");
        arms.resetPose();
        arms.visible = true;
        root.getChild("right_leg").resetPose();
        root.getChild("left_leg").resetPose();
        posed = null;
    }

    // ================================================================ each of them

    /** Uneasy: hunched, arms held tighter, and every so often a quick look behind them (or at who it is). */
    private static void nervous(Rig r, float w, float age, int seed, boolean has, float toIt) {
        float t = age + (seed & 255) * 3.7f;
        float every = 46f + 14f * Ease.hash(1, seed);
        int i = Mth.floor(t / every);
        float look = beat(t - i * every, (0.5f + 0.5f * Ease.hash(i, seed)) * (every - 24f), 2.5f, 7f + 5f * (0.5f + 0.5f * Ease.hash(i, seed + 3)), 4f);
        float way = Ease.hash(i, seed + 7) >= 0f ? 1f : -1f;
        // (half the time it's at what's worrying them, if that's still there; otherwise over one shoulder or the other)
        float at = has && Ease.hash(i, seed + 11) > -0.2f ? Mth.clamp(toIt, -1.5f, 1.5f) : way * (1.1f + 0.3f * Ease.hash(i, seed + 13));
        float start = flinch(age, seed + 19, 70f);
        r.nodY += w * look * at;
        r.nodX += w * (0.1f + 0.06f * look - 0.1f * start);
        r.nodZ += w * 0.03f * Ease.noise(age * 0.07f, seed + 2);
        r.lean += w * (0.07f - 0.05f * start);
        r.roll += w * 0.03f * Ease.noise(age * 0.045f, seed + 5);
        r.twist += w * 0.25f * look * at * 0.3f;
        r.drop -= w * 0.5f * start;
        r.armsTurn += w * (-0.1f + 0.012f * Ease.shake(age * 1.4f, seed + 23) - 0.08f * start);
        r.armsDown += w * -0.5f;
    }

    /** Running for it. */
    private static void panic(Rig r, float w, float age, int seed, float run, float stride) {
        float f = age * 0.8f + (seed & 63);
        int kind = Math.floorMod(seed / 7, 3);
        int tuned = (int) DevTune.get("vil.kind", -1f); // (development only: every kind in a row)
        if (tuned >= 0) kind = Math.floorMod(seed / 31 + tuned, 3);
        boolean flip = (seed & 1) == 0;
        float s = Mth.sin(stride), c = Mth.cos(stride);
        r.lean += w * (0.08f + 0.2f * run);
        r.twist += w * 0.14f * run * s;
        r.roll += w * 0.05f * run * c;
        r.drop -= w * 1.2f * run * Math.abs(s);
        r.legMore += w * 0.7f;
        // over their shoulder, every couple of seconds
        float t = age + (seed & 255) * 2.3f, every = 44f + 12f * Ease.hash(2, seed);
        int i = Mth.floor(t / every);
        float back = beat(t - i * every, (0.5f + 0.5f * Ease.hash(i, seed + 1)) * (every - 22f), 3f, 8f, 4f);
        float way = Ease.hash(i, seed + 4) >= 0f ? 1f : -1f;
        r.nodY += w * way * 1.65f * back;
        r.nodX += w * (-0.14f - 0.2f * run + 0.08f * run * Mth.sin(stride * 2f) + 0.12f * back);
        r.nodZ += w * 0.07f * Mth.sin(f * 0.5f);
        r.twist += w * way * 0.3f * back;
        r.free += w;
        if (kind == 0) {
            // both arms up, and going
            for (int k = 0; k < 2; k++) {
                float g = f + k * 2.4f;
                r.arm(w, k == 0, 0.35f + 0.3f * Mth.sin(g * 1.3f), -1f, 0.15f + 0.3f * Mth.sin(g),
                        0.55f * Mth.sin(g * 1.7f), -1f, 0.25f + 0.45f * Mth.cos(g * 1.7f));
            }
        } else if (kind == 1) {
            // hands to their head, elbows out
            for (int k = 0; k < 2; k++) {
                float sh = 0.06f * Mth.sin(f * 1.6f + k * 1.7f);
                r.arm(w, k == 0, 0.7f, -0.8f + sh, 0.2f, -1f, -0.55f - sh, 0f);
            }
            r.nodY += w * 0.22f * Mth.sin(f * 1.1f) * (1f - back);
        } else {
            // one arm up and waving, the other pumping with their stride
            float pump = (flip ? -s : s) * run;
            r.arm(w, flip, 0.3f + 0.3f * Mth.sin(f * 1.2f), -1f, 0.1f, 0.6f * Mth.sin(f * 1.2f + 1f), -1f, 0.2f + 0.3f * Mth.cos(f * 1.9f));
            r.arm(w, !flip, 0.1f, 1f, -0.1f + 0.9f * pump, -0.15f, 0.3f - 0.3f * pump, 1f);
        }
    }

    /** On the ground. */
    private static void cower(Rig r, float w, float age, float since, int seed, boolean facing, float turn, float up) {
        float shake = Ease.shake(age * 2.3f, seed), start = flinch(age, seed + 3, 38f), breath = Mth.sin(age * 0.55f + seed);
        boolean flip = (seed & 2) == 0;
        float side = flip ? -1f : 1f;
        r.drop += w * DOWN;
        boolean curled = !facing || Ease.hash(5, seed) < -0.25f;
        int tuned = (int) DevTune.get("vil.cower", -1f); // (development only: both ways side by side)
        if (tuned >= 0) curled = Math.floorMod(seed / 31 + tuned, 2) == 0;
        if (curled) {
            // sat in a ball: folded right over their legs, head down between their arms
            r.lean += w * (1.12f + 0.03f * shake + 0.1f * start + 0.02f * breath);
            r.roll += w * 0.035f * Ease.shake(age * 1.9f, seed + 5);
            r.back += w * 3f;
            r.legs(w, -1.46f - 0.04f * start, -1.36f - 0.05f * start, 0.1f, -0.12f);
            r.head(w, 0.4f + 0.1f * start, 0.2f * side + 0.05f * Ease.noise(age * 0.3f, seed + 9), 0f);
            // (elbows out and up, hands in over the sides of their head; pulled in tighter at every start)
            float tight = 0.04f * shake + 0.25f * start;
            r.free += w;
            r.arm(w, flip, 0.6f - tight, -0.8f, 0.3f, -0.67f, -0.62f, -0.39f);
            r.arm(w, !flip, 0.55f - tight, -0.85f, 0.25f, -0.7f, -0.55f, -0.42f);
        } else {
            // fallen back on one hand, the other arm up in front of their face, looking away from it
            float fell = Ease.ring(since, 0.1f, 0.2f);
            r.yaw += w * turn;
            r.back += w * 2.5f;
            r.lean += w * (-0.42f + 0.025f * shake - 0.07f * start + 0.012f * breath - 0.1f * fell);
            r.roll += w * side * 0.06f;
            r.legs(w, -1.42f + 0.05f * Ease.noise(age * 0.5f, seed + 6), -1.27f + 0.06f * Ease.noise(age * 0.45f, seed + 8) - 0.12f * start,
                    0.14f, -0.3f);
            r.head(w, 0.2f - 0.25f * Mth.clamp(up, 0f, 1f) + 0.12f * start, side * (0.8f + 0.1f * start), side * 0.14f);
            float high = 0.06f * shake + 0.3f * start + 0.4f * Mth.clamp(up, 0f, 1f);
            r.free += w;
            r.arm(w, flip, 0.1f, -0.35f - high, 1f, -0.8f, -0.9f - 0.5f * high, 0.1f);
            r.arm(w, !flip, 0.25f, 0.36f, -0.93f, 0.2f, 0.4f, -0.9f);
        }
    }

    /** Stopped dead, pointing at it. */
    private static void point(Rig r, float w, float age, float since, int seed, float turn, float up) {
        boolean flip = (seed & 4) == 0;
        float e = Mth.clamp(up, -0.6f, 1.1f);
        float shake = Ease.shake(age * 1.6f, seed + 3), kick = Ease.ring(since, 0.11f, 0.2f);
        r.yaw += w * turn;
        r.back += w * (1.2f + 0.8f * kick);
        r.lean += w * (-0.13f - 0.12f * kick);
        r.legs(w, flip ? -0.14f : 0.3f, flip ? 0.3f : -0.14f, 0f, 0f);
        r.head(w, -0.8f * e + 0.03f * shake, 0f, 0.05f * shake);
        // the arm straight at it, shaking; the other hand to their mouth
        float aim = e + 0.035f * shake + 0.03f * Mth.sin(age * 0.9f) - 0.06f;
        r.free += w;
        r.arm(w, flip, -0.06f, -Mth.sin(aim), Mth.cos(aim), -0.03f, -Mth.sin(aim + 0.05f), Mth.cos(aim + 0.05f));
        r.arm(w, !flip, 0.2f, 0.3f, 0.9f, -1f, -0.9f + 0.05f * shake, -0.1f);
    }

    /** On their knees to you: hands up together, down to the ground, and up again. */
    private static void beg(Rig r, float w, float age, int seed, float turn, float up) {
        float t = age + (seed & 127) * 1.9f, every = 62f + 10f * Ease.hash(3, seed);
        float bow = beat(t - Mth.floor(t / every) * every, 14f, 11f, 12f, 13f);
        float plead = Mth.sin(age * 0.6f + seed), shake = Ease.shake(age * 2f, seed + 1);
        float e = Mth.clamp(up, -0.2f, 1.1f);
        r.yaw += w * turn;
        r.drop += w * DOWN;
        r.lean += w * (0.2f + 0.72f * bow + 0.02f * shake);
        r.legs(w, 1.5f, 1.6f, 0.04f, -0.04f);
        r.head(w, Mth.lerp(bow, -0.3f - 0.7f * e, 0.3f) + 0.02f * shake, 0.04f * Ease.noise(age * 0.4f, seed + 2), 0.05f * Ease.noise(age * 0.3f, seed + 4));
        // hands up together in front of them, shaken at you; stretched out along the ground when they're down
        r.free += w;
        for (int k = 0; k < 2; k++) {
            float p = 0.16f * plead + 0.03f * shake * (k == 0 ? 1f : -1f);
            r.arm(w, k == 0, Mth.lerp(bow, -0.15f, -0.1f), Mth.lerp(bow, 0.25f - 0.3f * e, -0.6f), 1f,
                    Mth.lerp(bow, -0.75f, -0.15f), Mth.lerp(bow, -1f - p - 0.4f * e, -0.5f), Mth.lerp(bow, 0.25f + p, 1f));
        }
    }

    /** Nothing, then (from {@code start}) up to 1 over {@code in} ticks, kept for {@code hold}, and down over {@code out}. */
    private static float beat(float t, float start, float in, float hold, float out) {
        return Ease.smooth(Ease.span(t, start, start + in)) * (1f - Ease.smooth(Ease.span(t, start + in + hold, start + in + hold + out)));
    }

    /** A start: nothing most of the time; now and then (about every {@code every} ticks) a sudden jump that dies away. */
    private static float flinch(float age, int seed, float every) {
        float t = age + (seed & 255) * 5.1f;
        int i = Mth.floor(t / every);
        float at = (0.5f + 0.5f * Ease.hash(i, seed)) * (every - 10f);
        return beat(t - i * every, at, 1.3f, 0.6f, 6f);
    }

    // ================================================================ their own two arms

    /** Mod bus: villagers get arms of their own (drawn only when they need them). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.VILLAGER);
        if (renderer instanceof LivingEntityRenderer living) living.addLayer(new Arms(living));
    }

    private static final class Arms extends RenderLayer<Villager, VillagerModel<Villager>> {
        private final ModelPart right, left, rightFore, leftFore, rightHand, leftHand;

        Arms(RenderLayerParent<Villager, VillagerModel<Villager>> parent) {
            super(parent);
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            // (the same sleeves as the folded arms; the forearm from the folded piece between them; a hand the colour of their nose)
            CubeDeformation snug = new CubeDeformation(-0.02f);
            PartDefinition r = root.addOrReplaceChild("right", CubeListBuilder.create().texOffs(44, 22).addBox(-2f, -2f, -2f, 4f, 8f, 4f),
                    PartPose.offset(-6f, ARMS_Y, ARMS_Z));
            PartDefinition rf = r.addOrReplaceChild("fore", CubeListBuilder.create().texOffs(40, 38).addBox(-2f, 0f, -2f, 4f, 4f, 4f, snug), PartPose.offset(0f, 6f, 0f));
            rf.addOrReplaceChild("hand", CubeListBuilder.create().texOffs(24, 0).addBox(-1f, 0f, -1f, 2f, 2f, 2f), PartPose.offset(0f, 3.6f, 0f));
            PartDefinition l = root.addOrReplaceChild("left", CubeListBuilder.create().texOffs(44, 22).mirror().addBox(-2f, -2f, -2f, 4f, 8f, 4f),
                    PartPose.offset(6f, ARMS_Y, ARMS_Z));
            PartDefinition lf = l.addOrReplaceChild("fore", CubeListBuilder.create().texOffs(40, 38).mirror().addBox(-2f, 0f, -2f, 4f, 4f, 4f, snug), PartPose.offset(0f, 6f, 0f));
            lf.addOrReplaceChild("hand", CubeListBuilder.create().texOffs(24, 0).mirror().addBox(-1f, 0f, -1f, 2f, 2f, 2f), PartPose.offset(0f, 3.6f, 0f));
            ModelPart baked = LayerDefinition.create(mesh, 64, 64).bakeRoot();
            right = baked.getChild("right");
            left = baked.getChild("left");
            rightFore = right.getChild("fore");
            leftFore = left.getChild("fore");
            rightHand = rightFore.getChild("hand");
            leftHand = leftFore.getChild("hand");
            for (ModelPart hand : new ModelPart[] {rightHand, leftHand}) {
                hand.xScale = 1.5f;
                hand.zScale = 1.5f;
                hand.yScale = 1.3f;
            }
        }

        private final Quaternionf fold = new Quaternionf(), out = new Quaternionf(), turned = new Quaternionf();
        private final Vector3f way = new Vector3f(), angles = new Vector3f();

        /** One arm: {@code side} -1 the right, 1 the left; out of the fold by {@code f}; {@code a}: which way it goes (see Rig). */
        private void arm(ModelPart upper, ModelPart fore, ModelPart hand, float side, float f, float[] a) {
            // the upper arm: from where the folded sleeve was, round to the way it's wanted (turned from pointing
            // straight ahead, so it never twists on the way up or down)
            way.set(a[0], a[1], a[2]);
            if (way.lengthSquared() < 1e-6f) way.set(0f, 1f, 0f);
            way.normalize();
            out.rotationTo(0f, 0f, -1f, way.x, way.y, way.z).rotateX(-Mth.HALF_PI);
            fold.rotationX(ARMS_X + armsTurn).slerp(out, f, turned).getEulerAnglesZYX(angles);
            upper.y = ARMS_Y + armsDown * (1f - f);
            upper.xRot = angles.x;
            upper.yRot = angles.y;
            upper.zRot = angles.z;
            // the forearm: folded, it lies across to the other sleeve; free, it goes on from the cuff
            way.set(a[3], a[4], a[5]);
            if (way.lengthSquared() < 1e-6f) way.set(0f, 1f, 0f);
            out.transformInverse(way.normalize());
            float bend = (float) Math.asin(Mth.clamp(way.z, -1f, 1f)), across = (float) Mth.atan2(-way.x, way.y);
            out.rotationZYX(across, 0f, bend);
            fold.rotationZ(side * Mth.HALF_PI).slerp(out, f, turned).getEulerAnglesZYX(angles);
            fore.x = -side * 2f * (1f - f);
            fore.y = 4f + 2f * f;
            fore.xRot = angles.x;
            fore.yRot = angles.y;
            fore.zRot = angles.z;
            hand.visible = f > 0.3f;
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, Villager v, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            if (armsFor != v.getId() || armsFree <= 0.001f || v.isInvisible()) return;
            arm(right, rightFore, rightHand, -1f, armsFree, RIGHT);
            arm(left, leftFore, leftHand, 1f, armsFree, LEFT);
            VillagerModel<Villager> model = getParentModel();
            ps.pushPose();
            model.root().translateAndRotate(ps);
            model.root().getChild("body").translateAndRotate(ps);
            int overlay = LivingEntityRenderer.getOverlayCoords(v, 0f);
            draw(ps, buffers, getTextureLocation(v), light, overlay);
            // (their clothes, as the game lays them over the rest of them)
            VillagerData data = v.getVillagerData();
            draw(ps, buffers, clothes("type", BuiltInRegistries.VILLAGER_TYPE.getKey(data.getType())), light, overlay);
            if (data.getProfession() != VillagerProfession.NONE && !v.isBaby()) {
                draw(ps, buffers, clothes("profession", BuiltInRegistries.VILLAGER_PROFESSION.getKey(data.getProfession())), light, overlay);
            }
            ps.popPose();
        }

        private void draw(PoseStack ps, MultiBufferSource buffers, ResourceLocation texture, int light, int overlay) {
            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
            right.render(ps, out, light, overlay);
            left.render(ps, out, light, overlay);
        }

        private static final Map<ResourceLocation, ResourceLocation> CLOTHES = new HashMap<>();

        private static ResourceLocation clothes(String kind, ResourceLocation key) {
            return CLOTHES.computeIfAbsent(key.withPrefix(kind + "/"), k -> k.withPath(p -> "textures/entity/villager/" + p + ".png"));
        }
    }
}
