package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Trail ribbons (bright strips you tie on trees to find your way back). Every one a player ties is remembered; and
 * once the haunting's well on, now and then, while nobody's looking, he moves one: off its tree and onto another a
 * little way off, in some other direction. Follow your trail back and it leads you somewhere else.
 */
public final class Ribbons extends SavedData {
    private static final int MAX = 1024;
    private final List<BlockPos> tied = new ArrayList<>();

    private static final Map<UUID, Long> NEXT = new ConcurrentHashMap<>();

    public static Ribbons get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Ribbons::new, Ribbons::load, null), "ambientwoods_ribbons");
    }

    private static Ribbons load(CompoundTag tag, HolderLookup.Provider provider) {
        Ribbons r = new Ribbons();
        for (long l : tag.getLongArray("tied")) r.tied.add(BlockPos.of(l));
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        long[] l = new long[tied.size()];
        for (int i = 0; i < l.length; i++) l[i] = tied.get(i).asLong();
        tag.put("tied", new LongArrayTag(l));
        return tag;
    }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.getPlacedBlock().is(ModBlocks.TRAIL_RIBBON.get())) return;
        Ribbons r = get(level);
        if (r.tied.size() >= MAX) r.tied.remove(0);
        r.tied.add(event.getPos().immutable());
        r.setDirty();
    }

    /** Once a second, for each haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 2 || player.isSpectator()) return;
        long next = NEXT.computeIfAbsent(player.getUUID(), k -> now + gap(player.getRandom()));
        if (now < next) return;
        NEXT.put(player.getUUID(), now + gap(player.getRandom()));
        if (Dread.resting(data, now)) return;
        move(player);
    }

    private static long gap(RandomSource r) {
        return (long) (20 * (300 + r.nextInt(600))) * FacelessConfig.rarity() / 2;
    }

    /** Moves one of the ribbons near {@code player} that they can't see right now. True if one moved. */
    public static boolean move(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Ribbons r = get(level);
        RandomSource rand = player.getRandom();
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        List<BlockPos> near = new ArrayList<>();
        for (BlockPos p : new ArrayList<>(r.tied)) {
            if (p.distSqr(player.blockPosition()) > 64 * 64 || !level.isLoaded(p)) continue;
            if (!level.getBlockState(p).is(ModBlocks.TRAIL_RIBBON.get())) { // (taken down)
                r.tied.remove(p);
                r.setDirty();
                continue;
            }
            Vec3 to = Vec3.atCenterOf(p).subtract(eye);
            if (to.length() < 8 || to.normalize().dot(look) > 0.3) continue; // (not right by them, not where they're looking)
            near.add(p);
        }
        if (near.isEmpty()) return false;
        BlockPos from = near.get(rand.nextInt(near.size()));
        // another tree a little way off, some other way, a ribbon's worth of open air on one side of its trunk
        for (int tries = 0; tries < 40; tries++) {
            BlockPos trunk = from.offset(rand.nextInt(25) - 12, rand.nextInt(5) - 2, rand.nextInt(25) - 12);
            if (trunk.distSqr(from) < 25 || !level.isLoaded(trunk) || !level.getBlockState(trunk).is(BlockTags.LOGS)) continue;
            Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            BlockPos at = trunk.relative(side);
            if (!level.getBlockState(at).isAir()) continue;
            Vec3 to = Vec3.atCenterOf(at).subtract(eye);
            if (to.normalize().dot(look) > 0.3) continue;
            BlockState ribbon = ModBlocks.TRAIL_RIBBON.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, side);
            if (!ribbon.canSurvive(level, at)) continue;
            level.setBlock(from, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(at, ribbon, 3);
            r.tied.remove(from);
            r.tied.add(at.immutable());
            r.setDirty();
            com.faceless.ai.Events.note(player, "ribbons", "he moved one of the trail ribbons they tied, so the trail leads somewhere else");
            return true;
        }
        return false;
    }

    public static void forget(UUID player) {
        NEXT.remove(player);
    }
}
