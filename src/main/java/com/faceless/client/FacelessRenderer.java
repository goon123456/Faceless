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

    private static final ResourceLocation TENDRIL = Faceless.id("textures/entity/tendril.png");

    @Override
    public void render(FacelessEntity entity, float yaw, float partial, com.mojang.blaze3d.vertex.PoseStack pose,
                       net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        super.render(entity, yaw, partial, pose, buffers, light);
        net.minecraft.world.entity.Entity top = entity.grabbedTop(), bottom = entity.grabbedBottom();
        if (top == null || bottom == null || entity.grabbedAt < 0) return;
        // His tendrils: out over his shoulders, down, and coiled tight around them, two at the chest, two at the legs.
        var v = buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(TENDRIL));
        var me = entity.getPosition(partial);
        float bodyYaw = net.minecraft.util.Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        net.minecraft.world.phys.Vec3 fwd = net.minecraft.world.phys.Vec3.directionFromRotation(0f, bodyYaw);
        net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-fwd.z, 0, fwd.x);
        float time = entity.tickCount + partial;
        float reach = net.minecraft.util.Mth.clamp((time - entity.grabbedAt) / 9f, 0f, 1f);
        for (int i = 0; i < 4; i++) {
            boolean chest = i < 2;
            double side = (i % 2 == 0 ? 1 : -1);
            net.minecraft.world.phys.Vec3 origin = new net.minecraft.world.phys.Vec3(0, 2.45 - (chest ? 0 : 0.25), 0)
                    .add(fwd.scale(-0.15)).add(right.scale(side * 0.2));
            net.minecraft.world.entity.Entity target = chest ? top : bottom;
            var part = target instanceof com.faceless.entity.RemainsEntity rem ? rem.part() : com.faceless.entity.RemainsEntity.Part.TOP;
            net.minecraft.world.phys.Vec3 centre = target.getPosition(partial).subtract(me).add(0, part.coil, 0);
            // a half split down the middle is off to its own side of where they stood
            net.minecraft.world.phys.Vec3 tLeft = new net.minecraft.world.phys.Vec3(fwd.z, 0, -fwd.x);
            if (part == com.faceless.entity.RemainsEntity.Part.LEFT) centre = centre.add(tLeft.scale(0.15));
            if (part == com.faceless.entity.RemainsEntity.Part.RIGHT) centre = centre.add(tLeft.scale(-0.15));
            double radius = part.coilRadius;
            java.util.List<net.minecraft.world.phys.Vec3> pts = new java.util.ArrayList<>();
            // the coil, around their body
            java.util.List<net.minecraft.world.phys.Vec3> coil = new java.util.ArrayList<>();
            double start = side > 0 ? 0 : Math.PI;
            for (int k = 0; k <= 18; k++) {
                double a = start + side * k / 18.0 * Math.PI * 2 * 1.35;
                double h = (k / 18.0 - 0.5) * 0.26 + (i % 2) * 0.06;
                coil.add(centre.add(right.scale(Math.cos(a) * radius)).add(fwd.scale(Math.sin(a) * radius * 0.65)).add(0, h, 0));
            }
            // the reach, from his back up over his shoulder and down to them, writhing a little
            net.minecraft.world.phys.Vec3 s = coil.get(0);
            net.minecraft.world.phys.Vec3 control = origin.add(s).scale(0.5).add(0, 0.9, 0)
                    .add(right.scale(side * 0.35 + Math.sin(time * 0.3 + i) * 0.1))
                    .add(0, Math.cos(time * 0.27 + i * 2) * 0.08, 0);
            for (int k = 0; k <= 14; k++) {
                double t = k / 14.0;
                pts.add(origin.scale((1 - t) * (1 - t)).add(control.scale(2 * t * (1 - t))).add(s.scale(t * t)));
            }
            pts.addAll(coil.subList(1, coil.size()));
            int shown = Math.max(2, Math.round(pts.size() * reach));
            Tubes.path(v, pose.last(), pts.subList(0, shown), 0.14f, reach < 1 ? 0.09f : 0.065f, light);
        }
    }

    @Override
    protected boolean shouldShowName(FacelessEntity entity) {
        return false;
    }
}
