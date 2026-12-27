package com.faceless.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;

/**
 * The only thing you are allowed to carry in the Dead Forest. Right-click to switch it on or off.
 * Its durability bar is the battery; the battery itself belongs to the player's forest run.
 */
public class FlashlightItem extends Item {
    public FlashlightItem(Properties properties) {
        super(properties);
    }

    public static boolean isLit(ItemStack stack) {
        if (!(stack.getItem() instanceof FlashlightItem)) return false;
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return data != null && data.value() == 1;
    }

    /** Its battery's flat. */
    public static boolean flat(ItemStack stack) {
        return stack.getDamageValue() >= stack.getMaxDamage() - 1;
    }

    /** "On" is stored as custom model data 1, which also switches the item to its lit texture. */
    public static void setOn(ItemStack stack, boolean on) {
        if (on) stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(1));
        else stack.remove(DataComponents.CUSTOM_MODEL_DATA);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            boolean on = !isLit(stack);
            // (out in the world, a flat battery won't light; in his forest the light has its own battery)
            if (on && flat(stack) && !com.faceless.haunt.DeadForest.isForest(level)) {
                level.playSound(null, player.blockPosition(), com.faceless.registry.ModSounds.FLASHLIGHT_OFF.get(), SoundSource.PLAYERS, 0.6f, 0.85f);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("item.faceless.flashlight.dead")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
                return InteractionResultHolder.fail(stack);
            }
            setOn(stack, on);
            level.playSound(null, player.blockPosition(),
                    on ? com.faceless.registry.ModSounds.FLASHLIGHT_ON.get() : com.faceless.registry.ModSounds.FLASHLIGHT_OFF.get(),
                    SoundSource.PLAYERS, 0.6f, 1f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Mirror the battery onto every flashlight's durability bar. */
    public static void showBattery(ServerPlayer player, int battery, int maxBattery) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!(stack.getItem() instanceof FlashlightItem)) continue;
            int damage = stack.getMaxDamage() - Math.round((float) stack.getMaxDamage() * battery / maxBattery);
            damage = Math.max(0, Math.min(stack.getMaxDamage() - 1, damage));
            if (stack.getDamageValue() != damage) stack.setDamageValue(damage);
        }
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }
}
