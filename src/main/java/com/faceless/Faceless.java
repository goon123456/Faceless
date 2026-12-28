package com.faceless;

import com.faceless.entity.FacelessEntity;
import com.faceless.haunt.HauntManager;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.OpenPagePayload;
import com.faceless.network.PageCountPayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

@Mod(Faceless.MODID)
public class Faceless {
    public static final String MODID = "faceless";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Faceless(IEventBus modBus, ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON,
                com.faceless.config.FacelessConfig.SPEC, "ambientwoods-common.toml");
        ModEntities.ENTITIES.register(modBus);
        modBus.addListener(com.faceless.compat.TopCompat::onEnqueue); // hidden from The One Probe
        ModAttachments.ATTACHMENTS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        com.faceless.registry.ModParticles.PARTICLES.register(modBus);
        com.faceless.registry.ModBlocks.BLOCKS.register(modBus);
        com.faceless.registry.ModBlocks.BLOCK_ENTITIES.register(modBus);
        com.faceless.registry.ModItems.ITEMS.register(modBus);
        com.faceless.registry.ModItems.ARMOR_MATERIALS.register(modBus);
        com.faceless.registry.ModTabs.TABS.register(modBus);
        com.faceless.registry.ModEffects.EFFECTS.register(modBus);
        com.faceless.registry.ModFeatures.FEATURES.register(modBus);
        com.faceless.registry.ModStructures.register(modBus);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(com.faceless.death.BloodWork::setup));

        modBus.addListener(Faceless::onAttributes);
        modBus.addListener(Faceless::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(HauntManager::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(HauntManager::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(HauntManager::onBreak);
        NeoForge.EVENT_BUS.addListener(com.faceless.world.Puddles::onLevelTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.world.Puddles::onStopped);
        NeoForge.EVENT_BUS.addListener(com.faceless.world.Storms::onLevelTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.world.Puddles::onUseOnGround);
        // (told afresh where the water is whenever they arrive somewhere)
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> com.faceless.world.Puddles.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) -> com.faceless.world.Puddles.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent e) -> com.faceless.world.Puddles.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.AntiFullbright::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.AntiFullbright::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.config.Secrets::onStarted);
        NeoForge.EVENT_BUS.addListener(com.faceless.config.Secrets::onStopped);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.CarriedLight::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.CarriedLight::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.CarriedLight::onStopping);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.CarriedLight::onUse);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, com.faceless.haunt.CarriedLight::onPlace);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Rescue::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.world.Woods::onAboutToStart);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onBreakWard);
        NeoForge.EVENT_BUS.addListener(HauntManager::onPlace);
        NeoForge.EVENT_BUS.addListener(HauntManager::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Correspondence::onChat);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Correspondence::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Correspondence::onServerStopped);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Butcher::onServerStopping);
        NeoForge.EVENT_BUS.addListener(com.faceless.voice.VoiceHandler::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Endings::onLogin);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onPlace);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onToss);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Noise::onBreak);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Homes::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Homes::onServerStopped);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Captured::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Captured::onServerStopped);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, com.faceless.haunt.Captured::onDeath); // (before anything's said to have died)
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, com.faceless.haunt.Captured::onDied);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, com.faceless.haunt.Captured::onHurt);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, com.faceless.haunt.Captured::onUse);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Captured::onRespawn);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Noise::onUse);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Noise::onFight);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onDamage);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onCut);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onTarget);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onEaten);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, com.faceless.haunt.Proxy::onProxyDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onOpen);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Proxy::onClose);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Endings::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Watchers::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Watchers::onJoin);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Nightmare::onWake);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Symptoms::onHeal);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Symptoms::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.SleepTapes::onWake);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Sanity::onWake);
        // his obsession (the dark romance): see haunt/Obsession
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onWake);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onChat);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Radio::onChat);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Torment::onChat);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Ribbons::onPlace);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Impaling::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onKill);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Obsession::onGiftGone);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Butcher::onServerTick);
        if (!net.neoforged.fml.loading.FMLEnvironment.production) NeoForge.EVENT_BUS.addListener(DevTools::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.HimMode::onLogin);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.HimMode::onLogout);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, com.faceless.death.Corpses::onDeath);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, com.faceless.death.Corpses::onDrops);
        NeoForge.EVENT_BUS.addListener(com.faceless.death.Corpses::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.death.Bleeding::onDamage);
        NeoForge.EVENT_BUS.addListener(com.faceless.death.DeathSync::onLogin);
        NeoForge.EVENT_BUS.addListener(com.faceless.death.Carrying::onUseBlock);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.Captives::onInteract);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerTalk::onInteract);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGH, com.faceless.haunt.Proxy::onInteract); // (before the villager talk window)
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerTalk::onLogout);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerTalk::onServerStopped);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillageLife::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.Nerves::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.Nerves::onStartTracking);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerQuests::onPlace);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerQuests::onUseBlock);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerQuests::onDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerHunt::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillageLife::onDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.Bloodshed::onDeath);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.Bloodshed::onHurt);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillageLife::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(com.faceless.village.VillagerQuests::onBreak);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Backstab::onAttack);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Backstab::onServerTick);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Backstab::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(com.faceless.haunt.Backstab::onLogout);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> com.faceless.haunt.Backstab.onServerStopping());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(ModEntities.FACELESS.get(), FacelessEntity.createAttributes().build());
        event.put(ModEntities.DOPPELGANGER.get(), com.faceless.entity.DoppelgangerEntity.createAttributes().build());
        event.put(ModEntities.PROXY.get(), com.faceless.entity.ProxyEntity.createAttributes().build());
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(JumpscarePayload.TYPE, JumpscarePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.StaticEffect.jumpscare(payload.strength())));
        registrar.playToClient(com.faceless.network.NightmarePayload.TYPE, com.faceless.network.NightmarePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.nightmare(payload.ticks())));
        registrar.playToClient(ScarePayload.TYPE, ScarePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ScareClient.play(payload.kind())));
        registrar.playToClient(OpenPagePayload.TYPE, OpenPagePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.openPage(payload.index())));
        registrar.playToClient(com.faceless.network.NotePayload.TYPE, com.faceless.network.NotePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.openNote(payload.text())));
        registrar.playToClient(com.faceless.network.VoiceNoisePayload.TYPE, com.faceless.network.VoiceNoisePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.voiceNoise(
                        payload.level(), payload.state(), payload.talkMark(), payload.shoutMark())));
        registrar.playToClient(com.faceless.network.EndingPayload.TYPE, com.faceless.network.EndingPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.openEnding(payload.ending(), payload.partner())));
        registrar.playToClient(com.faceless.network.FacelessPlayersPayload.TYPE, com.faceless.network.FacelessPlayersPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.setFacelessPlayers(payload.players())));
        registrar.playToClient(com.faceless.network.DeathSettingsPayload.TYPE, com.faceless.network.DeathSettingsPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.deathSettings(payload.corpses(), payload.blood(), payload.darkness(), payload.rain(), payload.thunder())));
        registrar.playToClient(com.faceless.network.ThunderPayload.TYPE, com.faceless.network.ThunderPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.thunder(payload.x(), payload.z(), payload.seed())));
        registrar.playToClient(com.faceless.network.FolderSkinPayload.TYPE, com.faceless.network.FolderSkinPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.folderSkin(payload.name(), payload.png())));
        registrar.playToClient(com.faceless.network.VillagerTalkPayload.TYPE, com.faceless.network.VillagerTalkPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.openVillagerTalk(
                        payload.villager(), payload.who(), payload.line(), payload.options())));
        registrar.playToServer(com.faceless.network.VillagerChoicePayload.TYPE, com.faceless.network.VillagerChoicePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.faceless.village.VillagerTalk.onChoice(sp, payload.villager(), payload.key());
                    }
                }));
        registrar.playToClient(com.faceless.network.ImpalePayload.TYPE, com.faceless.network.ImpalePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.impale(payload.phase(), payload.tries(), payload.zone(), payload.way(), payload.left())));
        registrar.playToClient(com.faceless.network.ImpaledPayload.TYPE, com.faceless.network.ImpaledPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.impaled(payload.entity(), payload.on(), payload.way(), payload.left())));
        registrar.playToServer(com.faceless.network.ImpaleTryPayload.TYPE, com.faceless.network.ImpaleTryPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.haunt.Impaling.attempt(sp, payload.free());
                }));
        registrar.playToServer(com.faceless.network.MaskOffPayload.TYPE, com.faceless.network.MaskOffPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.item.MaskItem.takeOff(sp);
                }));
        registrar.playToServer(com.faceless.network.StepPayload.TYPE, com.faceless.network.StepPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.faceless.haunt.Endings.step(sp);
                    }
                }));
        registrar.playToClient(com.faceless.network.DialoguePayload.TYPE, com.faceless.network.DialoguePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.openDialogue(payload.line(), payload.options())));
        registrar.playToServer(com.faceless.network.DialogueChoicePayload.TYPE, com.faceless.network.DialogueChoicePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.faceless.haunt.Him.onChoice(sp, payload.choice());
                    }
                }));
        registrar.playToClient(PageCountPayload.TYPE, PageCountPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.PageCounter.update(payload.count(), payload.started())));
        registrar.playToClient(com.faceless.network.ForestHudPayload.TYPE, com.faceless.network.ForestHudPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ForestClient.update(payload)));
        registrar.playToClient(com.faceless.network.GesturePayload.TYPE, com.faceless.network.GesturePayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.gesture(payload.player(), payload.kind(), payload.ticks())));
        registrar.playToServer(com.faceless.network.ReadingPayload.TYPE, com.faceless.network.ReadingPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.haunt.PlayerGestures.reading(sp, payload.reading());
                }));
        registrar.playToClient(com.faceless.network.VillagerMoodPayload.TYPE, com.faceless.network.VillagerMoodPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.villagerMood(payload.villager(), payload.mood(), payload.target())));
        registrar.playToClient(com.faceless.network.BackstabPayload.TYPE, com.faceless.network.BackstabPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.ClientHooks.backstab(payload.attacker(), payload.victim(), payload.start())));
        registrar.playToClient(com.faceless.network.AdminStatePayload.TYPE, com.faceless.network.AdminStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.adminPanel(payload.state())));
        registrar.playToServer(com.faceless.network.AdminActionPayload.TYPE, com.faceless.network.AdminActionPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.faceless.haunt.AdminPanel.handle(sp, payload.action(), payload.target(), payload.arg());
                    }
                }));
        registrar.playToClient(com.faceless.network.HimStatePayload.TYPE, com.faceless.network.HimStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.himState(payload.state())));
        registrar.playToServer(com.faceless.network.HimUsePayload.TYPE, com.faceless.network.HimUsePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) {
                        com.faceless.haunt.HimMode.use(sp, payload.ability(), payload.arg(), payload.target());
                    }
                }));
        registrar.playToClient(com.faceless.network.MindPayload.TYPE, com.faceless.network.MindPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.mind(payload.kind(), payload.ticks())));
        registrar.playToClient(com.faceless.network.WetPayload.TYPE, com.faceless.network.WetPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.wet(payload.spots(), payload.depths())));
        registrar.playToClient(com.faceless.network.GroundPayload.TYPE, com.faceless.network.GroundPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.groundWet(payload.wetness())));
        registrar.playToClient(com.faceless.network.BubblePayload.TYPE, com.faceless.network.BubblePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.bubble(payload.entity(), payload.text(), payload.ticks())));
        registrar.playToClient(com.faceless.network.SightPayload.TYPE, com.faceless.network.SightPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.seesInDark(payload.sees())));
        registrar.playToServer(com.faceless.network.SpeakingPayload.TYPE, com.faceless.network.SpeakingPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer p) com.faceless.haunt.NamedTalk.speaking(p, payload.speaking());
                }));
        registrar.playToServer(com.faceless.network.TamperPayload.TYPE, com.faceless.network.TamperPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player() instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.haunt.AntiFullbright.reported(sp, payload.flags());
                }));
        registrar.playToClient(com.faceless.network.FootagePayload.TYPE, com.faceless.network.FootagePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.footage(payload.tree(), payload.seed())));
        registrar.playToClient(com.faceless.network.SleepTapePayload.TYPE, com.faceless.network.SleepTapePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.sleepTape(payload.bed(), payload.seed(), payload.which())));
        registrar.playToClient(com.faceless.network.BoltPayload.TYPE, com.faceless.network.BoltPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.bolt(payload.door(), payload.bolted())));
        registrar.playToClient(com.faceless.network.SickPayload.TYPE, com.faceless.network.SickPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> com.faceless.client.ClientHooks.sick(payload.what(), payload.ticks())));
        registrar.playToClient(BlackoutPayload.TYPE, BlackoutPayload.CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.faceless.client.StaticEffect.blackout(payload.ticks())));
    }
}
