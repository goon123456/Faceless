package com.faceless.item;

import com.faceless.block.MarkBlock;
import com.faceless.block.MarkDesign;
import com.faceless.block.WallDecalBlock;
import com.faceless.haunt.Proxy;
import com.faceless.registry.ModBlocks;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * A stick of charcoal. Right-click the side of a tree or a wall to draw a mark. Sneak + right-click
 * to switch which mark: the crossed circle, tally marks, the figure, written warnings, an eye, a spiral...
 */
public class CharcoalItem extends Item {
    public CharcoalItem(Properties properties) {
        super(properties);
    }

    public static MarkDesign design(ItemStack stack) {
        return MarkDesign.byIndex(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("design"));
    }

    public static void setDesign(ItemStack stack, MarkDesign design) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putInt("design", design.ordinal());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /** Sneaking: the next design. */
    private static void cycle(Player player, ItemStack stack) {
        MarkDesign next = design(stack).next();
        setDesign(stack, next);
        player.displayClientMessage(Component.translatable(next.translationKey()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.4f, 1.6f);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isShiftKeyDown()) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) cycle(player, stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        Level level = context.getLevel();
        if (player != null && player.isShiftKeyDown()) {
            if (!level.isClientSide) cycle(player, stack);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal()) return InteractionResult.PASS;
        BlockPos wall = context.getClickedPos();
        BlockPos at = wall.relative(face);
        // Only ever drawn into empty air, never over anything.
        if (!level.getBlockState(at).isAir() || !WallDecalBlock.canHang(level, at, face)) return InteractionResult.FAIL;
        if (!level.isClientSide) {
            boolean onTree = level.getBlockState(wall).is(BlockTags.LOGS);
            level.setBlock(at, MarkBlock.of(ModBlocks.HIS_MARK.get(), face, design(stack)), Block.UPDATE_ALL);
            level.playSound(null, at, SoundEvents.GRAVEL_HIT, SoundSource.PLAYERS, 0.6f, 1.4f);
            if (player instanceof ServerPlayer sp) {
                stack.hurtAndBreak(1, sp, EquipmentSlot.MAINHAND);
                Proxy.onMark(sp, at, onTree);
                com.faceless.village.VillagerQuests.onMark(sp, at);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(design(stack).translationKey()).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
