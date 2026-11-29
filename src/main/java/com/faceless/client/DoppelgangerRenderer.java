package com.faceless.client;

import com.faceless.entity.DoppelgangerEntity;
import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/** Wears the skin and name of whoever it is pretending to be (even someone who isn't online). */
public class DoppelgangerRenderer extends LivingEntityRenderer<DoppelgangerEntity, PlayerModel<DoppelgangerEntity>> {
    /** Skins of people who aren't online, looked up once (null while it's still coming). */
    private static final Map<UUID, PlayerSkin> SKINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ASKED = new ConcurrentHashMap<>();
    /** The skins of people who were never here (tools/gen_player_skins.py). */
    private static final ResourceLocation[] PLAYERS = new ResourceLocation[com.faceless.haunt.Strangers.SKINS];

    static {
        for (int i = 0; i < PLAYERS.length; i++) {
            PLAYERS[i] = ResourceLocation.fromNamespaceAndPath(com.faceless.Faceless.MODID, String.format("textures/entity/players/p%02d.png", i));
        }
    }

    public DoppelgangerRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false) {
            @Override
            public void setupAnim(DoppelgangerEntity entity, float limbSwing, float limbSwingAmount, float age, float netHeadYaw, float headPitch) {
                super.setupAnim(entity, limbSwing, limbSwingAmount, age, netHeadYaw, headPitch);
                if (!entity.isBeckoning()) return;
                // "Come here": arm out toward you, the hand slowly curling back. Over and over.
                float curl = 0.5f + 0.5f * Mth.sin(age * 0.18f);
                rightArm.xRot = -1.35f + 0.45f * curl;
                rightArm.yRot = -0.15f;
                rightArm.zRot = 0.05f;
                rightSleeve.copyFrom(rightArm);
            }
        }, 0.5f);
        addLayer(new net.minecraft.client.renderer.entity.layers.ItemInHandLayer<>(this, context.getItemInHandRenderer())); // (a stranger's pickaxe)
    }

    @Override
    public ResourceLocation getTextureLocation(DoppelgangerEntity entity) {
        int own = entity.skin();
        if (own >= 0) return PLAYERS[own % PLAYERS.length]; // (a stranger: one of the mod's own skins)
        UUID id = entity.getImitated();
        if (id == null) return DefaultPlayerSkin.get(entity.getUUID()).texture();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) return info.getSkin().texture();
        }
        PlayerSkin skin = SKINS.get(id);
        if (skin != null) return skin.texture();
        if (ASKED.putIfAbsent(id, true) == null) {
            // Not online: ask for their profile (with its skin), the way a player head does.
            SkullBlockEntity.fetchGameProfile(id).thenAccept(profile -> profile.ifPresent(p -> load(id, p)));
        }
        return DefaultPlayerSkin.get(id).texture();
    }

    private static void load(UUID id, GameProfile profile) {
        Minecraft.getInstance().getSkinManager().getOrLoad(profile).thenAccept(skin -> SKINS.put(id, skin));
    }

    @Override
    protected boolean shouldShowName(DoppelgangerEntity entity) {
        return entity.hasCustomName();
    }
}
