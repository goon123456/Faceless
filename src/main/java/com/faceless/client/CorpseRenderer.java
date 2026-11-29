package com.faceless.client;

import com.faceless.entity.CorpseEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Bodies. A person (a player, or one of the skins) is a player model in a limp pose; anything else is
 * drawn as itself (its own model, colours and armour), fallen over. They tip over as they fall, darken
 * as they rot, and go pale once drained. Hanging ones hang from a rope or a hook; impaled ones are
 * draped over the branch through them.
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

    /** 0 standing (the moment it died) to 1 down: a quick, accelerating fall. */
    private static float fall(CorpseEntity body, float partial) {
        if (body.lie().anchored() || body.died() == 0) return 1f;
        float t = (body.level().getGameTime() - body.died() + partial) / 9f;
        t = Mth.clamp(t, 0f, 1f);
        return t * t;
    }

    /** Darker and greener as it rots; pale once drained. */
    private static int tint(CorpseEntity body) {
        if (body.drained()) return FastColor.ARGB32.color(255, 214, 214, 222);
        if (body.stage() == CorpseEntity.ROTTING) return FastColor.ARGB32.color(255, 150, 162, 128);
        return -1;
    }

    @Override
    public void render(CorpseEntity body, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        int tint = tint(body);
        if (body.person()) person(body, partial, ps, buffers, light, tint);
        else creature(body, partial, ps, tint == -1 ? buffers : new Tinted(buffers, tint), light);
    }

    // ================================================================ people

    private void person(CorpseEntity body, float partial, PoseStack ps, MultiBufferSource buffers, int light, int tint) {
        CompoundTag looks = body.looks();
        BodySkins.Skin skin = BodySkins.of(looks);
        PlayerModel<LivingEntity> model = skin.slim() ? slim : wide;
        RandomSource r = RandomSource.create(body.getUUID().getLeastSignificantBits());
        float fall = fall(body, partial);
        CorpseEntity.Lie lie = body.lie();
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180f - body.getYRot()));
        float sway = Mth.sin((body.tickCount + partial) * 0.04f + r.nextFloat() * 6f);
        switch (lie) {
            case BACK -> {
                ps.translate(0, 0.2f * fall, 0);
                ps.mulPose(Axis.XP.rotationDegrees(90f * fall));
            }
            case FACE -> {
                ps.translate(0, 0.2f * fall, 0);
                ps.mulPose(Axis.XP.rotationDegrees(-90f * fall));
            }
            case SIDE -> {
                ps.translate(0, 0.3f * fall, 0);
                ps.mulPose(Axis.ZP.rotationDegrees(90f * fall));
            }
            case HANGING, HOOKED -> ps.mulPose(Axis.ZP.rotationDegrees(sway * 2.5f));
            case IMPALED -> {
                // draped over the branch: face down, folded at the waist (the branch is where the hips are)
                ps.translate(0, DevTune.get("impY", 0.0f), DevTune.get("impZ", 0.0f));
                ps.mulPose(Axis.XP.rotationDegrees(DevTune.get("impPitch", -90f)));
                ps.translate(0, DevTune.get("impShift", -0.75f), 0);
            }
        }
        ps.scale(-1f, -1f, 1f);
        ps.translate(0f, -1.501f, 0f);
        pose(model, lie, r, sway);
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
        if (lie == CorpseEntity.Lie.HANGING || lie == CorpseEntity.Lie.HOOKED) rope(body, ps, buffers, light);
    }

    /** Limp: arms and legs where they fell, the head lolling. Hanging: everything hangs. */
    private static void pose(PlayerModel<LivingEntity> m, CorpseEntity.Lie lie, RandomSource r, float sway) {
        for (var part : new net.minecraft.client.model.geom.ModelPart[] {m.head, m.hat, m.body, m.jacket, m.rightArm, m.leftArm,
                m.rightSleeve, m.leftSleeve, m.rightLeg, m.leftLeg, m.rightPants, m.leftPants}) {
            part.resetPose();
        }
        m.young = false;
        m.crouching = false;
        m.riding = false;
        switch (lie) {
            case HANGING, HOOKED -> {
                m.head.xRot = 0.55f + r.nextFloat() * 0.3f;
                m.head.zRot = (r.nextFloat() - 0.5f) * 0.5f;
                m.rightArm.zRot = 0.05f + sway * 0.03f;
                m.leftArm.zRot = -0.05f + sway * 0.03f;
                m.rightArm.xRot = 0.08f;
                m.leftArm.xRot = 0.08f;
                m.rightLeg.xRot = 0.05f;
                m.leftLeg.xRot = -0.03f;
            }
            case IMPALED -> {
                // the head and arms hang down in front, the legs hang down behind
                m.head.xRot = DevTune.get("impHead", 1.0f);
                m.rightArm.xRot = DevTune.get("impArms", -1.45f);
                m.leftArm.xRot = DevTune.get("impArms", -1.45f) + 0.15f;
                m.rightArm.zRot = 0.15f;
                m.leftArm.zRot = -0.15f;
                m.rightLeg.xRot = DevTune.get("impLegs", 1.45f);
                m.leftLeg.xRot = DevTune.get("impLegs", 1.45f) - 0.12f;
            }
            default -> {
                m.head.yRot = (r.nextFloat() - 0.5f) * 1.2f;
                m.head.zRot = (r.nextFloat() - 0.5f) * 0.3f;
                m.rightArm.zRot = 0.25f + r.nextFloat() * 0.6f;
                m.leftArm.zRot = -(0.25f + r.nextFloat() * 0.6f);
                m.rightArm.xRot = (r.nextFloat() - 0.5f) * 0.6f;
                m.leftArm.xRot = (r.nextFloat() - 0.5f) * 0.6f;
                m.rightLeg.zRot = 0.06f + r.nextFloat() * 0.12f;
                m.leftLeg.zRot = -(0.06f + r.nextFloat() * 0.12f);
            }
        }
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    /** The rope (or chain) from whatever they hang from down to them. */
    private static void rope(CorpseEntity body, PoseStack ps, MultiBufferSource buffers, int light) {
        var anchor = body.anchor();
        if (anchor == null) return;
        float top = body.lie() == CorpseEntity.Lie.HOOKED ? (float) (anchor.getY() + 0.4 - body.getY()) : (float) (anchor.getY() + 0.9 - body.getY());
        float from = body.lie() == CorpseEntity.Lie.HOOKED ? 1.75f : 1.55f;
        if (top <= from) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.leash());
        var m = ps.last().pose();
        float w = 0.025f;
        int col = body.lie() == CorpseEntity.Lie.HOOKED ? 0xFF4A4A4E : 0xFF6B5634;
        int rr = (col >> 16) & 255, gg = (col >> 8) & 255, bb = col & 255;
        for (float[] side : new float[][] {{w, 0}, {0, w}}) {
            vc.addVertex(m, -side[0], from, -side[1]).setColor(rr, gg, bb, 255).setLight(light);
            vc.addVertex(m, side[0], from, side[1]).setColor(rr, gg, bb, 255).setLight(light);
            vc.addVertex(m, side[0], top, side[1]).setColor(rr, gg, bb, 255).setLight(light);
            vc.addVertex(m, -side[0], top, -side[1]).setColor(rr, gg, bb, 255).setLight(light);
        }
    }

    // ================================================================ everything else

    private void creature(CorpseEntity body, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        LivingEntity puppet = puppets.computeIfAbsent(body, CorpseRenderer::makePuppet).orElse(null);
        if (puppet == null) return;
        float fall = fall(body, partial);
        float yaw = body.getYRot();
        puppet.setYRot(yaw);
        puppet.yRotO = yaw;
        puppet.yBodyRot = yaw;
        puppet.yBodyRotO = yaw;
        puppet.yHeadRot = yaw;
        puppet.yHeadRotO = yaw;
        puppet.setXRot(0f);
        puppet.hurtTime = 0;
        puppet.deathTime = 0;
        puppet.setPos(body.getX(), body.getY(), body.getZ());
        ps.pushPose();
        // fall over in its own frame: turned to face its way, flipped, turned back (its renderer turns it again)
        ps.mulPose(Axis.YP.rotationDegrees(180f - yaw));
        switch (body.lie()) {
            case BACK -> {
                ps.translate(0, 0.2f * fall, 0);
                ps.mulPose(Axis.XP.rotationDegrees(90f * fall));
            }
            case FACE -> {
                ps.translate(0, 0.2f * fall, 0);
                ps.mulPose(Axis.XP.rotationDegrees(-90f * fall));
            }
            case HANGING, HOOKED, IMPALED -> {
                // upside down, hanging by the feet, swaying
                float sway = Mth.sin((body.tickCount + partial) * 0.04f);
                ps.mulPose(Axis.ZP.rotationDegrees(sway * 2.5f));
                ps.translate(0, puppet.getBbHeight() + 0.2f, 0);
                ps.mulPose(Axis.ZP.rotationDegrees(180f));
            }
            default -> {
                ps.translate(0, puppet.getBbWidth() * 0.5f * fall, 0);
                ps.mulPose(Axis.ZP.rotationDegrees(90f * fall));
            }
        }
        ps.mulPose(Axis.YP.rotationDegrees(-(180f - yaw)));
        EntityRenderDispatcher d = Minecraft.getInstance().getEntityRenderDispatcher();
        boolean shadows = Minecraft.getInstance().options.entityShadows().get();
        d.setRenderShadow(false);
        try {
            d.render(puppet, 0, 0, 0, yaw, 0f, ps, buffers, light);
        } catch (RuntimeException ignored) {
            // something about this creature can't be drawn like this; leave it
        } finally {
            d.setRenderShadow(shadows);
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
