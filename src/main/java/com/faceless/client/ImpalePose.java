package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.death.ImpaleWay;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * A player run through on one of his branches (haunt/Impaling), as everyone sees them: the branch's bloody point
 * standing out of their chest; both hands gripping it, as if to push it back out; head bowed over it; legs hanging.
 */
public final class ImpalePose {
    private ImpalePose() {}

    private static final IntOpenHashSet ON = new IntOpenHashSet();

    /** Players (by entity id) on a branch right now: how (ImpaleWay), and for the crown how many are still through them. */
    private static final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap WAY = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(),
            LEFT = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();

    public static void set(int entity, boolean on, int way, int left) {
        if (on) {
            ON.add(entity);
            WAY.put(entity, way);
            LEFT.put(entity, left);
        } else {
            ON.remove(entity);
            WAY.remove(entity);
            LEFT.remove(entity);
            LIMBS.remove(entity);
        }
    }

    public static boolean on(LivingEntity e) {
        return ON.contains(e.getId());
    }

    public static ImpaleWay way(LivingEntity e) {
        return ImpaleWay.of(WAY.getOrDefault(e.getId(), 0));
    }

    private static int left(LivingEntity e) {
        return LEFT.getOrDefault(e.getId(), 1);
    }

    public static void clear() {
        ON.clear();
        WAY.clear();
        LEFT.clear();
        SINCE.clear();
        OFF.clear();
        LAST_WAY.clear();
        LIMBS.clear();
    }

    /** When each of them was first seen on it (their own age then), so they ease into how they hang; and when they came off. */
    private static final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap SINCE = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(),
            OFF = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap(), LAST_WAY = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
    private static final float EASE_TICKS = 9f;

    /** One joint, eased by {@code w} from where the game had it to where it hangs. */
    private static float to(float w, float from, float hang) {
        return Mth.lerp(w, from, hang);
    }

    /**
     * Right after the model's posed (LivingEntityRendererMixin): how they hang, by how they're run through. Alive on
     * it: breathing badly, straining, going rigid when it tears them (the game's own hurt flash is the cue), and
     * slumping as there's less of them left.
     */
    public static void afterSetupAnim(LivingEntity e, Object model, float partial) {
        if (!(model instanceof HumanoidModel<?> m)) return;
        int id = e.getId();
        float t = e.tickCount + partial, w;
        ImpaleWay way;
        if (on(e)) {
            OFF.remove(id);
            if (!SINCE.containsKey(id)) SINCE.put(id, e.tickCount);
            LAST_WAY.put(id, way(e).ordinal());
            way = way(e);
            w = Ease.smooth(Mth.clamp((t - SINCE.get(id)) / EASE_TICKS, 0f, 1f));
        } else if (SINCE.containsKey(id)) {
            // just off it: back to themselves over a moment, not in one frame
            if (!OFF.containsKey(id)) OFF.put(id, e.tickCount);
            float gone = (t - OFF.get(id)) / EASE_TICKS;
            if (gone >= 1f || gone < 0f || !e.isAlive()) {
                SINCE.remove(id);
                OFF.remove(id);
                LAST_WAY.remove(id);
                return;
            }
            way = ImpaleWay.of(LAST_WAY.getOrDefault(id, 0));
            w = 1f - Ease.smooth(gone);
        } else {
            return;
        }
        float weak = 1f - Mth.clamp(e.getHealth() / Math.max(1f, e.getMaxHealth()), 0f, 1f); // how little is left of them
        float strain = 1f - 0.75f * weak;
        float shake = Ease.shake(t * 1.4f, id) * 0.045f * strain;                           // straining at it
        float breath = (Mth.sin(t * 0.21f) + 0.5f * Mth.sin(t * 0.53f + 1f)) * (0.6f + 0.4f * Mth.sin(t * 0.047f)); // ragged
        float arch = e.hurtDuration > 0 ? Mth.clamp((e.hurtTime - partial) / e.hurtDuration, 0f, 1f) : 0f;         // it tears: rigid
        arch = arch * arch * (3f - 2f * arch);
        float lookY = Mth.clamp(m.head.yRot, -0.5f, 0.5f) * 0.4f * strain; // (still some of where they're looking)
        switch (way) {
            case CHEST, CROWN -> {
                // hands on the point, as if to push it back out (slipping off it as they weaken); head bowed over it; legs hanging
                        // (your own heave on it, when you pull: only you know about that one)
                float hold = -1.05f + 0.5f * weak + (e == net.minecraft.client.Minecraft.getInstance().player ? 0.4f * ImpaleScreen.heave(partial) : 0f);
                m.rightArm.xRot = to(w, m.rightArm.xRot, hold + shake + 0.03f * breath - 0.35f * arch);
                m.rightArm.yRot = to(w, m.rightArm.yRot, -0.30f);
                m.rightArm.zRot = to(w, m.rightArm.zRot, 0.08f + 0.25f * arch);
                m.leftArm.xRot = to(w, m.leftArm.xRot, hold - shake + 0.03f * breath - 0.35f * arch);
                m.leftArm.yRot = to(w, m.leftArm.yRot, 0.30f);
                m.leftArm.zRot = to(w, m.leftArm.zRot, -0.08f - 0.25f * arch);
                m.head.xRot = to(w, m.head.xRot, 0.5f + 0.3f * weak + 0.05f * breath - 1.0f * arch);
                m.head.yRot = to(w, m.head.yRot, lookY + 0.1f * weak * Ease.hash(1, id));
                m.head.zRot = to(w, m.head.zRot, 0.18f * weak * Ease.hash(2, id) + 0.5f * shake);
                float sway = Ease.noise(t * 0.035f, id + 5) * 0.09f;
                m.rightLeg.xRot = to(w, m.rightLeg.xRot, 0.12f + sway - 0.2f * arch);
                m.leftLeg.xRot = to(w, m.leftLeg.xRot, -0.08f - Ease.noise(t * 0.035f, id + 6) * 0.09f - 0.15f * arch);
                m.rightLeg.zRot = to(w, m.rightLeg.zRot, 0.04f + 0.08f * arch);
                m.leftLeg.zRot = to(w, m.leftLeg.zRot, -0.04f - 0.08f * arch);
            }
            case STAKE -> {
                // upright on it, held up by it: arms hanging dead, legs either side of it, the head can't drop; it only rolls a little
                m.rightArm.xRot = to(w, m.rightArm.xRot, 0.06f + 0.02f * breath);
                m.rightArm.yRot = to(w, m.rightArm.yRot, 0f);
                m.rightArm.zRot = to(w, m.rightArm.zRot, 0.16f + 0.5f * shake + 0.2f * arch);
                m.leftArm.xRot = to(w, m.leftArm.xRot, 0.04f + 0.02f * breath);
                m.leftArm.yRot = to(w, m.leftArm.yRot, 0f);
                m.leftArm.zRot = to(w, m.leftArm.zRot, -0.16f - 0.5f * shake - 0.2f * arch);
                m.head.xRot = to(w, m.head.xRot, 0.04f - 0.12f * arch);
                m.head.yRot = to(w, m.head.yRot, 0.07f * Ease.noise(t * 0.04f, id + 3));
                m.head.zRot = to(w, m.head.zRot, 0.07f * Ease.noise(t * 0.03f, id + 4));
                m.rightLeg.xRot = to(w, m.rightLeg.xRot, 0.1f);
                m.leftLeg.xRot = to(w, m.leftLeg.xRot, 0.06f);
                m.rightLeg.zRot = to(w, m.rightLeg.zRot, 0.2f + 0.3f * shake);
                m.leftLeg.zRot = to(w, m.leftLeg.zRot, -0.2f - 0.3f * shake);
            }
            case BACK -> {
                // face up over the end of it (the whole of them is turned: see onRenderPlayerPre): arms, head and legs
                // all hanging down toward the ground, swinging a little
                float swing = Ease.noise(t * 0.04f, id + 5) * 0.08f;
                m.rightArm.xRot = to(w, m.rightArm.xRot, 1.35f + shake + swing - 0.5f * arch);
                m.rightArm.yRot = to(w, m.rightArm.yRot, 0f);
                m.rightArm.zRot = to(w, m.rightArm.zRot, 0.25f + 0.3f * arch);
                m.leftArm.xRot = to(w, m.leftArm.xRot, 1.3f - shake - swing - 0.5f * arch);
                m.leftArm.yRot = to(w, m.leftArm.yRot, 0f);
                m.leftArm.zRot = to(w, m.leftArm.zRot, -0.25f - 0.3f * arch);
                m.head.xRot = to(w, m.head.xRot, -0.95f + 0.04f * breath + 0.3f * arch);
                m.head.yRot = to(w, m.head.yRot, lookY);
                m.head.zRot = to(w, m.head.zRot, 0.15f * weak * Ease.hash(2, id));
                m.rightLeg.xRot = to(w, m.rightLeg.xRot, 0.75f + swing - 0.4f * arch);
                m.leftLeg.xRot = to(w, m.leftLeg.xRot, 0.7f - swing - 0.4f * arch);
                m.rightLeg.zRot = to(w, m.rightLeg.zRot, 0.08f);
                m.leftLeg.zRot = to(w, m.leftLeg.zRot, -0.08f);
            }
            case THROAT -> {
                // both hands at their throat, clawing at it; head forced back; legs kicking at nothing, in fits, weaker each time
                float claw = Ease.noise(t * 0.5f, id + 7) * 0.12f * strain;
                m.rightArm.xRot = to(w, m.rightArm.xRot, -2.05f + 0.6f * weak + shake * 2 + claw);
                m.rightArm.yRot = to(w, m.rightArm.yRot, -0.15f);
                m.rightArm.zRot = to(w, m.rightArm.zRot, -0.55f + claw);
                m.leftArm.xRot = to(w, m.leftArm.xRot, -2.05f + 0.6f * weak - shake * 2 - claw);
                m.leftArm.yRot = to(w, m.leftArm.yRot, 0.15f);
                m.leftArm.zRot = to(w, m.leftArm.zRot, 0.55f - claw);
                m.head.xRot = to(w, m.head.xRot, -0.3f - 0.25f * arch + 0.03f * breath);
                m.head.yRot = to(w, m.head.yRot, 0.12f * strain * Ease.noise(t * 0.3f, id + 3));
                m.head.zRot = to(w, m.head.zRot, shake);
                float fit = Ease.smooth(Ease.span(Ease.noise(t * 0.07f, id + 8), -0.25f, 0.35f)) * strain;
                m.rightLeg.xRot = to(w, m.rightLeg.xRot, 0.55f * fit * Ease.noise(t * 0.4f, id + 9) + 0.05f);
                m.leftLeg.xRot = to(w, m.leftLeg.xRot, 0.55f * fit * Ease.noise(t * 0.4f, id + 10) - 0.03f);
                m.rightLeg.zRot = to(w, m.rightLeg.zRot, 0.03f);
                m.leftLeg.zRot = to(w, m.leftLeg.zRot, -0.03f);
            }
        }
        m.hat.copyFrom(m.head);
        if (m instanceof PlayerModel<?> pm) {
            pm.rightSleeve.copyFrom(pm.rightArm);
            pm.leftSleeve.copyFrom(pm.leftArm);
            pm.rightPants.copyFrom(pm.rightLeg);
            pm.leftPants.copyFrom(pm.leftLeg);
        }
    }

    /** Face up over a branch end: the whole of them turned onto their back, about their head (where their eyes are). */
    private static void lieBack(PoseStack ps, float yaw) {
        ps.translate(0f, 1.62f, 0f);
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-yaw));
        ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90f));
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yaw));
        ps.translate(0f, -1.62f, 0f);
    }

    private static boolean turned;

    public static void onRenderPlayerPre(net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre event) {
        turned = false;
        var p = event.getEntity();
        if (!on(p) || way(p) != ImpaleWay.BACK) return;
        event.getPoseStack().pushPose();
        lieBack(event.getPoseStack(), Mth.rotLerp(event.getPartialTick(), p.yBodyRotO, p.yBodyRot));
        turned = true;
    }

    public static void onRenderPlayerPost(net.neoforged.neoforge.client.event.RenderPlayerEvent.Post event) {
        if (!turned) return;
        turned = false;
        event.getPoseStack().popPose();
    }

    /** A player's body as the model's body part has it (in its own space: x to their left, y down, z back; in blocks). */
    private static final SpikeMesh.Body MODEL = new SpikeMesh.Body() {
        private final double[][] places = {{0, -0.3 / 16, 0}, {0, 4.5 / 16, 0}, {0, 9 / 16, 0}, {0, 12.2 / 16, 0}, {0, -8.3 / 16, 0},
                {-1.9 / 16, 15.5 / 16, 0}};

        public double[] at(int place) {
            return places[place];
        }

        public double[] right() {
            return new double[] {-1, 0, 0};
        }

        public double[] up() {
            return new double[] {0, -1, 0};
        }

        public double[] back() {
            return new double[] {0, 0, 1};
        }

        public double scale() {
            return 1;
        }
    };

    /**
     * In your own eyes, on the branch: look down (or up) and there it is, through you; on the low branch or up in the
     * crown, your own two hands on it (the change-view key is shut off while it lasts: see ImpaleScreen).
     */
    public static void onRenderLevel(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() != net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var p = mc.player;
        if (p == null || !on(p) || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != p) return;
        if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
        PlayerModel<AbstractClientPlayer> m = renderer.getModel();
        ImpaleWay way = way(p);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var cam = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.translate(Mth.lerp(partial, p.xo, p.getX()) - cam.x, Mth.lerp(partial, p.yo, p.getY()) - cam.y, Mth.lerp(partial, p.zo, p.getZ()) - cam.z);
        // (square to where you're looking: you can't turn on it, so body and eyes face the same way)
        p.yBodyRot = p.yBodyRotO = p.getYRot();
        if (way == ImpaleWay.BACK) lieBack(ps, p.getYRot());
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180f - p.getViewYRot(partial)));
        ps.scale(-1f, -1f, 1f);
        ps.translate(0f, -1.501f, 0f);
        int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(p.level(), p.blockPosition().above());
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        if (way == ImpaleWay.CHEST || way == ImpaleWay.CROWN) {
            // (out of your eyes: a little forward and down, as your own arm sits in first person)
            ps.translate(0f, 0.22f, -0.42f);
            for (ModelPart part : new ModelPart[] {m.rightArm, m.leftArm, m.rightSleeve, m.leftSleeve}) part.resetPose();
            afterSetupAnim(p, m, partial);
            var skin = buffers.getBuffer(RenderType.entityTranslucent(p.getSkin().texture()));
            m.rightArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.leftArm.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.rightSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
            m.leftSleeve.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        }
        // (out of your eyes a little, so it isn't right up against them: laid back, you look down along yourself;
        // pinned by the neck, it's under your chin)
        if (way == ImpaleWay.BACK || way == ImpaleWay.STAKE) {
            // laid out in front of you (your face is up, your eyes over your chest), or sat on it looking down at your
            // legs either side of it: your own body
            if (way == ImpaleWay.BACK) ps.translate(0f, 0.55f, 0.28f);
            else ps.translate(0f, 0.1f, -0.28f);
            ModelPart[] parts = way == ImpaleWay.BACK ? new ModelPart[] {m.body, m.jacket, m.rightLeg, m.leftLeg, m.rightPants, m.leftPants}
                    : new ModelPart[] {m.rightLeg, m.leftLeg, m.rightPants, m.leftPants};
            for (ModelPart part : parts) part.resetPose();
            afterSetupAnim(p, m, partial);
            var skin = buffers.getBuffer(RenderType.entityTranslucent(p.getSkin().texture()));
            for (ModelPart part : parts) part.render(ps, skin, light, OverlayTexture.NO_OVERLAY);
        }
        if (way == ImpaleWay.THROAT) ps.translate(0f, 0.2f, -0.3f);
        // the branches whole: in through you and out
        m.body.resetPose();
        m.body.translateAndRotate(ps);
        if (way == ImpaleWay.STAKE) {
            // (only up into you: the rest of it goes up through your head, behind your eyes)
            SpikeMesh.draw(buffers.getBuffer(RenderType.entityCutoutNoCull(SpikeMesh.BARK)), ps.last(), new double[] {0, 12.2 / 16 + 0.95, 0},
                    new double[] {0, 12.2 / 16 - 0.35, 0}, 0.095, 0.7f, light);
        } else {
            SpikeMesh.draw(buffers, ps.last(), MODEL, way, left(p), light);
        }
        buffers.endBatch();
        ps.popPose();
    }

    /** The tree's limb each of them is on, once found: the block it's in, and where it ends (out in the world). */
    private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Object[]> LIMBS = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();

    /**
     * The end of the tree's limb {@code p} hangs off (through the chest: they're off the end of the low branch, or of
     * one up in the crown, facing out along it), in their body's own space as {@code ps} has it: its last middle, its
     * point, and (first of the third) how thick. Null if it can't be found, or isn't where it would have to be (then
     * the branch is drawn off their back as it always was).
     */
    @javax.annotation.Nullable
    private static double[][] limb(AbstractClientPlayer p, PoseStack ps) {
        var out = net.minecraft.core.Direction.fromYRot(p.yBodyRot);
        var block = net.minecraft.core.BlockPos.containing(p.getX() - out.getStepX() * 0.55, p.getY() + 1.3, p.getZ() - out.getStepZ() * 0.55);
        Object[] known = LIMBS.get(p.getId());
        if (known == null || !block.equals(known[0]) || known[1] == null && p.tickCount % 20 == 0) {
            known = new Object[] {block, SpindlyMesh.limbEnd(p.level(), block)};
            LIMBS.put(p.getId(), known);
        }
        if (!(known[1] instanceof net.minecraft.world.phys.Vec3[] end)) return null;
        // out in the world (from the eye that's looking) into their body's space
        var cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        org.joml.Matrix4f back = new org.joml.Matrix4f(ps.last().pose()).invert();
        double[][] got = new double[3][];
        for (int i = 0; i < 2; i++) {
            org.joml.Vector3f v = back.transformPosition(new org.joml.Vector3f((float) (end[i].x - cam.x), (float) (end[i].y - cam.y), (float) (end[i].z - cam.z)));
            got[i] = new double[] {v.x, v.y, v.z};
        }
        // (somewhere behind their back, where a branch they're on would be: not this, in the inventory's picture of you, say)
        double[] breast = MODEL.at(ImpaleWay.BREAST);
        double dx = got[0][0] - breast[0], dy = got[0][1] - breast[1], dz = got[0][2] - (breast[2] + 0.55);
        if (dx * dx + dy * dy + dz * dz > 0.45 * 0.45) return null;
        got[2] = new double[] {end[2].x * 1.06 / 0.9375, 0, 0};
        return got;
    }

    /** Mod bus: every player gets the layer. */
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new Point(renderer));
        }
    }

    /** The branch through them: the pale wood behind, and out of the front of the chest, its point, dark with blood. */
    /** The branches through them (see ImpaleWay), on their body. */
    private static final class Point extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Point(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (!on(p) || p.isInvisible()) return;
            ps.pushPose();
            getParentModel().body.translateAndRotate(ps);
            ImpaleWay way = way(p);
            double[][] end = way == ImpaleWay.CHEST || way == ImpaleWay.CROWN ? limb(p, ps) : null;
            if (end == null) {
                SpikeMesh.draw(buffers, ps.last(), MODEL, way, left(p), light);
            } else {
                // the one through their chest is the end of the tree's own limb: drawn on from where the tree leaves off
                var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(SpikeMesh.BARK));
                var spikes = way.spikes(left(p));
                ImpaleWay.Spike chest = spikes.get(0);
                double[] breast = MODEL.at(ImpaleWay.BREAST);
                SpikeMesh.drawFrom(vc, ps.last(), end[0], end[1], new double[] {breast[0], breast[1], breast[2] + 0.15}, SpikeMesh.pointOf(MODEL, chest),
                        end[2][0], chest.r(), light);
                for (ImpaleWay.Spike s : spikes.subList(1, spikes.size())) {
                    SpikeMesh.draw(vc, ps.last(), SpikeMesh.baseOf(MODEL, s), SpikeMesh.pointOf(MODEL, s), s.r(), s.blood(), light);
                }
            }
            ps.popPose();
        }
    }
}
