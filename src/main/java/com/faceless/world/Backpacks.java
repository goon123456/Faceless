package com.faceless.world;

import com.faceless.Faceless;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Someone's backpack, left on the ground: a plain leather one from Sophisticated Backpacks (which this mod needs), with
 * their things still in it. Nothing here is compiled against that mod: the backpack is found by name, set down like any
 * block, and filled through the game's own item handlers. (If it can't be, a barrel is left in its place.)
 */
public final class Backpacks {
    private Backpacks() {}

    public static final ResourceLocation BACKPACK = ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", "backpack");

    /** Is {@code state} one of them (any kind)? */
    public static boolean is(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("sophisticatedbackpacks");
    }

    /** Sets one down at {@code pos} (which must be empty air), facing {@code facing}, holding {@code things}. False if nothing could be left there. */
    public static boolean leave(ServerLevel level, BlockPos pos, Direction facing, List<ItemStack> things) {
        if (!level.getBlockState(pos).isAir()) return false;
        Block block = BuiltInRegistries.BLOCK.get(BACKPACK);
        Item item = BuiltInRegistries.ITEM.get(BACKPACK);
        if (block != Blocks.AIR && item != Items.AIR) {
            try {
                BlockState state = block.defaultBlockState();
                for (var property : state.getProperties()) {
                    if (property instanceof DirectionProperty dir && dir.getPossibleValues().contains(facing)) state = state.setValue(dir, facing);
                }
                level.setBlock(pos, state, 3);
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) {
                    // (it has to be told which backpack it is, as it would be when a player sets theirs down)
                    be.getClass().getMethod("setBackpack", ItemStack.class).invoke(be, new ItemStack(item));
                    IItemHandler inside = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
                    if (inside == null) inside = (IItemHandler) be.getClass().getMethod("getExternalItemHandler", Direction.class).invoke(be, (Direction) null);
                    if (inside != null) {
                        for (ItemStack thing : things) {
                            ItemStack left = thing.copy();
                            for (int slot = 0; slot < inside.getSlots() && !left.isEmpty(); slot++) left = inside.insertItem(slot, left, false);
                        }
                        be.setChanged();
                        return true;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Faceless.LOGGER.warn("Couldn't leave a backpack at {} ({}); a barrel instead.", pos, e.toString());
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(pos, Blocks.BARREL.defaultBlockState(), 3);
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container barrel) {
            for (int i = 0; i < things.size() && i < barrel.getContainerSize(); i++) barrel.setItem(i, things.get(i).copy());
        }
        return true;
    }

    /** How many things are in the one at {@code pos} (0 if there isn't one, or it's empty). */
    public static int count(ServerLevel level, BlockPos pos) {
        IItemHandler inside = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null);
        int n = 0;
        if (inside != null) for (int i = 0; i < inside.getSlots(); i++) n += inside.getStackInSlot(i).getCount();
        return n;
    }
}
