package com.faceless.haunt;

import com.faceless.block.FootprintsBlock;
import com.faceless.block.MissingPosterBlockEntity;
import com.faceless.block.WallDecalBlock;
import com.faceless.death.BodyLooks;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModItems;
import com.faceless.world.Backpacks;
import com.faceless.world.SpindlyTree;
import com.faceless.world.SpindlyTrees;
import com.faceless.world.SpindlyVictim;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Someone went missing out here, and you can follow where they went. A poster with their name on a tree. Boot prints
 * leading off into the woods, running. Their backpack, dropped, with what they carried and a page they wrote. More
 * prints. Pages nailed to a trunk. And at the end of it, one of his trees, with them on it.
 *
 * <p>Laid all at once, a little way from a player who's out in the woods, where they aren't looking. Everything goes
 * into empty air only; nothing that's there is touched.
 */
public final class MissingTrail {
    private MissingTrail() {}

    private static final String[][] PAGES = {
            {"it's been following me since the river.", "i can hear it when i stop walking."},
            {"i left the trail to get a better look.", "that was a mistake."},
            {"it doesn't move when i watch it.", "i can't watch it forever."},
            {"if you find this, don't go the way i went.", "go back the way you came."},
            {"i dropped the bag. too heavy.", "i think it wanted me to."},
            {"there's a tree ahead with no bark.", "i'm going to hide behind it."}};

    /** Now and then, for someone out in the trees a good way from home. */
    public static void tick(ServerPlayer player, HauntData data, long now, int stage) {
        if (stage < 1 || data.proxy || now < data.nextTrail) return;
        if (data.nextTrail == 0) {
            data.nextTrail = now + HauntData.DAY * 2;
            return;
        }
        data.nextTrail = now + 20 * 45; // (not here, not now: look again in a while)
        ServerLevel level = player.serverLevel();
        var biome = level.getBiome(player.blockPosition());
        if (!biome.is(BiomeTags.IS_FOREST) && !biome.is(BiomeTags.IS_TAIGA)) return;
        if (player.blockPosition().distSqr(PageManager.home(player)) < 60 * 60) return;
        if (lay(player, false) != null) data.nextTrail = now + HauntData.DAY * (4 + player.getRandom().nextInt(4)) * com.faceless.config.FacelessConfig.rarity();
    }

    /** Lays one starting near {@code player}: the missing person's name, or null if there's nowhere for it. */
    @Nullable
    public static String lay(ServerPlayer player, boolean forced) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) return null;
        RandomSource r = player.getRandom();
        for (int attempt = 0; attempt < 8; attempt++) {
            Vec3 way = forced && attempt == 0 ? player.getViewVector(1f).multiply(1, 0, 1).normalize() : Vec3.directionFromRotation(0, r.nextFloat() * 360f);
            Vec3 start = player.position().add(way.scale(forced ? 8 : 26 + r.nextInt(10)));
            // the four places along it: poster, backpack, nailed pages, his tree
            BlockPos[] at = new BlockPos[4];
            boolean ok = true;
            for (int i = 0; i < 4 && ok; i++) {
                Vec3 p = start.add(way.scale(i * (forced ? 14 : 22))).add(new Vec3(-way.z, 0, way.x).scale(i == 0 ? 0 : r.nextInt(7) - 3));
                BlockPos column = BlockPos.containing(p.x, player.getY(), p.z);
                if (!level.isLoaded(column)) {
                    ok = false;
                    break;
                }
                at[i] = new BlockPos(column.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ()), column.getZ());
                if (!level.getBlockState(at[i]).isAir() || !level.getFluidState(at[i].below()).isEmpty() || Math.abs(at[i].getY() - player.getBlockY()) > 14) ok = false;
            }
            if (!ok || (!forced && Torment.isInView(player, Vec3.atCenterOf(at[0])))) continue;
            // his tree first: without it there's nothing at the end of the trail
            SpindlyTree.Grown tree = null;
            for (int t = 0; t < 12 && tree == null; t++) {
                int x = at[3].getX() + (t == 0 ? 0 : r.nextInt(9) - 4), z = at[3].getZ() + (t == 0 ? 0 : r.nextInt(9) - 4);
                tree = SpindlyTree.grow(level, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), r, false);
            }
            if (tree == null) continue;
            List<String> taken = new ArrayList<>();
            for (ServerPlayer p : player.getServer().getPlayerList().getPlayers()) taken.add(p.getGameProfile().getName());
            String name = Strangers.name(r, taken);
            int skin = r.nextInt(Strangers.SKINS);
            SpindlyTrees.remember(level, tree.base());
            SpindlyVictim.dress(level, level, tree, r, BodyLooks.person("stranger:" + String.format("%02d", skin), false, name));
            at[3] = tree.base();
            poster(level, at[0], name, r);
            Backpacks.leave(level, at[1], Direction.getNearest(way.x, 0, way.z), things(name, r));
            nailed(level, at[2], r);
            for (int i = 0; i < 3; i++) prints(level, at[i], at[i + 1], r);
            com.faceless.ai.Events.note(player, "trail", "you left " + name + "'s trail for them to follow: a poster, a backpack, and " + name + " on your tree");
            return name;
        }
        return null;
    }

    /** What they were carrying. */
    static List<ItemStack> things(String name, RandomSource r) {
        List<ItemStack> out = new ArrayList<>();
        out.add(page(name, PAGES[r.nextInt(PAGES.length)]));
        out.add(new ItemStack(Items.BREAD, 1 + r.nextInt(4)));
        out.add(new ItemStack(Items.TORCH, 3 + r.nextInt(8)));
        if (r.nextBoolean()) out.add(new ItemStack(Items.COMPASS));
        if (r.nextBoolean()) out.add(new ItemStack(Items.MAP));
        if (r.nextInt(3) == 0) out.add(new ItemStack(ModItems.INCENSE.get(), 1 + r.nextInt(3)));
        if (r.nextInt(3) == 0) out.add(new ItemStack(ModBlocks.SALT.get(), 2 + r.nextInt(5)));
        if (r.nextInt(4) == 0) out.add(new ItemStack(Items.IRON_PICKAXE));
        if (r.nextInt(2) == 0) out.add(new ItemStack(Items.COOKED_BEEF, 1 + r.nextInt(3)));
        return out;
    }

    private static ItemStack page(String name, String[] lines) {
        ItemStack page = new ItemStack(Items.PAPER);
        page.set(DataComponents.CUSTOM_NAME, Component.literal(name + "'s page").withStyle(s -> s.withItalic(false)));
        List<Component> lore = new ArrayList<>();
        for (String line : lines) lore.add(Component.literal(line).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        page.set(DataComponents.LORE, new ItemLore(lore));
        return page;
    }

    /** MISSING, and their name: on a trunk (or anything solid) close to {@code near}. */
    private static void poster(ServerLevel level, BlockPos near, String name, RandomSource r) {
        BlockPos[] spot = wall(level, near, r);
        if (spot == null) return;
        Direction face = Direction.from3DDataValue(spot[1].getX());
        level.setBlock(spot[0], ModBlocks.MISSING_POSTER.get().defaultBlockState().setValue(WallDecalBlock.FACING, face), 3);
        if (level.getBlockEntity(spot[0]) instanceof MissingPosterBlockEntity poster) poster.setName(name);
    }

    private static void nailed(ServerLevel level, BlockPos near, RandomSource r) {
        BlockPos[] spot = wall(level, near, r);
        if (spot == null) return;
        level.setBlock(spot[0], ModBlocks.NAILED_PAGES.get().defaultBlockState().setValue(WallDecalBlock.FACING, Direction.from3DDataValue(spot[1].getX())), 3);
    }

    /** Somewhere to hang something near {@code near}, at eye height: {the air block, (which way it faces, 0, 0)}; a trunk if there is one. */
    @Nullable
    private static BlockPos[] wall(ServerLevel level, BlockPos near, RandomSource r) {
        BlockPos[] other = null;
        for (BlockPos p : BlockPos.withinManhattan(near.above(), 7, 2, 7)) {
            var state = level.getBlockState(p);
            boolean trunk = state.is(BlockTags.LOGS);
            if (!trunk && (other != null || !state.isSolidRender(level, p))) continue;
            for (Direction face : Direction.Plane.HORIZONTAL) {
                BlockPos at = p.relative(face);
                if (!level.getBlockState(at).isAir() || !WallDecalBlock.canHang(level, at, face)) continue;
                BlockPos[] found = {at.immutable(), new BlockPos(face.get3DDataValue(), 0, 0)};
                if (trunk) return found;
                other = found;
                break;
            }
        }
        return other;
    }

    /** Boot prints from {@code from} to {@code to}, running (far apart, and not every one of them took): on the ground, in empty air only. */
    private static void prints(ServerLevel level, BlockPos from, BlockPos to, RandomSource r) {
        Vec3 a = Vec3.atBottomCenterOf(from), way = Vec3.atBottomCenterOf(to).subtract(a).multiply(1, 0, 1);
        double far = way.length();
        if (far < 1) return;
        way = way.normalize();
        Direction facing = Direction.getNearest(way.x, 0, way.z);
        for (double d = 2.5; d < far - 2; d += 2.2 + r.nextDouble()) {
            if (r.nextInt(4) == 0) continue;
            Vec3 at = a.add(way.scale(d));
            int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
            BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                level.setBlock(p, ModBlocks.FOOTPRINTS.get().defaultBlockState().setValue(FootprintsBlock.FACING, facing), 3);
            }
        }
    }
}
