package com.faceless.haunt;

import com.faceless.block.FootprintsBlock;
import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * He sets friends against each other. While someone's away from home, a few of their things go from a chest of theirs
 * into a chest at a friend's home, and muddy boot prints lead away from the one and up to the other. Nobody saw
 * anything. When the one who was robbed next speaks to him, he's happy to say where to look.
 *
 * <p>The things really are moved (nothing is made or lost). The prints only ever go on bare ground, into empty air.
 */
public final class Framing {
    private Framing() {}

    /** How far from their own home someone has to be before he'll go through it. */
    private static final double AWAY = 40;

    /** Now and then (a few times a week, with friends on), from the second stage of someone's haunting. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 2 || data.proxy || now < data.nextFraming) return;
        if (data.nextFraming == 0) {
            data.nextFraming = now + HauntData.DAY * 2;
            return;
        }
        data.nextFraming = now + 600; // (not possible just now: look again in half a minute)
        if (player.getRandom().nextInt(4) != 0) return;
        if (frame(player, null) != null) data.nextFraming = now + HauntData.DAY * (2 + player.getRandom().nextInt(3)) * com.faceless.config.FacelessConfig.rarity();
    }

    /**
     * Moves a few of {@code victim}'s things to a friend's ({@code onto}, or whoever he can): the friend's name, or
     * null if it can't be done now (nobody to blame, no chests, someone's there to see).
     */
    @Nullable
    public static String frame(ServerPlayer victim, @Nullable ServerPlayer onto) {
        ServerLevel level = victim.serverLevel();
        if (level.dimension() != Level.OVERWORLD) return null;
        BlockPos home = PageManager.home(victim);
        if (onto == null && victim.blockPosition().distSqr(home) < AWAY * AWAY) return null; // (they'd see)
        RandomSource r = victim.getRandom();
        List<ServerPlayer> friends = new ArrayList<>();
        for (ServerPlayer p : victim.getServer().getPlayerList().getPlayers()) {
            if (p == victim || p.isSpectator() || p.level() != level) continue;
            if (onto != null ? p == onto : PageManager.home(p).distSqr(home) > 24 * 24) friends.add(p);
        }
        if (friends.isEmpty()) return null;
        ServerPlayer friend = friends.get(r.nextInt(friends.size()));
        BlockPos theirHome = PageManager.home(friend);
        Chest from = chest(level, home, true, r), to = chest(level, theirHome, false, r);
        if (from == null || to == null || from.pos.equals(to.pos)) return null;
        // nobody standing by either one (unless an admin's asked for it)
        if (onto == null) {
            for (ServerPlayer p : level.players()) {
                if (p.blockPosition().distSqr(from.pos) < 12 * 12 || p.blockPosition().distSqr(to.pos) < 12 * 12) return null;
            }
        }
        // one to three of what's in there, whichever they are (every slot looked at, in no particular order)
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < from.box.getContainerSize(); i++) slots.add(i);
        java.util.Collections.shuffle(slots, new java.util.Random(r.nextLong()));
        int moved = 0, want = 1 + r.nextInt(3);
        for (int slot : slots) {
            if (moved >= want) break;
            ItemStack stack = from.box.getItem(slot);
            if (stack.isEmpty()) continue;
            int free = -1;
            for (int k = 0; k < to.box.getContainerSize() && free < 0; k++) if (to.box.getItem(k).isEmpty()) free = k;
            if (free < 0) break;
            to.box.setItem(free, stack.copy());
            from.box.setItem(slot, ItemStack.EMPTY);
            moved++;
        }
        if (moved == 0) return null;
        from.box.setChanged();
        to.box.setChanged();
        // boot prints: away from the one chest toward the friend's place, and up to the other
        Vec3 way = Vec3.atCenterOf(to.pos).subtract(Vec3.atCenterOf(from.pos)).multiply(1, 0, 1).normalize();
        prints(level, from.pos, way, 7, false);
        prints(level, to.pos, way.scale(-1), 6, true);
        String name = friend.getGameProfile().getName();
        victim.getData(com.faceless.registry.ModAttachments.HAUNT).framed = name;
        com.faceless.ai.Events.note(victim, "framed", "you moved their things into " + name + "'s chest and left boot prints between them");
        com.faceless.ai.Events.note(friend, "framing", "you put " + victim.getGameProfile().getName() + "'s things in their chest, to be found there");
        return name;
    }

    private record Chest(BlockPos pos, Container box) {}

    /** A chest or barrel near {@code home}: with something in it ({@code full}), or with room for more. */
    @Nullable
    private static Chest chest(ServerLevel level, BlockPos home, boolean full, RandomSource r) {
        if (!level.isLoaded(home)) return null;
        List<Chest> found = new ArrayList<>();
        for (BlockPos p : BlockPos.withinManhattan(home, 12, 5, 12)) {
            BlockState state = level.getBlockState(p);
            if (!state.is(Blocks.CHEST) && !state.is(Blocks.BARREL) && !state.is(Blocks.TRAPPED_CHEST)) continue;
            if (!(level.getBlockEntity(p) instanceof Container box)) continue;
            int filled = 0;
            for (int i = 0; i < box.getContainerSize(); i++) if (!box.getItem(i).isEmpty()) filled++;
            if (full ? filled > 0 : filled < box.getContainerSize()) found.add(new Chest(p.immutable(), box));
        }
        return found.isEmpty() ? null : found.get(r.nextInt(found.size()));
    }

    /** A line of prints from beside {@code start} along {@code way} (or, {@code arriving}, coming in to it): on the ground, in empty air only. */
    private static void prints(ServerLevel level, BlockPos start, Vec3 way, int steps, boolean arriving) {
        Direction facing = Direction.getNearest(arriving ? -way.x : way.x, 0, arriving ? -way.z : way.z);
        for (int i = 1; i <= steps; i++) {
            Vec3 at = Vec3.atCenterOf(start).add(way.scale(i * 1.8));
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos((int) Math.floor(at.x), start.getY() + 2, (int) Math.floor(at.z));
            for (int down = 0; down < 5; down++, p.move(Direction.DOWN)) {
                if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                    level.setBlock(p, ModBlocks.FOOTPRINTS.get().defaultBlockState().setValue(FootprintsBlock.FACING, facing), 3);
                    break;
                }
                if (!level.getBlockState(p).isAir()) continue; // (something's in the way here: look lower)
            }
        }
    }

    /** When they next talk to him after it: he tells them where to look. (Once.) */
    @Nullable
    public static String hint(HauntData data, RandomSource r) {
        if (data.framed.isEmpty()) return null;
        String who = data.framed.toLowerCase(java.util.Locale.ROOT);
        data.framed = "";
        return switch (r.nextInt(3)) {
            case 0 -> "something's missing from your chest. look in " + who + "'s.";
            case 1 -> "i saw who went through your things. ask " + who + ".";
            default -> who + " was in your house while you were out.";
        };
    }
}
