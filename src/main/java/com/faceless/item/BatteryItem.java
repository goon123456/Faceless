package com.faceless.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A battery for the flashlight. Use it and the flashlight in your other hand (or, failing that, the flattest one you're
 * carrying) gets fresh batteries: full again. Found in camps, lookouts and the radio shack, or made.
 */
public class BatteryItem extends Item {
    public BatteryItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack battery = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(battery);
        ItemStack target = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!(target.getItem() instanceof FlashlightItem) || target.getDamageValue() == 0) {
            target = ItemStack.EMPTY;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack s = player.getInventory().getItem(i);
                if (s.getItem() instanceof FlashlightItem && s.getDamageValue() > target.getDamageValue()) target = s;
            }
        }
        if (target.isEmpty() || target.getDamageValue() == 0) {
            player.displayClientMessage(Component.translatable("item.faceless.battery.full").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(battery);
        }
        target.setDamageValue(0);
        if (!player.getAbilities().instabuild) battery.shrink(1);
        level.playSound(null, player.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.5f, 1.8f);
        player.displayClientMessage(Component.translatable("item.faceless.battery.used").withStyle(ChatFormatting.GRAY), true);
        return InteractionResultHolder.consume(battery);
    }
}
