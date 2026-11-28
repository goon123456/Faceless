package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.entity.FacelessEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

public class FacelessRenderer extends MobRenderer<FacelessEntity, FacelessModel> {
    private static final ResourceLocation TEXTURE = Faceless.id("textures/entity/faceless.png");

    public FacelessRenderer(EntityRendererProvider.Context context) {
        super(context, new FacelessModel(context.bakeLayer(FacelessModel.LAYER)), 0.35f);
    }

    @Override
    public ResourceLocation getTextureLocation(FacelessEntity entity) {
        return TEXTURE;
    }

    /** Some of him only show up on camera. */
    @Override
    public boolean shouldRender(FacelessEntity entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return CamcorderView.canSee(entity) && super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    protected boolean shouldShowName(FacelessEntity entity) {
        return false;
    }
}
