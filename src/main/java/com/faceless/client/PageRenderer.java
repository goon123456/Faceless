package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.PageEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** A small sheet of paper flat against the bark, slightly crooked. */
public class PageRenderer extends EntityRenderer<PageEntity> {
    private static final ResourceLocation TEXTURE = Faceless.id("textures/entity/page.png");

    public PageRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0f;
    }

    @Override
    public void render(PageEntity page, float entityYaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(0, 0.45, 0);
        pose.mulPose(Axis.YP.rotationDegrees(-page.getFace().toYRot()));
        pose.mulPose(Axis.ZP.rotationDegrees((Math.floorMod(page.getId() * 37, 13)) - 6));

        PoseStack.Pose last = pose.last();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        float w = 0.34f, h = 0.44f;
        // Pale paper catches what little light there is: never darker than block light 9.
        light = LightTexture.pack(Math.max(LightTexture.block(light), 9), LightTexture.sky(light));
        vertex(vc, last, -w, -h, 0f, 1f, light);
        vertex(vc, last, w, -h, 1f, 1f, light);
        vertex(vc, last, w, h, 1f, 0f, light);
        vertex(vc, last, -w, h, 0f, 0f, light);
        pose.popPose();
        super.render(page, entityYaw, partialTick, pose, buffers, light);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float u, float v, int light) {
        vc.addVertex(pose, x, y, 0f)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0f, 0f, 1f);
    }

    @Override
    public ResourceLocation getTextureLocation(PageEntity page) {
        return TEXTURE;
    }
}
