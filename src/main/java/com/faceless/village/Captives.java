package com.faceless.village;

import com.faceless.entity.ProxyEntity;
import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Someone the proxies have taken, kept in a cage of fence posts at their camp. Deal with the proxies, then open the
 * cage (use them): they thank you, give you what they have, and the villages hear about it.
 */
public final class Captives {
    private Captives() {}

    public static final String TAG = "faceless_captive";
    private static final String[] PLEAS = {"Please... please let me out.", "Are they gone? Are they really gone?",
            "Don't let them see you.", "They feed me at dusk. They're keeping me for him.", "Help me. Please."};

    @Nullable
    public static Villager make(ServerLevel level, BlockPos at) {
        Villager v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (v == null) return null;
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0f);
        v.setNoAi(true);
        v.setPersistenceRequired();
        v.addTag(TAG);
        Villagers.ordinary(v, level.getRandom().nextInt()); // (one of the taken, never one of his)
        return v;
    }

    public static boolean is(Villager v) {
        return v.getTags().contains(TAG);
    }

    /** Using a captive: out of the cage, if nobody's left to stop you. */
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Villager v) || !is(v) || !(event.getEntity() instanceof ServerPlayer p)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        VillagerSoul s = Villagers.soul(v);
        ServerLevel level = p.serverLevel();
        int left = level.getEntitiesOfClass(ProxyEntity.class, v.getBoundingBox().inflate(16), ProxyEntity::isAlive).size();
        if (left > 0) {
            p.displayClientMessage(Component.literal(s.name + ": \"They're still here (" + left + "). They'll kill us both. Please, get rid of them first.\"")
                    .withStyle(ChatFormatting.GRAY), false);
            return;
        }
        free(p, v, s);
    }

    static void free(ServerPlayer p, Villager v, VillagerSoul s) {
        ServerLevel level = p.serverLevel();
        // the side of the cage facing you comes away
        BlockPos at = v.blockPosition();
        net.minecraft.core.Direction side = net.minecraft.core.Direction.getNearest(p.getX() - v.getX(), 0, p.getZ() - v.getZ());
        for (int h = 0; h <= 1; h++) {
            BlockPos q = at.relative(side).above(h);
            if (level.getBlockState(q).is(Blocks.SPRUCE_FENCE)) level.destroyBlock(q, false);
        }
        level.playSound(null, at, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1f, 0.9f);
        v.removeTag(TAG);
        v.setNoAi(false);
        p.displayClientMessage(Component.literal(s.name + ": \"Thank you... thank you. Take this, it's all I have. I'm going home. I'll tell them what you did.\"")
                .withStyle(ChatFormatting.GRAY), false);
        ItemStack reward = new ItemStack(Items.EMERALD, 4 + p.getRandom().nextInt(5));
        if (!p.getInventory().add(reward)) p.drop(reward, false);
        // the villages hear of it: they trust you more
        HauntData d = p.getData(ModAttachments.HAUNT);
        d.suspicion = Math.max(0, d.suspicion - 30);
        VillageRecords.get(level.getServer()).addFreed(new VillageRecords.Freed(s.name, p.getUUID(), p.getGameProfile().getName(),
                v.blockPosition(), level.getGameTime()));
        com.faceless.ai.Events.note(p, "freed_captive", "they freed " + s.name + " from your proxies' camp");
    }

    /** Now and then, a captive near a player begs. */
    public static void everySecond(ServerLevel level, Villager v) {
        if (!is(v) || level.getRandom().nextInt(30) != 0) return;
        for (ServerPlayer p : level.players()) {
            if (p.distanceTo(v) < 10) {
                p.displayClientMessage(Component.literal(Villagers.soul(v).name + ": \"" + PLEAS[level.getRandom().nextInt(PLEAS.length)] + "\"")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
                break;
            }
        }
    }
}
