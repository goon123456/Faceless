package com.faceless.haunt;

import com.faceless.ai.FacelessAI;
import com.faceless.config.FacelessConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * You walk up to a chest or a barrel, about to open it, and he gets there first: inside, a book in his
 * hand, about you. What's in this chest, where you sleep, how many times you've died, who you were with.
 * Cold, or threatening when he hates you; written fresh when the AI is set up.
 */
public final class Notes {
    private Notes() {}

    /** Per player: what they've been eyeing, for how long, and when he may write again. */
    private static final Map<UUID, BlockPos> EYEING = new HashMap<>();
    private static final Map<UUID, Integer> EYED_FOR = new HashMap<>();
    private static final Map<UUID, Long> NEXT = new HashMap<>();

    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        if (stage < 1 || now % 4 != 0) return;
        UUID id = player.getUUID();
        if (now < NEXT.getOrDefault(id, 0L)) return;
        if (player.containerMenu != player.inventoryMenu) {
            EYEING.remove(id);
            return;
        }
        BlockPos target = eyedContainer(player);
        if (target == null || !target.equals(EYEING.get(id))) {
            EYEING.put(id, target);
            EYED_FOR.put(id, 0);
            return;
        }
        int eyed = EYED_FOR.merge(id, 1, Integer::sum);
        if (eyed != 3) return; // walking up to it, looking right at it, for a moment: about to open it
        RandomSource r = player.getRandom();
        if (r.nextFloat() > 0.3f) {
            NEXT.put(id, now + 20L * 30); // not this one; maybe a later one
            return;
        }
        NEXT.put(id, now + (20L * 60 * (15 + r.nextInt(15))) * FacelessConfig.rarity());
        slipIn(player, target);
    }

    /** /faceless note: the next container you look at gets one now. */
    public static boolean forceNext(ServerPlayer player) {
        BlockPos target = eyedContainer(player);
        if (target == null) return false;
        slipIn(player, target);
        return true;
    }

    /**
     * An admin's words, in a book in a chest or barrel near them (the one they're looking at if any).
     * False if there's none within a few blocks with room in it.
     */
    public static boolean slipCustom(ServerPlayer player, String text) {
        BlockPos target = eyedContainer(player);
        if (target == null) {
            double best = Double.MAX_VALUE;
            BlockPos at = player.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-6, -3, -6), at.offset(6, 3, 6))) {
                BlockEntity be = player.level().getBlockEntity(p);
                if ((be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) && p.distSqr(at) < best) {
                    best = p.distSqr(at);
                    target = p.immutable();
                }
            }
        }
        if (target == null || !(player.level().getBlockEntity(target) instanceof Container box)) return false;
        boolean room = false;
        for (int i = 0; i < box.getContainerSize() && !room; i++) room = box.getItem(i).isEmpty();
        if (!room) return false;
        place(player, target, text);
        return true;
    }

    /** A chest or barrel within a few steps, right under the crosshair. */
    private static BlockPos eyedContainer(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(player.getViewVector(1f).scale(4.5)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockEntity be = player.level().getBlockEntity(hit.getBlockPos());
        return be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity ? hit.getBlockPos() : null;
    }

    private static void slipIn(ServerPlayer player, BlockPos pos) {
        String facts = observe(player, pos);
        Him.Tier tier = Him.tier(player);
        FacelessAI.compose(player, FacelessAI.Channel.NOTE,
                "Things you noticed about them (use one or two, plainly, so they know you've been watching):\n" + facts,
                () -> written(player, pos, tier),
                text -> place(player, pos, text));
    }

    /** Into a free slot, if they haven't opened it in the meantime. */
    private static void place(ServerPlayer player, BlockPos pos, String text) {
        if (!(player.level().getBlockEntity(pos) instanceof Container box)) return;
        AbstractContainerMenu open = player.containerMenu;
        if (open instanceof ChestMenu chest && chest.getContainer() == box) return; // too late: they'd see it appear
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < box.getContainerSize(); i++) if (box.getItem(i).isEmpty()) free.add(i);
        if (free.isEmpty()) return;
        box.setItem(free.get(player.getRandom().nextInt(free.size())), book(text));
        box.setChanged();
    }

    private static ItemStack book(String text) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        List<Filterable<Component>> pages = new ArrayList<>();
        for (String page : Him.splitPages(text, 220)) pages.add(Filterable.passThrough(Component.literal(page)));
        String title = "i saw you";
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), " ", 0, pages, true));
        book.set(DataComponents.CUSTOM_NAME, Component.literal(" " + title).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return book;
    }

    // ================================================================ what he noticed

    /** Plain facts, one per line, for the AI to choose from. */
    private static String observe(ServerPlayer player, BlockPos pos) {
        List<String> facts = new ArrayList<>();
        for (Fact f : facts(player, pos)) facts.add("- " + f.plain());
        return String.join("\n", facts);
    }

    /** One thing he knows: plainly (for the AI), and the way he'd say it. */
    private record Fact(String plain, String cold) {}

    private static List<Fact> facts(ServerPlayer player, BlockPos pos) {
        List<Fact> out = new ArrayList<>();
        // What's in this very chest.
        if (player.level().getBlockEntity(pos) instanceof Container box) {
            Map<Item, Integer> count = new HashMap<>();
            for (int i = 0; i < box.getContainerSize(); i++) {
                ItemStack s = box.getItem(i);
                if (!s.isEmpty() && !s.is(Items.WRITTEN_BOOK)) count.merge(s.getItem(), s.getCount(), Integer::sum);
            }
            count.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(e -> {
                int n = e.getValue();
                String item = plural(e.getKey().getDescription().getString().toLowerCase(), n);
                out.add(new Fact("this chest holds " + n + " " + item,
                        "you keep " + n + " " + item + " in here. i counted them. i'll know if one goes missing."));
            });
        }
        // Where they sleep.
        BlockPos bed = player.getRespawnPosition();
        if (bed != null) {
            out.add(new Fact("they sleep at " + bed.getX() + ", " + bed.getZ(),
                    "your bed is at " + bed.getX() + ", " + bed.getZ() + ". the window doesn't lock."));
        }
        var stats = player.getStats();
        int deaths = stats.getValue(Stats.CUSTOM.get(Stats.DEATHS));
        if (deaths > 0) {
            out.add(new Fact("they have died " + deaths + " times",
                    "you've died " + deaths + " times. i watched every one. i didn't help."));
        }
        int km = stats.getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM)) / 100000;
        if (km > 0) {
            out.add(new Fact("they have walked " + km + " km",
                    "you've walked " + km + " kilometers in this world. i was behind you for all of them."));
        }
        int sleepless = stats.getValue(Stats.CUSTOM.get(Stats.TIME_SINCE_REST)) / 24000;
        if (sleepless >= 2) {
            out.add(new Fact("they haven't slept in " + sleepless + " days",
                    "you haven't slept in " + sleepless + " days. good. stay awake."));
        }
        ItemStack held = player.getMainHandItem();
        if (!held.isEmpty()) {
            String item = held.getHoverName().getString().toLowerCase();
            out.add(new Fact("they are holding " + item,
                    "you're holding " + item + " right now. it won't help."));
        }
        ServerPlayer friend = null;
        double best = 64;
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.distanceTo(player) < best) {
                best = other.distanceTo(player);
                friend = other;
            }
        }
        if (friend != null) {
            String f = friend.getGameProfile().getName();
            out.add(new Fact(f + " is near them",
                    f + " is with you. i'd send them home before it gets dark."));
        }
        if (player.serverLevel().isRaining()) {
            out.add(new Fact("it's raining", "it's raining. you can't hear footsteps in the rain."));
        }
        if (out.isEmpty()) {
            out.add(new Fact("they are about to open this chest", "you were about to open this. i got here first."));
        }
        return out;
    }

    private static String plural(String item, int n) {
        if (n == 1 || item.endsWith("s")) return item;
        if (item.endsWith("x") || item.endsWith("sh") || item.endsWith("ch")) return item + "es";
        return item + "s";
    }

    /** His own words, without the AI: one or two things he knows, and a line to end on. */
    private static String written(ServerPlayer player, BlockPos pos, Him.Tier tier) {
        RandomSource r = player.getRandom();
        List<Fact> facts = new ArrayList<>(facts(player, pos));
        StringBuilder text = new StringBuilder();
        boolean hostile = tier == Him.Tier.HOSTILE;
        if (hostile) text.append("i know what you did.\n\n");
        int n = Math.min(facts.size(), 1 + r.nextInt(2));
        for (int i = 0; i < n; i++) {
            Fact f = facts.remove(r.nextInt(facts.size()));
            text.append(f.cold()).append("\n\n");
        }
        String[] ends = hostile
                ? new String[] {"you shouldn't have done that.", "not long now.", "run, if you like.", "i'm closer than you think."}
                : new String[] {"i'm always watching.", "close the lid. i'll still be here.", "you didn't see me. i saw you.", "don't look behind you."};
        text.append(ends[r.nextInt(ends.length)]);
        return text.toString();
    }
}
