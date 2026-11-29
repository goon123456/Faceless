package com.faceless.village;

import com.faceless.haunt.HauntData;
import com.faceless.haunt.Romance;
import com.faceless.registry.ModAttachments;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Work one of his villagers gives you, at night at the edge of the village: fetch things for him, or
 * put out the village's lights before dawn. Doing it pleases him (and pays); failing, he remembers.
 */
public final class VillagerQuests {
    private VillagerQuests() {}

    public static final String FETCH = "fetch", LIGHTS = "lights";

    /** Something he wants: the item, how many (min..max), and how to say it. */
    private record Want(Item item, int min, int max, String plural) {}

    private static final Want[] WANTS = {
            new Want(Items.PAPER, 6, 10, "sheets of paper"), new Want(Items.INK_SAC, 3, 5, "ink sacs"),
            new Want(Items.BONE, 6, 10, "bones"), new Want(Items.SPIDER_EYE, 2, 4, "spider eyes"),
            new Want(Items.STRING, 5, 8, "pieces of string"), new Want(Items.POPPY, 4, 6, "poppies"),
            new Want(Items.RED_MUSHROOM, 3, 5, "red mushrooms"), new Want(Items.ROTTEN_FLESH, 8, 12, "pieces of rotten flesh"),
            new Want(Items.CANDLE, 2, 4, "candles"), new Want(Items.FEATHER, 5, 8, "feathers")};

    /** An offer made, waiting for "I'll do it" or "No". */
    private record Offer(String type, String item, int count, UUID from, String fromName, BlockPos center) {}

    private static final Map<UUID, Offer> OFFERS = new ConcurrentHashMap<>();

    public static boolean busy(HauntData d) {
        return !d.vqType.isEmpty();
    }

    /** Has work from this villager that's delivered by hand (and they're the one to bring it to). */
    public static boolean owesFetch(HauntData d, Villager v) {
        return FETCH.equals(d.vqType) && v.getUUID().equals(d.vqFrom);
    }

    /** "What does he want?": the offer, in their words. {@code null} if there's already work (see ALREADY). */
    @Nullable
    static String offer(ServerPlayer p, Villager v, VillagerSoul s) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (busy(d)) return null;
        RandomSource r = p.getRandom();
        Offer o;
        String line;
        if (r.nextBoolean()) {
            Want w = WANTS[r.nextInt(WANTS.length)];
            int count = w.min() + r.nextInt(w.max() - w.min() + 1);
            o = new Offer(FETCH, BuiltInRegistries.ITEM.getKey(w.item()).toString(), count, v.getUUID(), s.name, Villagers.center(v));
            line = pick(VillagerLines.OFFER_FETCH, r).replace("{count}", Integer.toString(count)).replace("{item}", w.plural());
        } else {
            int count = 4 + r.nextInt(4);
            o = new Offer(LIGHTS, "", count, v.getUUID(), s.name, Villagers.center(v));
            line = pick(VillagerLines.OFFER_LIGHTS, r).replace("{count}", Integer.toString(count));
        }
        OFFERS.put(p.getUUID(), o);
        return line;
    }

    static boolean offered(ServerPlayer p) {
        return OFFERS.containsKey(p.getUUID());
    }

    static String accept(ServerPlayer p) {
        Offer o = OFFERS.remove(p.getUUID());
        HauntData d = p.getData(ModAttachments.HAUNT);
        RandomSource r = p.getRandom();
        if (o == null || busy(d)) return pick(VillagerLines.ALREADY, r);
        long now = p.getServer().overworld().getGameTime();
        d.vqType = o.type();
        d.vqItem = o.item();
        d.vqCount = o.count();
        d.vqProgress = 0;
        d.vqFrom = o.from();
        d.vqFromName = o.fromName();
        d.vqCenter = o.center();
        if (LIGHTS.equals(o.type())) {
            long t = p.serverLevel().getDayTime() % 24000;
            d.vqDeadline = now + Math.floorMod(23000 - t, 24000); // dawn
        } else {
            d.vqDeadline = now + HauntData.DAY * 3;
        }
        return pick(VillagerLines.ACCEPT, r);
    }

    static String decline(ServerPlayer p) {
        OFFERS.remove(p.getUUID());
        return pick(VillagerLines.DECLINE, p.getRandom());
    }

    /** Hand over what he asked for (they take it all, or nothing). */
    static String deliver(ServerPlayer p, Villager v) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        RandomSource r = p.getRandom();
        Item item = item(d);
        if (!owesFetch(d, v) || item == null) return pick(VillagerLines.ALREADY, r);
        int have = p.getInventory().countItem(item);
        if (have < d.vqCount) {
            return pick(VillagerLines.NOT_ENOUGH, r).replace("{count}", Integer.toString(d.vqCount)).replace("{item}", plural(item));
        }
        int left = d.vqCount;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(item)) {
                int take = Math.min(left, st.getCount());
                st.shrink(take);
                left -= take;
            }
        }
        reward(p, d);
        return pick(VillagerLines.DELIVERED, r);
    }

    @Nullable
    private static Item item(HauntData d) {
        ResourceLocation id = ResourceLocation.tryParse(d.vqItem);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        return BuiltInRegistries.ITEM.get(id);
    }

    private static String plural(Item item) {
        for (Want w : WANTS) if (w.item() == item) return w.plural();
        return item.getDescription().getString().toLowerCase(java.util.Locale.ROOT);
    }

    /** He pays: emeralds, sometimes something stranger; and he notices. */
    static void reward(ServerPlayer p, HauntData d) {
        RandomSource r = p.getRandom();
        d.vqDone++;
        clear(d);
        Romance.add(p, 3, "he noticed your work.");
        give(p, new ItemStack(Items.EMERALD, 4 + r.nextInt(7)));
        if (r.nextFloat() < 0.3f) {
            ItemStack[] extras = {new ItemStack(Items.ENDER_PEARL), new ItemStack(Items.MUSIC_DISC_11), new ItemStack(Items.NAME_TAG),
                    new ItemStack(Items.EXPERIENCE_BOTTLE, 3), new ItemStack(Items.GOLDEN_CARROT, 3)};
            give(p, extras[r.nextInt(extras.length)]);
        }
        com.faceless.ai.Events.note(p, "village_work", "they did work for one of your villagers");
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    static void clear(HauntData d) {
        d.vqType = "";
        d.vqItem = "";
        d.vqCount = d.vqProgress = 0;
        d.vqDeadline = 0;
        d.vqFrom = null;
        d.vqFromName = "";
        d.vqCenter = null;
    }

    /** Every second: too late? */
    static void tick(ServerPlayer p, HauntData d, long now) {
        if (!busy(d) || now < d.vqDeadline) return;
        clear(d);
        Romance.add(p, -3, "he waited.");
    }

    /** Putting out the lights: a lamp, torch or lantern broken in that village at night. */
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || !(event.getLevel() instanceof ServerLevel level)) return;
        if (level.dimension() != Level.OVERWORLD) return;
        BlockState state = event.getState();
        if (state.getLightEmission(level, event.getPos()) < 10) return;
        HauntData d = p.getData(ModAttachments.HAUNT);
        boolean inVillage = level.isCloseToVillage(event.getPos(), 2);
        // His proxies putting out lights in a village, seen by a villager: people talk.
        if (d.proxy && inVillage && !level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(16), v -> v.hasLineOfSight(p)).isEmpty()) {
            d.suspicion = Math.min(100, d.suspicion + 4);
        }
        if (!LIGHTS.equals(d.vqType) || d.vqCenter == null || !Villagers.night(level)) return;
        if (d.vqCenter.distSqr(event.getPos()) > 96 * 96) return;
        d.vqProgress++;
        if (d.vqProgress >= d.vqCount) {
            String who = d.vqFromName.isEmpty() ? "someone" : d.vqFromName;
            reward(p, d);
            p.sendSystemMessage(Component.literal("<" + who + "> ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(pick(VillagerLines.LIGHTS_DONE, p.getRandom())).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
        }
    }

    static String pick(String[] lines, RandomSource r) {
        return lines[r.nextInt(lines.length)];
    }
}
