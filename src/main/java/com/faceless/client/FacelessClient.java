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
        // Mods > Faceless > Config: paste API keys here.
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                net.neoforged.neoforge.client.gui.ConfigurationScreen::new);
        modBus.addListener(FacelessClient::onRegisterRenderers);
        modBus.addListener(FacelessClient::onRegisterLayers);
        modBus.addListener(FacelessClient::onRegisterGuiLayers);
        modBus.addListener(FacelessClient::onRegisterDimensionEffects);
        modBus.addListener(FacelessPlayers::onRegisterKeys);
        NeoForge.EVENT_BUS.addListener(FacelessPlayers::onClientTick);
        NeoForge.EVENT_BUS.addListener(Heartbeat::onClientTick);
        NeoForge.EVENT_BUS.addListener(TendrilSounds::onClientTick);
        NeoForge.EVENT_BUS.addListener(FacelessPlayers::onRenderPlayer);
        NeoForge.EVENT_BUS.addListener(ForestClient::onRenderFog);
        NeoForge.EVENT_BUS.addListener(ForestClient::onFogColor);

        NeoForge.EVENT_BUS.addListener(StaticEffect::onClientTick);
        NeoForge.EVENT_BUS.addListener(ScareClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(StaticEffect::onComputeFov);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.FACELESS.get(), FacelessRenderer::new);
        event.registerEntityRenderer(ModEntities.PAGE.get(), PageRenderer::new);
        event.registerEntityRenderer(ModEntities.DOPPELGANGER.get(), DoppelgangerRenderer::new);
    }

    private static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(FacelessModel.LAYER, FacelessModel::createBodyLayer);
    }

    private static void onRegisterDimensionEffects(net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent event) {
        event.register(Faceless.id("dead_forest"), new DeadForestEffects());
    }

    private static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        // Beam darkness first, then the counter, then static and blackout on top of everything.
        event.registerAboveAll(Faceless.id("flashlight"), ForestClient::renderBeam);
        event.registerAboveAll(Faceless.id("page_counter"), PageCounter::render);
        event.registerAboveAll(Faceless.id("noise_meter"), NoiseMeter::render);
        event.registerAboveAll(Faceless.id("static"), StaticEffect::render);
    }
}
