package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Putting the mask on, as everyone else sees it: it comes up out of your hand and settles onto your face,
 * exactly where it sits when it's worn, both hands holding its sides the whole way.
 *
 * While it's being put on, the hand itself draws nothing (models/item/mask_lifting.json, chosen by the
 * "putting_on" item property); {@link Layer} draws the mask on its way instead, and {@link MaskPose}
 * points the arms at its sides.
 */
public final class MaskLift {
    private MaskLift() {}

    /** Mod bus, client setup. */
    public static void registerProperty() {
        ItemProperties.register(ModItems.MASK.get(), Faceless.id("putting_on"),
                (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1f : 0f);
    }

    /** Mod bus: every player gets the layer. */
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new Layer(renderer));
        }
    }

    private static BakedModel model(ItemStack stack, LivingEntity entity) {
        // no entity: the plain model (not the empty "putting on" one)
        return Minecraft.getInstance().getItemRenderer().getModel(stack, entity.level(), null, 0);
    }

    private static HumanoidArm holdingArm(LivingEntity entity) {
        return entity.getUsedItemHand() == InteractionHand.MAIN_HAND ? entity.getMainArm() : entity.getMainArm().getOpposite();
    }

    /**
     * The whole placement of the mask (to draw with no display transform of its own), relative to the
     * model: from where the hand held it to where it's worn, coming up in front of the chest.
     */
    static Matrix4f matrix(HumanoidModel<?> model, LivingEntity entity, BakedModel baked, float p) {
        boolean crouch = model.crouching;
        boolean left = holdingArm(entity) == HumanoidArm.LEFT;

        // in the hand, the arm a little forward: as it was a moment ago, just held (ItemInHandLayer)
        PoseStack hand = new PoseStack();
        hand.translate((left ? 5f : -5f) / 16f, (crouch ? 5.2f : 2f) / 16f, 0f);
        hand.mulPose(Axis.XP.rotation(-Mth.PI / 10f + (crouch ? 0.4f : 0f)));
        hand.mulPose(Axis.XP.rotationDegrees(-90f));
        hand.mulPose(Axis.YP.rotationDegrees(180f));
        hand.translate((left ? -1f : 1f) / 16f, 0.125f, -0.625f);
        ClientHooks.handleCameraTransforms(hand, baked,
                left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left);

        // on the face, exactly as it's worn (CustomHeadLayer)
        PoseStack face = new PoseStack();
        face.translate(0f, (crouch ? 4.2f : 0f) / 16f, 0f);
        face.mulPose(new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot));
        CustomHeadLayer.translateToHead(face, false);
        ClientHooks.handleCameraTransforms(face, baked, ItemDisplayContext.HEAD, false);

        float w = MaskPose.ease((p - 0.08f) / 0.78f);
        Matrix4f a = hand.last().pose(), b = face.last().pose();
        float arc = Mth.sin(w * Mth.PI);
        Vector3f at = a.getTranslation(new Vector3f()).lerp(b.getTranslation(new Vector3f()), w)
                .add(0f, -1f / 16f * arc, -3.5f / 16f * arc);
        Quaternionf turn = a.getNormalizedRotation(new Quaternionf()).slerp(b.getNormalizedRotation(new Quaternionf()), w);
        Vector3f size = a.getScale(new Vector3f()).lerp(b.getScale(new Vector3f()), w);
        return new Matrix4f().translationRotateScale(at, turn, size);
    }

    /** One arm, reaching for its side of the mask (at the temple). Called while the model is being posed. */
    static void poseArm(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm, float p) {
        ItemStack stack = entity.getUseItem();
        if (p <= 0f || stack.isEmpty()) return;
        boolean right = arm == HumanoidArm.RIGHT;
        ModelPart part = right ? model.rightArm : model.leftArm;
        // where it would be without us: the holding arm a little forward, the other just swinging
        float baseX = arm == holdingArm(entity) ? part.xRot * 0.5f - Mth.PI / 10f : part.xRot;

        Matrix4f m = matrix(model, entity, model(stack, entity), p);
        // Beside the head at the temple, holding the mask's edge: chosen so that, with the arm's length, the hand
        // ends up there and not over the face. (The wearer's right is the mask's +x side.)
        Vector3f side = m.transformPosition(new Vector3f(right ? 14.6f : 1.4f, 11.1f, 7.4f).div(16f).sub(0.5f, 0.5f, 0.5f));
        Vector3f d = side.sub((right ? -5f : 5f) / 16f, (model.crouching ? 5.2f : 2f) / 16f, 0f).normalize();
        float xr = -(float) Math.acos(Mth.clamp(d.y, -1f, 1f));
        float yr = (float) Mth.atan2(-d.x, -d.z);
        if (model.crouching) xr -= 0.4f; // the game adds this afterwards

        float a = MaskPose.ease(p / 0.22f);
        part.xRot = Mth.lerp(a, baseX, xr);
        part.yRot = Mth.lerp(a, part.yRot, yr);
        part.zRot = Mth.lerp(a, part.zRot, 0f);
    }

    /** Draws the mask on its way up (only while it's being put on). */
    public static final class Layer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        Layer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing,
                           float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
            float p = MaskPose.progress(player);
            if (p <= 0f) return;
            Minecraft mc = Minecraft.getInstance();
            // your own body in first person (the First-person Model mod): that's where your eyes are
            if (player == mc.player && FacelessPlayers.inWorldPass() && mc.options.getCameraType().isFirstPerson()
                    && mc.getCameraEntity() == player) return;
            ItemStack stack = player.getUseItem();
            BakedModel baked = model(stack, player);
            pose.pushPose();
            pose.mulPose(matrix(getParentModel(), player, baked, p));
            mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, pose, buffers, light, OverlayTexture.NO_OVERLAY, baked);
            pose.popPose();
        }
    }
}
