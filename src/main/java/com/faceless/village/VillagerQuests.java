package com.faceless.village;

import com.faceless.haunt.HauntData;
import com.faceless.haunt.Him;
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

    public static final String FETCH = "fetch", LIGHTS = "lights", TOTEMS = "totems", MARKS = "marks", PAGES = "pages", BELL = "bell",
            ANIMALS = "animals", GOLEM = "golem";

    /** Something he wants: the item, how many (min..max), and how to say it. */
    private record Want(Item item, int min, int max, String plural) {}

    private static final Want[] WANTS = {
            new Want(Items.PAPER, 6, 10, "sheets of paper"), new Want(Items.INK_SAC, 3, 5, "ink sacs"),
            new Want(Items.BONE, 6, 10, "bones"), new Want(Items.SPIDER_EYE, 2, 4, "spider eyes"),
            new Want(Items.STRING, 5, 8, "pieces of string"), new Want(Items.POPPY, 4, 6, "poppies"),
            new Want(Items.RED_MUSHROOM, 3, 5, "red mushrooms"), new Want(Items.ROTTEN_FLESH, 8, 12, "pieces of rotten flesh"),
            new Want(Items.CANDLE, 2, 4, "candles"), new Want(Items.FEATHER, 5, 8, "feathers"),
            new Want(Items.CHARCOAL, 6, 10, "lumps of charcoal"), new Want(Items.STICK, 16, 24, "sticks"),
            new Want(Items.WHITE_WOOL, 3, 5, "blocks of white wool"), new Want(Items.COBWEB, 2, 3, "cobwebs"),
            new Want(Items.SWEET_BERRIES, 6, 10, "sweet berries"), new Want(Items.LEATHER, 3, 5, "pieces of leather")};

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
        if (busy(d)) return remind(d);
        RandomSource r = p.getRandom();
        Offer o;
        String line;
        BlockPos center = Villagers.center(v);
        // what he might want done: things to bring, and things to do in the village (its golem only if it has one)
        java.util.List<String> kinds = new java.util.ArrayList<>(java.util.List.of(FETCH, FETCH, LIGHTS, TOTEMS, MARKS, PAGES, BELL, ANIMALS));
        if (!p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.IronGolem.class,
                new net.minecraft.world.phys.AABB(center).inflate(64), g -> !g.isPlayerCreated()).isEmpty()) kinds.add(GOLEM);
        String kind = kinds.get(r.nextInt(kinds.size()));
        if (FETCH.equals(kind)) {
            Want w = WANTS[r.nextInt(WANTS.length)];
            int count = w.min() + r.nextInt(w.max() - w.min() + 1);
            o = new Offer(FETCH, BuiltInRegistries.ITEM.getKey(w.item()).toString(), count, v.getUUID(), s.name, center);
            line = pick(VillagerLines.OFFER_FETCH, r).replace("{count}", Integer.toString(count)).replace("{item}", w.plural());
        } else {
            int count = switch (kind) {
                case LIGHTS -> 4 + r.nextInt(4);
                case TOTEMS -> 3 + r.nextInt(3);
                case MARKS -> 4 + r.nextInt(3);
                case PAGES -> 3 + r.nextInt(3);
                case BELL -> 3 + r.nextInt(3);
                case ANIMALS -> 2 + r.nextInt(3);
                default -> 1;
            };
            o = new Offer(kind, "", count, v.getUUID(), s.name, center);
            line = pick(offerLines(kind), r).replace("{count}", Integer.toString(count));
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
        if (LIGHTS.equals(o.type()) || BELL.equals(o.type())) {
            long t = p.serverLevel().getDayTime() % 24000;
            d.vqDeadline = now + Math.floorMod(23000 - t, 24000); // dawn
        } else {
            d.vqDeadline = now + HauntData.DAY * 3;
        }
        // what they'll need for it, from under the villager's robe
        switch (o.type()) {
            case TOTEMS -> give(p, new ItemStack(com.faceless.registry.ModBlocks.STICK_TOTEM.get().asItem(), o.count()));
            case PAGES -> give(p, new ItemStack(com.faceless.registry.ModBlocks.NAILED_PAGES.get().asItem(), o.count()));
            case MARKS -> {
                if (!p.getInventory().hasAnyMatching(st -> st.is(com.faceless.registry.ModItems.CHARCOAL.get()))) {
                    give(p, new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get()));
                }
            }
            default -> { }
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
        Him.add(p, 3, "he noticed your work.");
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
        Him.add(p, -3, "he waited.");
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
        did(p, LIGHTS, event.getPos(), true);
    }

    // ================================================================ things done in the village

    private static String[] offerLines(String kind) {
        return switch (kind) {
            case LIGHTS -> VillagerLines.OFFER_LIGHTS;
            case TOTEMS -> VillagerLines.OFFER_TOTEMS;
            case MARKS -> VillagerLines.OFFER_MARKS;
            case PAGES -> VillagerLines.OFFER_PAGES;
            case BELL -> VillagerLines.OFFER_BELL;
            case ANIMALS -> VillagerLines.OFFER_ANIMALS;
            default -> VillagerLines.OFFER_GOLEM;
        };
    }

    /** Asked again while there's still work: what it was, and how far along. */
    private static String remind(HauntData d) {
        String left = Integer.toString(Math.max(1, d.vqCount - d.vqProgress));
        return switch (d.vqType) {
            case FETCH -> "You still owe him " + d.vqCount + " " + (item(d) == null ? "things" : plural(item(d))) + ". Bring them to "
                    + (d.vqFromName.isEmpty() ? "the one who asked" : d.vqFromName) + ".";
            case LIGHTS -> left + " more of their lights. Before dawn.";
            case TOTEMS -> left + " more of his figures, stood up among their houses.";
            case MARKS -> left + " more of his marks, on their walls.";
            case PAGES -> left + " more of his pages, nailed up where they'll see.";
            case BELL -> "Ring their bell. " + left + " more. Tonight.";
            case ANIMALS -> left + " more of their animals.";
            case GOLEM -> "Their iron guard still stands.";
            default -> "You already have work. Finish it first.";
        };
    }

    /** (The admin panel.) Sets how much of their villager job is done; the full amount finishes it, reward and all. */
    public static void adminProgress(ServerPlayer p, int n) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (d.vqType.isEmpty()) return;
        if (n < d.vqCount || d.vqCenter == null) {
            d.vqProgress = Math.max(0, Math.min(d.vqCount, n));
            return;
        }
        d.vqProgress = d.vqCount - 1;
        did(p, d.vqType, d.vqCenter, false);
    }

    /** One more of what {@code kind} asks for, done at {@code at}: counted if that's their work and it's in that village. */
    private static void did(ServerPlayer p, String kind, BlockPos at, boolean nightOnly) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!kind.equals(d.vqType) || d.vqCenter == null || p.level().dimension() != Level.OVERWORLD) return;
        if (nightOnly && !Villagers.night(p.serverLevel())) return;
        if (d.vqCenter.distSqr(at) > 96 * 96) return;
        d.vqProgress++;
        if (d.vqProgress < d.vqCount) {
            com.faceless.config.FacelessConfig.hint(p, Component.literal("(" + d.vqProgress + " of " + d.vqCount + ")").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        String who = d.vqFromName.isEmpty() ? "someone" : d.vqFromName;
        String[] lines = LIGHTS.equals(kind) ? VillagerLines.LIGHTS_DONE : VillagerLines.WORK_DONE;
        reward(p, d);
        p.sendSystemMessage(Component.literal("<" + who + "> ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(pick(lines, p.getRandom())).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
    }

    /** His stick figures stood up, or his pages nailed up, in the village. */
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockState placed = event.getPlacedBlock();
        if (placed.is(com.faceless.registry.ModBlocks.STICK_TOTEM.get())) did(p, TOTEMS, event.getPos(), false);
        else if (placed.is(com.faceless.registry.ModBlocks.NAILED_PAGES.get())) did(p, PAGES, event.getPos(), false);
    }

    /** His mark, drawn with charcoal. */
    public static void onMark(ServerPlayer p, BlockPos at) {
        did(p, MARKS, at, false);
    }

    /** The village bell, rung in the night. */
    public static void onUseBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof net.minecraft.world.level.block.BellBlock) {
            did(p, BELL, event.getPos(), true);
        }
    }

    /** One of the village's animals killed, or its iron guard. */
    public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        var dead = event.getEntity();
        if (dead instanceof net.minecraft.world.entity.animal.IronGolem) did(p, GOLEM, dead.blockPosition(), false);
        else if (dead instanceof net.minecraft.world.entity.animal.Animal) did(p, ANIMALS, dead.blockPosition(), false);
    }

    static String pick(String[] lines, RandomSource r) {
        return lines[r.nextInt(lines.length)];
    }
}
