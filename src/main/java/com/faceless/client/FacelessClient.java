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
        modBus.addListener(SpindlyMesh::onModifyBakingResult);
        modBus.addListener(FacelessClient::onRegisterLayers);
        modBus.addListener(FacelessClient::onRegisterGuiLayers);
        modBus.addListener(FacelessClient::onRegisterDimensionEffects);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.BLOOD_DROP.get(), BloodDropParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.CROW.get(), CrowParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.MIST.get(), MistParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.RIPPLE.get(), RippleParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) ->
                e.registerSpriteSet(com.faceless.registry.ModParticles.DRIP.get(), DripParticle.Provider::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent e) -> {
            e.registerSpriteSet(com.faceless.registry.ModParticles.LEAF.get(), LeafParticle.LeafProvider::new);
            e.registerSpriteSet(com.faceless.registry.ModParticles.DUST.get(), LeafParticle.DustProvider::new);
            e.registerSpriteSet(com.faceless.registry.ModParticles.BREATH.get(), LeafParticle.BreathProvider::new);
            e.registerSpriteSet(com.faceless.registry.ModParticles.MOTH.get(), MothParticle.Provider::new);
            e.registerSpriteSet(com.faceless.registry.ModParticles.FIREFLY.get(), FireflyParticle.Provider::new);
        });
        modBus.addListener(FacelessPlayers::onRegisterKeys);
        modBus.addListener(MaskLift::onAddLayers);
        modBus.addListener(ImpalePose::onAddLayers);
        modBus.addListener(VillagerKnife::onAddLayers);
        modBus.addListener(VillagerPose::onAddLayers);
        modBus.addListener(PlayerPose::onAddLayers);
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
                    e.registerItem(HandFeel.FLASHLIGHT, com.faceless.registry.ModItems.FLASHLIGHT.get());
                    e.registerItem(HandFeel.WALKIE, com.faceless.registry.ModItems.WALKIE_TALKIE.get());
                    e.registerItem(HandFeel.CAMCORDER, com.faceless.registry.ModItems.CAMCORDER.get());
                });
        NeoForge.EVENT_BUS.addListener(MaskView::onClientTick);
        NeoForge.EVENT_BUS.addListener(KnifeView::onClientTick);
        NeoForge.EVENT_BUS.addListener(KnifeView::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(KnifeView::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, DeathClient::onRenderPre);
        NeoForge.EVENT_BUS.addListener(DeathClient::onRenderPost);
        NeoForge.EVENT_BUS.addListener(BackstabPose::onRenderPre);
        NeoForge.EVENT_BUS.addListener(BackstabPose::onRenderPost);
        NeoForge.EVENT_BUS.addListener(VillagerMaskFit::onRenderPre);
        NeoForge.EVENT_BUS.addListener(VillagerMaskFit::onRenderPost);
        NeoForge.EVENT_BUS.addListener(VillagerPose::onRenderPost);
        NeoForge.EVENT_BUS.addListener(VillagerPose::onClientTick);
        NeoForge.EVENT_BUS.addListener(VillagerPose::onLoggingOut);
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
        modBus.addListener(PuddleSurface::onRegisterShaders);
        NeoForge.EVENT_BUS.addListener(PuddleField::onClientTick);
        NeoForge.EVENT_BUS.addListener(PuddleSurface::onRenderStage);
        NeoForge.EVENT_BUS.addListener(WetGround::onClientTick);
        modBus.addListener(Rain::onRegisterShaders);
        NeoForge.EVENT_BUS.addListener(Rain::onClientTick);
        NeoForge.EVENT_BUS.addListener(Rain::onRenderStage);
        NeoForge.EVENT_BUS.addListener(Rain::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(RainDetail::onClientTick);
        NeoForge.EVENT_BUS.addListener(WaterScares::onClientTick);
        NeoForge.EVENT_BUS.addListener(PlayerBreath::onClientTick);
        NeoForge.EVENT_BUS.addListener(PlayerPose::onClientTick);
        NeoForge.EVENT_BUS.addListener(PlayerPose::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(HandFeel::onRenderFrame);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, HandFeel::onRenderHand);
        NeoForge.EVENT_BUS.addListener(HandFeel::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(AdminKey::onClientTick);
        NeoForge.EVENT_BUS.addListener(HomeSounds::onClientTick);
        NeoForge.EVENT_BUS.addListener(HomeSounds::onLateTick);
        NeoForge.EVENT_BUS.addListener(Drift::onClientTick);
        NeoForge.EVENT_BUS.addListener(SnowPrints::onClientTick);
        NeoForge.EVENT_BUS.addListener(SnowPrints::onRenderStage);
        NeoForge.EVENT_BUS.addListener(SnowPrints::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(WindowDrops::onRenderStage);
        NeoForge.EVENT_BUS.addListener(WindowDrops::onClientTick);
        NeoForge.EVENT_BUS.addListener(ForestClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(ForestClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(WoodsClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(HimFade::onGone);
        NeoForge.EVENT_BUS.addListener(HimFade::onClientTick);
        NeoForge.EVENT_BUS.addListener(HimFade::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(MindClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(Hallucinations::onClientTick);
        NeoForge.EVENT_BUS.addListener(Landmarks::onClientTick);
        NeoForge.EVENT_BUS.addListener(NightCalls::onClientTick);
        NeoForge.EVENT_BUS.addListener(Following::onClientTick);
        NeoForge.EVENT_BUS.addListener(ForestVariants::onClientTick);
        NeoForge.EVENT_BUS.addListener(ImpalePose::onRenderLevel);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW, false,
                net.neoforged.neoforge.client.event.RenderPlayerEvent.Pre.class, ImpalePose::onRenderPlayerPre);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, false,
                net.neoforged.neoforge.client.event.RenderPlayerEvent.Post.class, ImpalePose::onRenderPlayerPost);
        NeoForge.EVENT_BUS.addListener(MindClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(MindClient::onNameTag);
        NeoForge.EVENT_BUS.addListener(MindClient::onTooltip);
        NeoForge.EVENT_BUS.addListener(Darkness::onClientTick);
        NeoForge.EVENT_BUS.addListener(Ambience::onClientTick);
        NeoForge.EVENT_BUS.addListener(Ambience::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(Weather::onClientTick);
        NeoForge.EVENT_BUS.addListener(Weather::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(Weather::onPlaySound);
        NeoForge.EVENT_BUS.addListener(Weather::onRenderFog);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOW, Weather::onFogColor);
        // (after the weather has settled the fog's colour: lightning lights whatever fog there is)
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Thunder::onFogColor);
        NeoForge.EVENT_BUS.addListener(Thunder::onClientTick);
        NeoForge.EVENT_BUS.addListener(Thunder::onPlaySound);
        NeoForge.EVENT_BUS.addListener(Thunder::onRenderStage);
        NeoForge.EVENT_BUS.addListener(Thunder::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(MindClient::onMovementInput);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onFogColor);
        NeoForge.EVENT_BUS.addListener(NightmareClient::onClientTick);

        NeoForge.EVENT_BUS.addListener(Fever::onClientTick);
        NeoForge.EVENT_BUS.addListener(Fever::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(Fever::onComputeFov);
        NeoForge.EVENT_BUS.addListener(Fever::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onClientTick);
        NeoForge.EVENT_BUS.addListener(ScareClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onComputeFov);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onClientTick);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(ImpaleScreen::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onComputeFov);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onMovementInput);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onRenderHand);
        NeoForge.EVENT_BUS.addListener(Jumpscares::onGuiLayer);

        NeoForge.EVENT_BUS.addListener(HimHud::onGuiLayer);
        NeoForge.EVENT_BUS.addListener(HimHud::onInteract);
        NeoForge.EVENT_BUS.addListener(HimHud::onRenderHand);
        NeoForge.EVENT_BUS.addListener(HimHud::onClientTick);
        NeoForge.EVENT_BUS.addListener(HimHud::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onClientTick);
        NeoForge.EVENT_BUS.addListener(FootageReplay::onNameTag);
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
        NeoForge.EVENT_BUS.addListener(Bubbles::onTick);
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
        event.registerEntityRenderer(ModEntities.FLARE.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        event.registerEntityRenderer(ModEntities.PROXY.get(), ProxyRenderer::new);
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
        event.registerBelowAll(Faceless.id("dark"), Darkness::render);
        event.registerBelowAll(Faceless.id("frost"), Ambience::render);
        event.registerBelowAll(Faceless.id("rain_on_glass"), Weather::render);
        event.registerAboveAll(Faceless.id("flicker"), MindClient::render);
        event.registerBelowAll(Faceless.id("fever"), Fever::render);
        event.registerAboveAll(Faceless.id("madness"), Hallucinations::render);
        event.registerAboveAll(Faceless.id("flashlight"), ForestClient::renderBeam);
        event.registerAboveAll(Faceless.id("page_counter"), PageCounter::render);
        event.registerAboveAll(Faceless.id("noise_meter"), NoiseMeter::render);
        event.registerBelowAll(Faceless.id("mask_view"), MaskView::render);
        event.registerBelowAll(Faceless.id("camcorder"), CamcorderView::render);
        event.registerAboveAll(Faceless.id("static"), StaticEffect::render);
        event.registerAboveAll(Faceless.id("jumpscare"), Jumpscares::render);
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
