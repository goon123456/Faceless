package com.faceless.client;

import com.faceless.haunt.Backstab;
import com.faceless.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * One of his villagers with a knife. They step in behind you and, from inside their robe, behind the crossed sleeves,
 * the blade swings up and out. Each stab the arms draw it in and back (the whole of them rearing back a little), then
 * they throw their weight forward from the hips and it goes in, head bowed over your shoulder; it stays in a moment,
 * shaking, and is worked out again more slowly. The last is slow and deep, held, and twisted. Then they straighten,
 * look down at what's at their feet, and the blade goes back the way it came.
 *
 * Timed by the same beats as a player's backstab (see {@link BackstabPose}, which calls {@link #pose} for them).
 */
public final class VillagerKnife {
    private VillagerKnife() {}

    // the crossed arms, as the villager model has them
    private static final float ARMS_Y = 3f, ARMS_Z = -1f, ARMS_X = -0.75f;
    /** The hands hidden in the sleeves, measured from where the crossed arms hinge (model pixels, along and across them). */
    private static final float GRIP_ALONG = 2.7f, GRIP_ACROSS = -0.37f;
    /** From the hands to the point of the blade (model pixels), and how far down the knife points of itself (radians). */
    private static final float BLADE = 10.7f, DROOP = 0.139f;
    /** Each stab: how far they throw themselves forward at the hips (radians), and their weight forward (pixels). */
    private static final float[] LEAN = {0.2f, 0.16f, 0.26f, 0.3f}, SHIFT = {1.0f, 0.7f, 1.4f, 2.0f};

    /** Crossed arms we've moved (nothing in the game moves them back). */
    @Nullable private static ModelPart posed;
    /** This frame's knife, for the villager being drawn: where the hands are, how it's held, how far out it is. */
    private static int knifeFor = -1;
    private static float handY, handZ, tilt, slide, roll, drawn;

    /** Moves a villager's crossed arms from where they always are: turned (+: down toward hanging), lower, further back. */
    static void arms(VillagerModel<?> model, float turn, float down, float back) {
        ModelPart arms = model.root().getChild("arms");
        arms.xRot = ARMS_X + turn;
        arms.y = ARMS_Y + down;
        arms.z = ARMS_Z + back;
        posed = arms;
    }

    /** The crossed arms, back as they always are, and no knife (before anything else is drawn with that model). */
    static void putBack() {
        knifeFor = -1;
        if (posed == null) return;
        posed.xRot = ARMS_X;
        posed.y = ARMS_Y;
        posed.z = ARMS_Z;
        posed = null;
    }

    /** One of his villagers in a backstab, {@code scene}: all of them, for this frame (their model's just been animated). */
    static void pose(Villager v, VillagerModel<?> model, PoseStack ps, BackstabClient.Scene scene, float partial) {
        float t = scene.time(partial), fade = scene.fade(partial), kill = Backstab.KILL;
        int seed = scene.seed, n = BackstabPose.N;
        float w = BackstabPose.part(t) * fade, stepBack = 4f * BackstabPose.steppingIn(t) * fade;
        if (w <= 0.001f && stepBack <= 0.01f) return;
        float back = Math.max((scene.apart - scene.back) * BackstabPose.pixels(v), 4f);
        BackstabPose.Hurt h = BackstabPose.hurt(t, seed);
        float theirs = h.weight * fade;

        // ---- their body: it goes first (just ahead of the arms, their head a tick behind), and the lean comes before the weight
        float in = Ease.smooth(Ease.span(t, 2f, 9f)), after = Ease.smooth(Ease.span(t, kill + 2f, kill + 10f));
        // (on the way out it's the other way round: the knife comes first and their body follows it back)
        float tb = t + 0.4f, ts = t + 0.1f, th = t - 0.6f, tl = t - 0.7f;
        float lean = 0.05f * in, sway = 0f, shift = 0f, lunge = 0f;
        for (int i = 0; i < n; i++) {
            float c = BackstabPose.coil(i, tb), o = BackstabPose.out(i, tl);
            float s = Math.min(Math.max(BackstabPose.strike(i, tb), BackstabPose.strike(i, tl)), 1.1f);
            float vary = 1f + 0.15f * Ease.hash(i, seed + 3), way = Ease.hash(i, seed + 9) >= 0f ? 1f : -1f; // (no two alike)
            lean += -0.1f * c + BackstabPose.pick(LEAN, i) * vary * s - 0.06f * o;
            sway += way * (-0.1f * c + 0.14f * s);
            lunge += s;
            shift += -0.5f * BackstabPose.coil(i, ts) + BackstabPose.pick(SHIFT, i) * Math.min(Math.max(BackstabPose.strike(i, ts), BackstabPose.strike(i, tl)), 1.1f)
                    - 0.3f * BackstabPose.out(i, tl);
        }
        // after: upright again, bowed a little over what's at their feet, breathing hard
        float calm = Mth.sin(t * 0.33f), pant = Mth.sin((t - kill) * 0.6f);
        float heave = Mth.lerp(after, 0.01f * calm, 0.04f * pant * (1f - 0.4f * Ease.smooth(Ease.span(t, kill + 16f, Backstab.LENGTH - 10f))));
        lean = Mth.lerp(after, lean, 0.1f) + heave;
        // the step in
        float stride = Ease.hump(t, 0f, 3.2f, 8.5f);
        lean += 0.1f * Ease.hump(t, 0f, 4f, 10f);
        float front = -0.45f * stride - 0.08f * lunge, rear = 0.38f * stride + 0.12f * lunge;
        float drop = 12f * (1f - Mth.cos((Math.abs(front) + Math.abs(rear)) * 0.5f));
        shift = (shift - stepBack) * Math.max(w, BackstabPose.steppingIn(t) * fade); // (the step in is there from the first frame)
        lean *= w;

        // ---- the crossed arms, and the knife in the hands inside them
        float turn = 0f, down = 0f, out = 0f, point = 0.14f, depth = BackstabPose.READY, into = 0f;
        for (int i = 0; i < n; i++) {
            float c = BackstabPose.coil(i, t), s = BackstabPose.strike(i, t), o = BackstabPose.out(i, t), s1 = Math.min(s, 1f);
            float deep = BackstabPose.pick(BackstabPose.DEPTH, i) * (1f + 0.12f * Ease.hash(i, seed + 5));
            // (the last is pushed slowly further in while it's held)
            if (i == BackstabPose.LAST) deep *= 1f + 0.15f * Ease.smooth(Ease.span(t, Backstab.STABS[i] + 1f, Backstab.STABS[i] + 5f));
            depth += c * (0.6f * BackstabPose.pick(BackstabPose.DRAWN, i) - BackstabPose.READY) + s * (deep - BackstabPose.READY)
                    + o * (BackstabPose.FREED - BackstabPose.READY);
            turn += 0.18f * c - 0.28f * s1 + 0.1f * o;
            out += 1.2f * c - 3.2f * s1 + 0.6f * o;
            down += 0.4f * c - 0.6f * s1;
            point += 0.1f * c - 0.3f * s1 + 0.12f * o;
            into += s1;
        }
        into = Math.min(into, 1f);
        float wrench = BackstabPose.wrench(t);
        depth += 0.25f * Ease.shake(t * 2.3f, seed + 13) * into + 0.5f * Math.abs(wrench);
        turn += (0.01f + 0.02f * into) * Ease.noise(t * 1.9f, seed + 17) - 0.3f * heave;
        float armsX = ARMS_X + turn * w, armsY = ARMS_Y + down * w, armsZ = ARMS_Z + out * w;
        arms(model, turn * w, down * w, out * w);

        // the blade: swung up out of the robe at the start, and back down into it when it's done
        drawn = Ease.smooth(Ease.span(t, 3f, 9f)) * (1f - Ease.smooth(Ease.span(t, kill + 12f, kill + 20f))) * fade;
        tilt = Mth.lerp(drawn, 1.43f, Mth.lerp(w, 0.14f, point));
        handY = armsY + GRIP_ALONG * Mth.cos(armsX) - GRIP_ACROSS * Mth.sin(armsX) + 1f * (1f - drawn);
        handZ = armsZ + GRIP_ALONG * Mth.sin(armsX) + GRIP_ACROSS * Mth.cos(armsX) + 2.4f * (1f - drawn);
        // pushed out of the sleeves (or drawn up into them) just as far as puts the point where it's wanted
        float reach = -(handY - 12f) * Mth.sin(lean) - handZ * Mth.cos(lean);
        float want = back + h.backFwd() * theirs - shift + depth;
        slide = drawn * Mth.clamp((want - reach) / Math.max(Mth.cos(tilt + DROOP + lean), 0.3f) - BLADE, -4.2f, 4f);
        roll = 0.9f * wrench + 0.03f * into * Ease.noise(t * 2.7f, seed + 29);
        knifeFor = v.getId();

        // ---- the whole of them: stepped in, turned square to you, thrown forward at the hips
        ps.translate(0f, 1.501f, 0f);
        ps.mulPose(Axis.YP.rotation((BackstabPose.square(scene, v, partial) + sway) * w));
        ps.translate(0f, drop * w / 16f, -shift / 16f);
        ps.translate(0f, -1.501f, 0f);
        // (bent at the hips: all of them turned about their hips, and the legs turned back to stand as they were)
        ps.translate(0f, 0.75f, 0f);
        ps.mulPose(Axis.XP.rotation(lean));
        ps.translate(0f, -0.75f, 0f);
        ModelPart root = model.root(), head = model.getHead(), rightLeg = root.getChild("right_leg"), leftLeg = root.getChild("left_leg");
        rightLeg.xRot = Mth.lerp(w, rightLeg.xRot, rear) - lean;
        leftLeg.xRot = Mth.lerp(w, leftLeg.xRot, front) - lean;

        // ---- their head: a tick behind their body. Bowed over your shoulder, lower at each stab; then down at the body
        float headX = 0.3f * in, tip = Ease.hash(0, seed + 31) >= 0f ? 1f : -1f;
        for (int i = 0; i < n; i++) {
            headX += 0.15f * BackstabPose.coil(i, th) + 0.25f * Math.min(BackstabPose.strike(i, th), 1.1f) - 0.1f * BackstabPose.out(i, th);
        }
        float look = Ease.smooth(Ease.span(t, kill + 1.5f, kill + 9f));
        headX = Mth.lerp(look, headX, 0.8f) + 0.025f * Ease.noise(t * 0.6f, seed + 21) - 0.6f * heave;
        // (their head's carried forward with the rest of them: it only bows the rest of the way)
        head.xRot = Mth.lerp(w, head.xRot, headX - 0.5f * lean);
        head.yRot = Mth.lerp(w, head.yRot, 0.03f * Ease.noise(t * 0.45f, seed + 23));
        head.zRot = Mth.lerp(w, head.zRot, tip * (0.07f * in + 0.05f * look));
    }

    /** Mod bus: villagers get the knife layer. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.VILLAGER);
        if (renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer living) {
            living.addLayer(new Layer(living, event.getContext().getItemInHandRenderer()));
        }
    }

    private static final class Layer extends RenderLayer<Villager, VillagerModel<Villager>> {
        private final ItemInHandRenderer items;
        private ItemStack knife = ItemStack.EMPTY;

        Layer(RenderLayerParent<Villager, VillagerModel<Villager>> parent, ItemInHandRenderer items) {
            super(parent);
            this.items = items;
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, Villager v, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            // (only the one posed a moment ago, and not while the blade's still, or again, all inside the robe)
            if (knifeFor != v.getId() || drawn <= 0.002f) return;
            if (knife.isEmpty()) knife = new ItemStack(ModItems.KNIFE.get());
            ps.pushPose();
            // in the hands inside the crossed sleeves, the blade toward your back
            ps.translate(0f, handY / 16f, handZ / 16f);
            ps.mulPose(Axis.XP.rotation(tilt));
            ps.translate(0f, 0f, -slide / 16f);
            ps.mulPose(Axis.XP.rotationDegrees(-90f));
            ps.mulPose(Axis.YP.rotationDegrees(180f));
            ps.translate(1f / 16f, 0f, 0f);
            ps.mulPose(Axis.YP.rotation(roll));
            items.renderItem(v, knife, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, ps, buffers, light);
            ps.popPose();
        }
    }
}
