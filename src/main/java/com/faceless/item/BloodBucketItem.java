package com.faceless.item;

import com.faceless.death.BloodWork;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * A bucket of blood: a full cauldron's worth. It doesn't pour out onto the ground (it isn't water): it only goes back
 * into a cauldron, or out under one of his marks as an offering.
 */
public class BloodBucketItem extends Item {
    public BloodBucketItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (BloodWork.hisSign(level.getBlockState(context.getClickedPos()))) {
            if (!level.isClientSide && context.getPlayer() instanceof ServerPlayer player) {
                BloodWork.offer(player, context.getHand(), context.getClickedPos(), 3);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && context.getPlayer() != null) {
            context.getPlayer().displayClientMessage(Component.literal("It's too thick to pour out. It goes back in a cauldron.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        }
        return InteractionResult.FAIL;
    }
}
