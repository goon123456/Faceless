package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.ProxyEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * His people: masked ones wear the skin of someone who was never here (with his mask and a hood); the others are
 * hikers and campers, his mark drawn on their faces in charcoal.
 */
public class ProxyRenderer extends HumanoidMobRenderer<ProxyEntity, PlayerModel<ProxyEntity>> {
    private static final ResourceLocation MARK = Faceless.id("textures/entity/proxy_mark.png"),
            MASK = Faceless.id("textures/entity/proxy_mask.png");

    public ProxyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new Mark(this));
    }

    @Override
    public ResourceLocation getTextureLocation(ProxyEntity e) {
        return e.masked()
                ? Faceless.id(String.format("textures/entity/players/p%02d.png", e.skin()))
                : Faceless.id("textures/entity/skins/" + ProxyEntity.HIKERS[Math.floorMod(e.skin(), ProxyEntity.HIKERS.length)] + ".png");
    }

    /** His blank mask on a masked one's face; his mark on an unmasked one's, in charcoal, their eyes gone pale. */
    private static final class Mark extends RenderLayer<ProxyEntity, PlayerModel<ProxyEntity>> {
        Mark(RenderLayerParent<ProxyEntity, PlayerModel<ProxyEntity>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, ProxyEntity e, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (e.isInvisible()) return;
            var head = getParentModel().head;
            // (a hair bigger than the head itself, so the charcoal sits on the face and doesn't flicker into it)
            float sx = head.xScale, sy = head.yScale, sz = head.zScale;
            head.xScale = sx * 1.02f;
            head.yScale = sy * 1.02f;
            head.zScale = sz * 1.02f;
            // (the mask sits over everything on the head, hats and hair included)
            if (e.masked()) {
                head.xScale = sx * 1.135f;
                head.yScale = sy * 1.135f;
                head.zScale = sz * 1.135f;
            }
            head.render(ps, buffers.getBuffer(RenderType.entityCutoutNoCull(e.masked() ? MASK : MARK)), light, OverlayTexture.NO_OVERLAY);
            head.xScale = sx;
            head.yScale = sy;
            head.zScale = sz;
        }
    }
}
