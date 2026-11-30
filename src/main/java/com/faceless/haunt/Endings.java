package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.death.HisTree;
import com.faceless.entity.CorpseEntity;
import com.faceless.entity.FacelessEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.EndingPayload;
import com.faceless.network.FacelessPlayersPayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * How it ends. Three times you go into his forest, find his pages, find the door and get out. The fourth time there
 * is no door: when the last page is found (or he catches you first), he's there. If you ever fought him, he puts you
 * on his tree, near where you used to sleep, and you can only watch. If you didn't, you wake at home with his mask on
 * your face; it doesn't come off, and you work for him now.
 *
 * A proxy's way out is someone to take their place: hand the mask to someone else (or put it on a villager), and he
 * lets you go (see Proxy). Real endings keep what they take, so they can be undone: by an op
 * ({@code /faceless undoending}), or by someone putting a Totem of Undying in your body on his tree.
 */
public final class Endings {
    private Endings() {}

    /** The trip into his forest with no door at the end of it. */
    public static final int LAST_TRIP = 4;

    public static boolean enabled() {
        return !FacelessConfig.SPEC.isLoaded() || FacelessConfig.ENDINGS.get();
    }

    /** This trip, there's no way out (they've escaped three times already). */
    public static boolean noDoor(HauntData data) {
        return enabled() && data.ending == Ending.NONE && !data.proxy && !data.beloved && data.escapes >= LAST_TRIP - 1;
    }

    // ================================================================ the fourth time

    /** The last page, and no door; or he's caught them. Either way, it ends here. */
    public static void noWayOut(ServerPlayer player, HauntData data) {
        ForestState f = data.forest;
        if (f.cornered) return;
        f.cornered = true;
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20 * 20, 6, false, false));
        com.faceless.network.Net.send(player, new ScarePayload(ScareKind.DRONE.ordinal()));
        Him.whisper(player, "there's no door this time.");
        Correspondence.later(player, 70, p -> Him.whisper(p, "you've left me three times. not a fourth."));
        Correspondence.later(player, 130, p -> {
            // there he is, right in front of them
            FacelessEntity him = DeadForest.hunterFor(p);
            if (him != null) {
                Vec3 front = p.position().add(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(2.2));
                him.teleportTo(front.x, p.getY(), front.z);
                him.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, p.getEyePosition());
            }
        });
        Correspondence.later(player, 165, p -> com.faceless.network.Net.send(p, new JumpscarePayload(5)));
        Correspondence.later(player, 185, p -> {
            HauntData d = p.getData(ModAttachments.HAUNT);
            play(p, d.foughtHim > 0 ? Ending.PUT_ON_TREE : Ending.BECOMING_HIS);
        });
    }

    // ================================================================ playing an ending

    /** Plays {@code ending} for this player: the scene, the card, and what it does to them. */
    public static void play(ServerPlayer player, Ending ending) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (data.forest.active) DeadForest.finish(player, data, true, true);
        data.forest.cornered = false;
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        com.faceless.network.Net.send(player, new BlackoutPayload(100));
        data.ending = ending;
        String name = player.getGameProfile().getName();
        switch (ending) {
            case PUT_ON_TREE -> {
                data.killedFromMode = player.gameMode.getGameModeForPlayer().getId();
                CorpseEntity body = HisTree.putOn(player);
                data.treeBody = body == null ? null : body.getUUID();
                player.setGameMode(GameType.SPECTATOR);
                if (body != null) {
                    // where they can see themselves: in front of their body, looking back at it
                    double[] v = HisTree.viewOf(body);
                    player.teleportTo(player.getServer().overworld(), v[0], v[1], v[2], (float) v[3], (float) v[4]);
                }
                Posters.postMissing(player);
                player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(name + " was put on his tree.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), false);
            }
            case KEPT -> {
                // they went to him: no body, no tree; only gone, into his woods, where they can watch and nothing more
                data.killedFromMode = player.gameMode.getGameModeForPlayer().getId();
                player.setGameMode(GameType.SPECTATOR);
                Posters.postMissing(player);
                player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(name + " went to him.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), false);
            }
            case BECOMING_HIS -> {
                bindMask(player);
                if (!data.proxy) Proxy.become(player, data, now);
                Correspondence.later(player, 140, p -> Him.whisper(p, "you work for me now. the mask stays on."));
            }
            default -> {}
        }
        Correspondence.later(player, 40, p -> com.faceless.network.Net.send(p, new EndingPayload(ending.ordinal(), "")));
    }

    /** His mask on their face, for good (the Curse of Binding): whatever they wore there goes in their pack. */
    public static void bindMask(ServerPlayer player) {
        ItemStack mask = new ItemStack(ModItems.MASK.get());
        var binding = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.BINDING_CURSE);
        mask.enchant(binding, 1);
        ItemStack old = player.getItemBySlot(EquipmentSlot.HEAD);
        player.setItemSlot(EquipmentSlot.HEAD, mask);
        if (!old.isEmpty()) give(player, old);
    }

    /** Takes the binding off the mask on their face (they can take it off again, if they like). */
    public static void unbindMask(ServerPlayer player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty() || !head.is(ModItems.MASK.get())) return;
        EnchantmentHelper.updateEnchantments(head, e -> e.removeIf(h -> h.is(Enchantments.BINDING_CURSE)));
    }

    /** A proxy has handed the mask to someone else: he lets them go. */
    public static void setFree(ServerPlayer player, String replacement) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        unbindMask(player);
        Proxy.release(player, data, now);
        data.ending = Ending.SET_FREE;
        Him.whisper(player, "...so " + replacement + " will wear it now.");
        Correspondence.later(player, 60, p -> Him.whisper(p, "go. i have no more use for you."));
        Correspondence.later(player, 120, p -> com.faceless.network.Net.send(p, new EndingPayload(Ending.SET_FREE.ordinal(), replacement)));
    }

    // ================================================================ undoing

    /** Undo whatever ending this player got. True if there was one. */
    public static boolean undo(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        Ending was = data.ending;
        if (was == Ending.NONE && data.erasedBackup == null) return false;
        long now = player.getServer().overworld().getGameTime();
        switch (was) {
            case KEPT -> {
                player.setGameMode(GameType.byId(data.killedFromMode == GameType.SPECTATOR.getId()
                        ? GameType.SURVIVAL.getId() : data.killedFromMode));
                PageManager.sendHome(player);
            }
            case PUT_ON_TREE -> {
                player.setGameMode(GameType.byId(data.killedFromMode == GameType.SPECTATOR.getId()
                        ? GameType.SURVIVAL.getId() : data.killedFromMode));
                if (data.treeBody != null && player.getServer().overworld().getEntity(data.treeBody) instanceof CorpseEntity body) body.discard();
                data.treeBody = null;
                PageManager.sendHome(player);
            }
            case BECOMING_HIS -> {
                unbindMask(player);
                Proxy.release(player, data, now);
                // and off their face (into their pack)
                ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
                if (head.is(ModItems.MASK.get())) {
                    player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                    give(player, head);
                }
            }
            default -> {}
        }
        if (data.erasedBackup != null) restoreErased(player, data); // (an ending from before)
        data.ending = Ending.NONE;
        data.endingPartner = "";
        data.escapes = Math.min(data.escapes, LAST_TRIP - 2); // (one more ordinary trip before the last one)
        if (data.nextPage == Long.MAX_VALUE) data.nextPage = -1;
        data.firstTick = now;
        data.nextSighting = -1;
        data.nextScare = -1;
        player.sendSystemMessage(Component.literal("Your ending was undone. The story goes on.")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return true;
    }

    /** Things taken by an ending from before (erased), given back. */
    private static void restoreErased(ServerPlayer player, HauntData data) {
        var registries = player.registryAccess();
        List<ItemStack> items = new ArrayList<>();
        for (String list : new String[] {"inventory", "ender"}) {
            ListTag tags = data.erasedBackup.getList(list, Tag.TAG_COMPOUND);
            for (int i = 0; i < tags.size(); i++) {
                ItemStack stack = ItemStack.parseOptional(registries, tags.getCompound(i));
                if (!stack.isEmpty()) items.add(stack);
            }
        }
        var ender = player.getEnderChestInventory();
        for (ItemStack stack : items) {
            if (player.getInventory().add(stack) && stack.isEmpty()) continue;
            for (int i = 0; i < ender.getContainerSize() && !stack.isEmpty(); i++) {
                if (ender.getItem(i).isEmpty()) {
                    ender.setItem(i, stack.copy());
                    stack.setCount(0);
                }
            }
            if (!stack.isEmpty()) player.drop(stack, false);
        }
        data.erasedBackup = null;
    }

    // ================================================================ every second

    public static void tick(ServerPlayer player, HauntData data, long now) {
        // On his tree means watching: a spectator until it's undone.
        if (data.ending == Ending.PUT_ON_TREE && !player.isSpectator()) player.setGameMode(GameType.SPECTATOR);
        // His mask stays on.
        if (data.ending == Ending.BECOMING_HIS && player.tickCount % 100 == 0 && !player.isSpectator()
                && !player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.MASK.get())) {
            bindMask(player);
            Him.whisper(player, "i said it stays on.");
        }
        if (player.tickCount % 100 == 0 && data.ending == Ending.PUT_ON_TREE) checkRescue(player, data);
    }

    /** A Totem of Undying put in their body, on his tree, by anyone: he gives them back. */
    private static void checkRescue(ServerPlayer player, HauntData data) {
        if (data.treeBody == null) return;
        ServerLevel overworld = player.getServer().overworld();
        if (!(overworld.getEntity(data.treeBody) instanceof CorpseEntity body)) return;
        for (int i = 0; i < body.items.getContainerSize(); i++) {
            if (body.items.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                body.items.removeItem(i, 1);
                overworld.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, body.getX(), body.getY() + 1, body.getZ(), 40, 0.4, 0.6, 0.4, 0.3);
                overworld.playSound(null, body.blockPosition(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8f, 0.7f);
                String name = player.getGameProfile().getName();
                player.getServer().getPlayerList().broadcastSystemMessage(Component.literal(
                        "someone asked for " + name + " back. fine.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
                undo(player);
                return;
            }
        }
    }

    // ================================================================ drawn as him (an admin playing him)

    /** Tells every client who is drawn as him now. */
    public static void syncFaceless(MinecraftServer server) {
        com.faceless.network.Net.sendToAll(server, new FacelessPlayersPayload(facelessPlayers(server)));
    }

    public static List<UUID> facelessPlayers(MinecraftServer server) {
        List<UUID> list = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (HimMode.active(p)) list.add(p.getUUID());
        return list;
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) syncFaceless(player.getServer());
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        player.getData(ModAttachments.HAUNT).forest.cornered = false;
        MinecraftServer server = player.getServer();
        server.execute(() -> syncFaceless(server));
    }

    private static final Map<UUID, Long> NEXT_STEP = new HashMap<>();

    /** Playing him: a short step forward through the air, only while no one is looking. */
    public static void step(ServerPlayer player) {
        if (!HimMode.active(player) || player.isSpectator()) return;
        long now = player.getServer().overworld().getGameTime();
        if (now < NEXT_STEP.getOrDefault(player.getUUID(), 0L)) return;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && !other.isSpectator() && other.distanceToSqr(player) < 96 * 96
                    && FacelessEntity.isLookedAtBy(other, player)) {
                player.displayClientMessage(Component.literal("someone is watching you.")
                        .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
                return;
            }
        }
        ServerLevel level = player.serverLevel();
        Vec3 dir = player.getViewVector(1f).multiply(1, 0, 1).normalize();
        for (double d = 14; d >= 6; d -= 2) {
            Vec3 to = player.position().add(dir.scale(d));
            BlockPos base = BlockPos.containing(to);
            for (int dy = 3; dy >= -4; dy--) {
                BlockPos feet = base.above(dy);
                if (level.getBlockState(feet.below()).isSolid() && level.getBlockState(feet).isAir()
                        && level.getBlockState(feet.above()).isAir()) {
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 15, 0.3, 0.6, 0.3, 0.01);
                    player.teleportTo(to.x, feet.getY(), to.z);
                    NEXT_STEP.put(player.getUUID(), now + 100);
                    return;
                }
            }
        }
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }
}
