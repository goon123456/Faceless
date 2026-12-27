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
    private static final ResourceLocation MARK = Faceless.id("textures/entity/proxy_mark.png");

    public ProxyRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
        addLayer(new Mark(this));
        // (nobody sleeps with an axe in each hand: it's put down till they're up)
        layers.removeIf(l -> l instanceof net.minecraft.client.renderer.entity.layers.ItemInHandLayer);
        addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this, context.getItemInHandRenderer()) {
            @Override
            public void render(com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, ProxyEntity e,
                               float swing, float amount, float partial, float age, float yaw, float pitch) {
                if (!e.isSleeping()) super.render(pose, buffers, light, e, swing, amount, partial, age, yaw, pitch);
            }
        });
    }

    /** (Not their name as well, while there's a bubble there.) */
    @Override
    protected boolean shouldShowName(ProxyEntity e) {
        return !Bubbles.over(e) && super.shouldShowName(e);
    }

    @Override
    public void render(ProxyEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        super.render(e, yaw, partial, ps, buffers, light);
        Bubbles.render(e, partial, ps, buffers);
    }

    @Override
    public ResourceLocation getTextureLocation(ProxyEntity e) {
        var who = e.who();
        if (who != null) return Faceless.id("textures/entity/named/" + who.key + ".png");
        return e.masked()
                ? Faceless.id(String.format("textures/entity/players/p%02d.png", e.skin()))
                : Faceless.id("textures/entity/skins/" + ProxyEntity.HIKERS[Math.floorMod(e.skin(), ProxyEntity.HIKERS.length)] + ".png");
    }

    /** His mark on an unmasked one's face, in charcoal, and their eyes gone pale. */
    private static final class Mark extends RenderLayer<ProxyEntity, PlayerModel<ProxyEntity>> {
        Mark(RenderLayerParent<ProxyEntity, PlayerModel<ProxyEntity>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, ProxyEntity e, float limb, float limbAmount, float partial,
                           float age, float yaw, float pitch) {
            if (e.masked() || e.who() != null || e.isInvisible()) return; // (the masked wear the real mask: CustomHeadLayer)
            var head = getParentModel().head;
            // (a hair bigger than the head itself, so the charcoal sits on the face and doesn't flicker into it)
            float sx = head.xScale, sy = head.yScale, sz = head.zScale;
            head.xScale = sx * 1.02f;
            head.yScale = sy * 1.02f;
            head.zScale = sz * 1.02f;
            head.render(ps, buffers.getBuffer(RenderType.entityCutoutNoCull(MARK)), light, OverlayTexture.NO_OVERLAY);
            head.xScale = sx;
            head.yScale = sy;
            head.zScale = sz;
        }
    }
}
