package com.faceless.client;

import com.faceless.block.MissingPosterBlockEntity;
import com.faceless.block.WallDecalBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the missing player's face (from their own skin, faded like an old print) into the photo,
 * and their name across the bottom of the poster.
 */
public class MissingPosterRenderer implements BlockEntityRenderer<MissingPosterBlockEntity> {
    private final Font font;

    public MissingPosterRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.getFont();
    }

    @Override
    public void render(MissingPosterBlockEntity poster, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        String name = poster.getName();
        Direction facing = poster.getBlockState().getValue(WallDecalBlock.FACING);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(0, 0, -0.437); // just in front of the paper

        if (poster.getProfile() != null) {
            ResourceLocation skin = Minecraft.getInstance().getSkinManager().getInsecureSkin(poster.getProfile().gameProfile()).texture();
            // The photo frame on the paper spans pixels 9-23 across and 11-23 down (of 32); the face fills most of it.
            float x0 = 10.5f / 32 - 0.5f, x1 = 21.5f / 32 - 0.5f, y0 = 0.5f - 11.5f / 32, y1 = 0.5f - 22.5f / 32;
            face(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(skin)), x0, y0, x1, y1, 8, 8, light, 0f);
            face(pose, buffers.getBuffer(RenderType.entityTranslucent(skin)), x0, y0, x1, y1, 40, 8, light, -0.001f); // hat layer
        }

        if (!name.isEmpty()) {
            pose.pushPose();
            pose.translate(0, -0.29, 0);
            float s = Math.min(0.0125f, 0.72f / Math.max(1, font.width(name)));
            pose.scale(s, -s, s);
            font.drawInBatch(name, -font.width(name) / 2f, 0, 0xFF2A2420, false, pose.last().pose(), buffers,
                    Font.DisplayMode.POLYGON_OFFSET, 0, light);
            pose.popPose();
        }
        pose.popPose();
    }

    /** One 8x8 square of the skin (the face, or the hat over it) drawn as a slightly faded photo. */
    private static void face(PoseStack pose, VertexConsumer vc, float x0, float y0, float x1, float y1,
                             int u, int v, int light, float dz) {
        PoseStack.Pose p = pose.last();
        float u0 = u / 64f, u1 = (u + 8) / 64f, v0 = v / 64f, v1 = (v + 8) / 64f;
        int r = 205, g = 198, b = 186; // printed, a little yellowed
        vc.addVertex(p, x0, y0, dz).setColor(r, g, b, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x0, y1, dz).setColor(r, g, b, 255).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x1, y1, dz).setColor(r, g, b, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, -1);
        vc.addVertex(p, x1, y0, dz).setColor(r, g, b, 255).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, -1);
    }
}
