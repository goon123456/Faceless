package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.registry.ModEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only setup. Never loaded on a dedicated server. */
@Mod(value = Faceless.MODID, dist = Dist.CLIENT)
public class FacelessClient {
    public FacelessClient(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        // Mods > Ambient Woods > Config: only opens for real inside your own singleplayer world.
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                (mod, parent) -> SettingsGate.open(container, parent));
        modBus.addListener(FacelessClient::onRegisterRenderers);
        modBus.addListener(FacelessClient::onRegisterLayers);
        modBus.addListener(FacelessClient::onRegisterGuiLayers);
        modBus.addListener(FacelessClient::onRegisterDimensionEffects);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.BLOOD_DROP.get(), BloodDropParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.CROW.get(), CrowParticle.Provider::new));
        modBus.addListener(FacelessPlayers::onRegisterKeys);
        modBus.addListener(MaskLift::onAddLayers);
        modBus.addListener(VillagerKnife::onAddLayers);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(MaskLift::registerProperty));
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(CamcorderView::hookFirstPersonModel));
        // the camcorder held up to the eye while filming (its own model: see models/item/camcorder_filming.json)
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e) -> e.enqueueWork(() ->
                net.minecraft.client.renderer.item.ItemProperties.register(com.faceless.registry.ModItems.CAMCORDER.get(), Faceless.id("filming"),
                        (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem() == stack ? 1f : 0f)));
        modBus.addListener((net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent e) ->
                {
                    e.registerItem(MaskView.HAND, com.faceless.registry.ModItems.MASK.get());
                    e.registerItem(KnifeView.HAND, com.faceless.registry.ModItems.KNIFE.get());
                });
        NeoForge.EVENT_BUS.addListener(MaskView::onClientTick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, DeathClient::onRenderPre);
        NeoForge.EVENT_BUS.addListener(DeathClient::onRenderPost);
        NeoForge.EVENT_BUS.addListener(VillagerKnife::onRenderPre);
        NeoForge.EVENT_BUS.addListener(VillagerKnife::onRenderPost);
        NeoForge.EVENT_BUS.addListener(VillagerMaskFit::onRenderPre);
        NeoForge.EVENT_BUS.addListener(VillagerMaskFit::onRenderPost);
        NeoForge.EVENT_BUS.addListener(MaskView::onRightClickEmpty);
        NeoForge.EVENT_BUS.addListener(CamcorderView::onComputeFov);
        NeoForge.EVENT_BUS.addListener(CamcorderView::onRenderHand);
        NeoForge.EVENT_BUS.addListener(AmbientMusic::onSelectMusic);
        NeoForge.EVENT_BUS.addListener(FacelessPlayers::onClientTick);
        NeoForge.EVENT_BUS.addListener(Heartbeat::onClientTick);
        NeoForge.EVENT_BUS.addListener(TendrilSounds::onClientTick);
        NeoForge.EVENT_BUS.addListener(FacelessClient::onNameTag);
        NeoForge.EVENT_BUS.addListener(FacelessPlayers::onRenderPlayer);
        NeoForge.EVENT_BUS.addListener(FacelessPlayers::onRenderStage);
        NeoForge.EVENT_BUS.addListener(ForestClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(ForestClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(WoodsClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(MindClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(MindClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(MindClient::onNameTag);
        NeoForge.EVENT_BUS.addListener(MindClient::onTooltip);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onClientTick);

        NeoForge.EVENT_BUS.addListener(StaticEffect::onClientTick);
        NeoForge.EVENT_BUS.addListener(ScareClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onComputeFov);

        NeoForge.EVENT_BUS.addListener(HimHud::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(HimHud::onInteract);
        NeoForge.EVENT_BUS.addListener(HimHud::onRenderHand);
        NeoForge.EVENT_BUS.addListener(HimHud::onClientTick);
        NeoForge.EVENT_BUS.addListener(HimHud::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onClientTick);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, FootageReplay::onComputeFov);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onRenderFog);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onFogColor);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onRenderHand);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onHighlight);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onMovementInput);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onScreenOpening);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, BackstabClient::onComputeFov);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onRenderHand);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, BackstabClient::onNameTag);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onMovementInput);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onInteractionKey);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false,
                net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre.class, BackstabClient::onRenderPlayerPre);
        NeoForge.EVENT_BUS.addListener(BackstabClient::onRenderPlayerPost);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.FACELESS.get(), FacelessRenderer::new);
        event.registerBlockEntityRenderer(com.faceless.registry.ModBlocks.MISSING_POSTER_ENTITY.get(), MissingPosterRenderer::new);
        event.registerBlockEntityRenderer(com.faceless.registry.ModBlocks.BLOOD_ENTITY.get(), BloodRenderer::new);
        event.registerEntityRenderer(ModEntities.PAGE.get(), PageRenderer::new);
        event.registerEntityRenderer(ModEntities.DOPPELGANGER.get(), DoppelgangerRenderer::new);
        event.registerEntityRenderer(ModEntities.CORPSE.get(), CorpseRenderer::new);
        event.registerEntityRenderer(ModEntities.REMAINS.get(), RemainsRenderer::new);
    }

    private static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(FacelessModel.LAYER, FacelessModel::createBodyLayer);
    }

    private static void onRegisterDimensionEffects(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent event) {
        event.register(Faceless.id("dead_forest"), new DeadForestEffects());
    }

    private static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        // Beam darkness first, then the counter, then static and blackout on top of everything.
        event.registerAboveAll(Faceless.id("flicker"), MindClient::render);
        event.registerAboveAll(Faceless.id("flashlight"), ForestClient::renderBeam);
        event.registerAboveAll(Faceless.id("page_counter"), PageCounter::render);
        event.registerAboveAll(Faceless.id("noise_meter"), NoiseMeter::render);
        event.registerBelowAll(Faceless.id("mask_view"), MaskView::render);
        event.registerBelowAll(Faceless.id("camcorder"), CamcorderView::render);
        event.registerAboveAll(Faceless.id("static"), StaticEffect::render);
        event.registerAboveAll(BackstabClient.LETTERBOX, BackstabClient::renderLetterbox);
        event.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.HOTBAR, Faceless.id("him_hotbar"), HimHud::render);
    }

    /** Mask and hood together: nobody can see your name. */
    private static void onNameTag(net.neoforged.neoforge.client.event.RenderNameTagEvent event) {
        if (event.getEntity() instanceof net.minecraft.world.entity.player.Player p
                && p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(com.faceless.registry.ModItems.MASK.get())
                && p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(com.faceless.registry.ModItems.HOOD.get())) {
            event.setCanRender(net.neoforged.neoforge.common.util.TriState.FALSE);
        }
    }
}
