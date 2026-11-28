package com.faceless.client;

import com.faceless.entity.DoppelgangerEntity;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/** Wears the skin and name of whoever it is pretending to be. */
public class DoppelgangerRenderer extends LivingEntityRenderer<DoppelgangerEntity, PlayerModel<DoppelgangerEntity>> {
    public DoppelgangerRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
    }

    @Override
    public ResourceLocation getTextureLocation(DoppelgangerEntity entity) {
        UUID id = entity.getImitated();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (id != null && connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) return info.getSkin().texture();
        }
        return DefaultPlayerSkin.get(id != null ? id : entity.getUUID()).texture();
    }

    @Override
    protected boolean shouldShowName(DoppelgangerEntity entity) {
        return entity.hasCustomName();
    }
}
