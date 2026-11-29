package com.faceless.client;

import com.faceless.entity.CorpseEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.faceless.death.Ragdoll;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/**
 * Bodies, drawn the way their ragdoll lies (see death/Ragdoll: the server works out how each body falls and
 * every player is sent the same). A person (a player, or one of the skins) is a player model; anything else is
 * drawn as itself, by its own renderer (its own model, colours, armour and what it held), its limbs laid the way
 * they fell (see RagdollPose). They darken as they rot and go pale once drained. Hanging ones hang from a rope
 * (or a chain, on a hook), turning slowly; impaled ones are folded over the branch through them.
 */
public class CorpseRenderer extends EntityRenderer<CorpseEntity> {
    private final PlayerModel<LivingEntity> wide, slim;
    private final Map<CorpseEntity, Optional<LivingEntity>> puppets = new WeakHashMap<>();
    private ItemStack mask = ItemStack.EMPTY;

    public CorpseRenderer(EntityRendererProvider.Context context) {
        super(context);
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        shadowRadius = 0.45f;
    }

    @Override
    public ResourceLocation getTextureLocation(CorpseEntity body) {
        return DefaultPlayerSkin.getDefaultTexture();
    }

    @Override
    protected boolean shouldShowName(CorpseEntity body) {
        return false;
    }

    @Override
    public boolean shouldRender(CorpseEntity body, net.minecraft.client.renderer.culling.Frustum frustum, double camX, double camY, double camZ) {
        if (body.carried()) {
            // wherever whoever carries it is
            Entity by = body.carrier();
            return by != null && by.shouldRender(camX, camY, camZ) && frustum.isVisible(by.getBoundingBoxForCulling().inflate(1.6));
        }
        // (arms and legs, and the rope, reach past its hitbox)
        return body.shouldRender(camX, camY, camZ) && frustum.isVisible(body.getBoundingBoxForCulling().inflate(1.6));
    }

    /** Darker and greener as it rots; pale once drained. */
    private static int tint(CorpseEntity body) {
        if (body.drained()) return FastColor.ARGB32.color(255, 214, 214, 222);
        if (body.stage() == CorpseEntity.ROTTING) return FastColor.ARGB32.color(255, 150, 162, 128);
        return -1;
    }

    @Override
    public void render(CorpseEntity body, float entityYaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        CompoundTag info = body.poseInfo();
        Ragdoll.Shape shape = Ragdoll.Shape.values()[Mth.clamp(info.getByte("shape"), 0, Ragdoll.Shape.values().length - 1)];
        double[][] p;
        List<double[]> holds;
        if (body.carried()) {
            if (!(body.carrier() instanceof LivingEntity by)) return;
            Minecraft mc = Minecraft.getInstance();
            if (by == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) return; // (on your own shoulder: out of sight)
            p = carried(body, by, shape, info, partial);
            light = mc.getEntityRenderDispatcher().getPackedLightCoords(by, partial);
            holds = List.of();
        } else {
            p = body.pose(partial);
            if (p == null) return;
            holds = Ragdoll.holds(info);
        }
        if (p[0].length != (shape == Ragdoll.Shape.BOX ? 8 : 9)) return;
        // the points are in the world: make them relative to where the body's being drawn
        double ex = Mth.lerp(partial, body.xOld, body.getX()), ey = Mth.lerp(partial, body.yOld, body.getY()), ez = Mth.lerp(partial, body.zOld, body.getZ());
        for (int i = 0; i < p[0].length; i++) {
            p[0][i] -= ex;
            p[1][i] -= ey;
            p[2][i] -= ez;
        }
        if (!holds.isEmpty() && body.lie() != CorpseEntity.Lie.IMPALED) {
            sway(p, holds.get(0)[1] - ex, holds.get(0)[2] - ey, holds.get(0)[3] - ez, body, partial);
        }
        double scale = info.getDouble("scale");
        Ragdoll.Frame f = Ragdoll.frame(shape, p);
        int tint = tint(body);
        if (body.person()) person(body, shape, scale, p, f, ps, buffers, light, tint);
        else creature(body, shape, scale, info, p, f, partial, ps, tint == -1 ? buffers : new Tinted(buffers, tint), light);
        ropes(body, holds, p, ex, ey, ez, ps, buffers, light);
    }

    /** Over the shoulder of {@code by}: where its points are this frame (in the world), swinging as they walk. */
    private static double[][] carried(CorpseEntity body, LivingEntity by, Ragdoll.Shape shape, CompoundTag info, float partial) {
        double x = Mth.lerp(partial, by.xo, by.getX()), y = Mth.lerp(partial, by.yo, by.getY()), z = Mth.lerp(partial, by.zo, by.getZ());
        float yaw = Mth.rotLerp(partial, by.yBodyRotO, by.yBodyRot);
        double step = by.walkAnimation.position(partial) * 0.6662, stride = Math.min(1.0, by.walkAnimation.speed(partial));
        double[] size = shape == Ragdoll.Shape.BOX ? new double[] {info.getFloat("w"), info.getFloat("h")} : body.size();
        return com.faceless.death.Carrying.drape(shape, info.getDouble("scale"), size[0], size[1], x, y, z, yaw, step, stride, by.isCrouching(), false);
    }

    /** A hanging body turns a little on its rope, slowly, the same for everyone watching. */
    private static void sway(double[][] p, double ax, double ay, double az, CorpseEntity body, float partial) {
        long seed = body.getUUID().getLeastSignificantBits();
        double t = body.level().getGameTime() + partial;
        double phase = (seed & 1023) / 1023.0 * Math.PI * 2;
        double angle = 0.045 * Math.sin(t * 0.045 + phase) + 0.015 * Math.sin(t * 0.11 + phase * 3);
        double axis = ((seed >> 10) & 1023) / 1023.0 * Math.PI * 2;
        double kx = Math.cos(axis), kz = Math.sin(axis);
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int i = 0; i < p[0].length; i++) {
            // turned about a level line through the rope's top (Rodrigues' formula)
            double vx = p[0][i] - ax, vy = p[1][i] - ay, vz = p[2][i] - az;
            double cx = -kz * vy, cy = kz * vx - kx * vz, cz = kx * vy;
            double dot = kx * vx + kz * vz;
            p[0][i] = ax + vx * c + cx * s + kx * dot * (1 - c);
            p[1][i] = ay + vy * c + cy * s;
            p[2][i] = az + vz * c + cz * s + kz * dot * (1 - c);
        }
    }

    private static Quaternionf rotation(Ragdoll.Frame f) {
        double[] r = f.right(), u = f.up(), b = f.back();
        return new Quaternionf().setFromNormalized(new Matrix3f((float) r[0], (float) r[1], (float) r[2], (float) u[0], (float) u[1], (float) u[2],
                (float) b[0], (float) b[1], (float) b[2]));
    }

    // ================================================================ people

    private void person(CorpseEntity body, Ragdoll.Shape shape, double scale, double[][] p, Ragdoll.Frame f, PoseStack ps, MultiBufferSource buffers,
                        int light, int tint) {
        CompoundTag looks = body.looks();
        BodySkins.Skin skin = BodySkins.of(looks);
        PlayerModel<LivingEntity> model = skin.slim() ? slim : wide;
        model.young = false;
        model.crouching = false;
        model.riding = false;
        RagdollPose.apply(model, RagdollPose.limbs(shape, scale, p, f));
        ps.pushPose();
        ps.translate(f.ox(), f.oy(), f.oz());
        ps.mulPose(rotation(f));
        float s = (float) (scale * 16);
        ps.scale(-s, -s, s);
        ps.translate(0f, (float) (-shape.hipY / 16), 0f); // its hips where the ragdoll's are
        int overlay = OverlayTexture.NO_OVERLAY;
        model.renderToBuffer(ps, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, overlay, tint);
        if (looks.getBoolean("masked")) {
            if (mask.isEmpty()) mask = new ItemStack(com.faceless.registry.ModItems.MASK.get());
            ps.pushPose();
            model.head.translateAndRotate(ps);
            CustomHeadLayer.translateToHead(ps, false);
            Minecraft.getInstance().getItemRenderer().renderStatic(mask, ItemDisplayContext.HEAD, light, overlay, ps, buffers, body.level(), 0);
            ps.popPose();
        }
        ps.popPose();
    }

    /** The rope (or chain) from whatever holds them up, down to them. */
    private static void ropes(CorpseEntity body, List<double[]> holds, double[][] p, double ex, double ey, double ez, PoseStack ps,
                              MultiBufferSource buffers, int light) {
        if (holds.isEmpty() || body.lie() == CorpseEntity.Lie.IMPALED) return;
        boolean chain = body.lie() == CorpseEntity.Lie.HOOKED;
        double[] top = holds.get(0);
        double sx = 0, sy = 0, sz = 0;
        int k = 0;
        for (double[] h : holds) {
            if (h[1] != top[1] || h[2] != top[2] || h[3] != top[3]) continue;
            int i = (int) h[0];
            if (i < 0 || i >= p[0].length) continue;
            sx += p[0][i]; sy += p[1][i]; sz += p[2][i];
            k++;
        }
        if (k == 0) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        strip(vc, ps.last(), top[1] - ex, top[2] - ey, top[3] - ez, sx / k, sy / k, sz / k, chain ? 0.035f : 0.028f,
                chain ? 0xFF4A4A4E : 0xFF6B5634, light);
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /** A thin line of rope from a to b: two narrow strips, crossed. */
    private static void strip(VertexConsumer vc, PoseStack.Pose pose, double ax, double ay, double az, double bx, double by, double bz, float w,
                              int argb, int light) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-4) return;
        dx /= l; dy /= l; dz /= l;
        // two directions across the rope
        double e1x = dz, e1y = 0, e1z = -dx;
        double e1l = Math.sqrt(e1x * e1x + e1z * e1z);
        if (e1l < 1e-4) { e1x = 1; e1z = 0; e1l = 1; }
        e1x /= e1l; e1z /= e1l;
        double e2x = dy * e1z - dz * e1y, e2y = dz * e1x - dx * e1z, e2z = dx * e1y - dy * e1x;
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        for (int side = 0; side < 2; side++) {
            double ox = (side == 0 ? e1x : e2x) * w, oy = (side == 0 ? e1y : e2y) * w, oz = (side == 0 ? e1z : e2z) * w;
            float nx = (float) (side == 0 ? e2x : e1x), ny = (float) (side == 0 ? e2y : e1y), nz = (float) (side == 0 ? e2z : e1z);
            vert(vc, pose, ax - ox, ay - oy, az - oz, r, g, b, 0, 0, light, nx, ny, nz);
            vert(vc, pose, ax + ox, ay + oy, az + oz, r, g, b, 1, 0, light, nx, ny, nz);
            vert(vc, pose, bx + ox, by + oy, bz + oz, r, g, b, 1, 1, light, nx, ny, nz);
            vert(vc, pose, bx - ox, by - oy, bz - oz, r, g, b, 0, 1, light, nx, ny, nz);
        }
    }

    private static void vert(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, int r, int g, int b, float u, float v, int light,
                             float nx, float ny, float nz) {
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, nx, ny, nz);
    }

    // ================================================================ everything else

    private void creature(CorpseEntity body, Ragdoll.Shape shape, double scale, CompoundTag info, double[][] p, Ragdoll.Frame f, float partial,
                          PoseStack ps, MultiBufferSource buffers, int light) {
        LivingEntity puppet = puppets.computeIfAbsent(body, CorpseRenderer::makePuppet).orElse(null);
        if (puppet == null) return;
        // drawn standing up, facing north (no turn of its own): the ragdoll's frame turns it
        puppet.setYRot(180f);
        puppet.yRotO = 180f;
        puppet.yBodyRot = 180f;
        puppet.yBodyRotO = 180f;
        puppet.yHeadRot = 180f;
        puppet.yHeadRotO = 180f;
        puppet.setXRot(0f);
        puppet.xRotO = 0f;
        puppet.hurtTime = 0;
        puppet.deathTime = 0;
        puppet.setPos(body.getX(), body.getY(), body.getZ());
        EntityRenderer<? super LivingEntity> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(puppet);
        ps.pushPose();
        ps.translate(f.ox(), f.oy(), f.oz());
        ps.mulPose(rotation(f));
        RagdollPose.Limbs limbs = null;
        if (shape.person()) {
            ps.translate(0, -shape.hipY * scale, 0); // its hips where the ragdoll's are
            limbs = RagdollPose.limbs(shape, scale, p, f);
        } else {
            ps.translate(0, -info.getFloat("h") / 2f, 0); // its middle where the box's is
        }
        RagdollPose.drawing(puppet, limbs);
        try {
            renderer.render(puppet, 180f, partial, ps, buffers, light);
        } catch (RuntimeException ignored) {
            // something about this creature can't be drawn like this; leave it
        } finally {
            RagdollPose.drawing(null, null);
        }
        ps.popPose();
    }

    /** A stand-in for what died, made from how it looked (never in the world, only drawn). */
    private static Optional<LivingEntity> makePuppet(CorpseEntity body) {
        try {
            EntityType<?> type = EntityType.byString(body.kind()).orElse(null);
            if (type == null) return Optional.empty();
            Entity e = type.create(body.level());
            if (!(e instanceof LivingEntity living)) return Optional.empty();
            CompoundTag data = body.looks().getCompound("data").copy();
            try {
                living.load(data);
            } catch (RuntimeException ignored) {
                // whatever it could read
            }
            living.setSilent(true);
            living.setNoGravity(true);
            living.walkAnimation.setSpeed(0f);
            return Optional.of(living);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    // ================================================================ tinting a creature's own drawing

    /** Every buffer, with its colours multiplied by {@code tint}. */
    private record Tinted(MultiBufferSource inner, int tint) implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return new TintedConsumer(inner.getBuffer(type), tint);
        }
    }

    private record TintedConsumer(VertexConsumer inner, int tint) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            inner.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            inner.setColor(r * FastColor.ARGB32.red(tint) / 255, g * FastColor.ARGB32.green(tint) / 255,
                    b * FastColor.ARGB32.blue(tint) / 255, a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            inner.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            inner.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            inner.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            inner.setNormal(x, y, z);
            return this;
        }
    }
}
