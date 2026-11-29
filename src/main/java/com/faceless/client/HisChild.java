package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The child he holds by the hand: a small someone in a skin (the mod's kid, or anyone's, shrunk to a child), or a
 * baby villager. Drawn at his left side, walking when he walks, looking at you when he does; its hand up in his.
 * Nothing of it is in the world: it's only ever drawn beside him, so when he's gone, so is it.
 */
final class HisChild {
    /** Where the child stands, in his model's pixels (his left is +x, the ground is y 24, his front -z). */
    static final float SIDE = 15f, AHEAD = -1f;
    /** How much bigger than a baby (the game's half-size) the child is drawn. */
    private static final float SIZE = 1.22f;

    private final PlayerModel<LivingEntity> wide, slim;
    private final Map<FacelessEntity, Villager> villagers = new WeakHashMap<>();

    HisChild(EntityRendererProvider.Context context) {
        wide = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    static boolean isVillager(CompoundTag looks) {
        return "minecraft:villager".equals(looks.getString("kind"));
    }

    /**
     * Where the child's hand is (the one in his), relative to his feet, this frame: where his hand has to go. The
     * child's arm is posed as it will be drawn ({@link #draw}).
     */
    Vec3 hand(FacelessEntity him, CompoundTag looks, float bodyYaw, float partial) {
        Vec3 feet = FacelessRenderer.toWorld(bodyYaw, SIDE, 24f, AHEAD);
        if (isVillager(looks)) {
            // a baby villager's arms are folded in front of it: he holds it by the wrist, on his side
            Vec3 front = Vec3.directionFromRotation(0, bodyYaw);
            Vec3 toHim = Vec3.directionFromRotation(0, bodyYaw + 90f);
            return feet.add(0, 0.5, 0).add(front.scale(0.16)).add(toHim.scale(0.13));
        }
        PlayerModel<LivingEntity> model = model(looks);
        pose(model, him, partial, 0f);
        PoseStack ps = new PoseStack();
        transform(ps, feet, bodyYaw);
        // (a child's body is drawn at half size, lowered: see AgeableListModel)
        ps.scale(0.5f, 0.5f, 0.5f);
        ps.translate(0f, 24f / 16f, 0f);
        model.rightArm.translateAndRotate(ps);
        Vector3f p = ps.last().pose().transformPosition(new Vector3f(looks.getBoolean("slim") ? -0.5f / 16f : -1f / 16f, 10f / 16f, 0f));
        return new Vec3(p.x, p.y, p.z);
    }

    /** Draws the child beside him ({@code ps} at his feet). */
    void draw(FacelessEntity him, CompoundTag looks, float bodyYaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        Vec3 feet = FacelessRenderer.toWorld(bodyYaw, SIDE, 24f, AHEAD);
        float look = lookYaw(him, bodyYaw, feet, partial);
        if (isVillager(looks)) {
            Villager v = villager(him, looks);
            if (v == null) return;
            // walking with him (each of his ticks, once)
            if (v.tickCount != him.tickCount) {
                v.tickCount = him.tickCount;
                double dx = him.getX() - him.xo, dz = him.getZ() - him.zo;
                v.walkAnimation.update((float) Math.min(1.0, Math.sqrt(dx * dx + dz * dz) * 7.0), 0.4f);
            }
            v.setYRot(bodyYaw);
            v.yRotO = bodyYaw;
            v.yBodyRot = bodyYaw;
            v.yBodyRotO = bodyYaw;
            v.yHeadRot = bodyYaw + look;
            v.yHeadRotO = v.yHeadRot;
            v.setXRot(8f);
            v.xRotO = 8f;
            v.setPos(him.getX() + feet.x, him.getY() + feet.y, him.getZ() + feet.z);
            ps.pushPose();
            ps.translate(feet.x, feet.y, feet.z);
            try {
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(v).render(v, bodyYaw, partial, ps, buffers, light);
            } catch (RuntimeException ignored) {
                // (a villager that can't be drawn like this: no child, then)
            }
            ps.popPose();
            return;
        }
        PlayerModel<LivingEntity> model = model(looks);
        pose(model, him, partial, look);
        BodySkins.Skin skin = BodySkins.of(looks);
        ps.pushPose();
        transform(ps, feet, bodyYaw);
        model.renderToBuffer(ps, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    private PlayerModel<LivingEntity> model(CompoundTag looks) {
        PlayerModel<LivingEntity> m = looks.getBoolean("slim") ? slim : wide;
        m.young = true;
        m.crouching = false;
        m.riding = false;
        m.setAllVisible(true);
        return m;
    }

    /** Placed and turned the way the game draws a player, a child's size, standing at {@code feet}. */
    private static void transform(PoseStack ps, Vec3 feet, float bodyYaw) {
        ps.translate(feet.x, feet.y, feet.z);
        ps.mulPose(Axis.YP.rotationDegrees(180f - bodyYaw));
        float s = 0.9375f * SIZE;
        ps.scale(-s, -s, s);
        ps.translate(0f, -1.501f, 0f);
    }

    /**
     * The child: walking when he walks (quicker, shorter steps), its right arm out to its side holding his hand, the other swinging; its
     * head turned the way he looks (at you).
     */
    private static void pose(PlayerModel<LivingEntity> m, FacelessEntity him, float partial, float lookYaw) {
        float walk = him.walkAnimation.position(partial) * 2.4f, amount = Math.min(1f, him.walkAnimation.speed(partial) * 1.6f);
        float swing = Mth.cos(walk * 0.6662f);
        m.head.resetPose();
        m.body.resetPose();
        m.rightArm.resetPose();
        m.leftArm.resetPose();
        m.rightLeg.resetPose();
        m.leftLeg.resetPose();
        m.head.yRot = lookYaw * Mth.DEG_TO_RAD;
        m.head.xRot = 0.08f;
        m.rightArm.xRot = -0.35f;               // out to the side, toward him (his hands hang that low),
        m.rightArm.zRot = 1.45f;                // up to about the child's shoulder: holding his hand
        m.leftArm.xRot = -swing * 0.7f * amount;
        m.leftArm.zRot = -0.06f;
        m.rightLeg.xRot = swing * 1.1f * amount;
        m.leftLeg.xRot = -swing * 1.1f * amount;
        m.hat.copyFrom(m.head);
        m.jacket.copyFrom(m.body);
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
    }

    /** Which way the child looks, relative to its body: wherever he does (at you, or back over his shoulder at you). */
    private static float lookYaw(FacelessEntity him, float bodyYaw, Vec3 feet, float partial) {
        float head = Mth.rotLerp(partial, him.yHeadRotO, him.yHeadRot);
        return Mth.clamp(Mth.wrapDegrees(head - bodyYaw), -70f, 70f);
    }

    @Nullable
    private Villager villager(FacelessEntity him, CompoundTag looks) {
        Villager v = villagers.get(him);
        if (v != null) return v;
        v = EntityType.VILLAGER.create(him.level());
        if (v == null) return null;
        try {
            v.load(looks.getCompound("data"));
        } catch (RuntimeException ignored) {
            // whatever it could read
        }
        v.setAge(-24000);
        v.setSilent(true);
        v.setNoGravity(true);
        villagers.put(him, v);
        return v;
    }
}
