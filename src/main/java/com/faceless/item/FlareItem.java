package com.faceless.item;

import com.faceless.entity.FlareEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A road flare: strike it and throw it. It burns red for a minute where it lands, and he won't come near it. */
public class FlareItem extends Item {
    public FlareItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5f, 0.5f);
        if (!level.isClientSide) {
            FlareEntity flare = new FlareEntity(level, player);
            flare.setItem(stack);
            flare.shootFromRotation(player, player.getXRot(), player.getYRot(), 0f, 0.9f, 1f);
            level.addFreshEntity(flare);
            level.playSound(null, flare, com.faceless.registry.ModSounds.FLARE_LIGHT.get(), SoundSource.PLAYERS, 0.9f, 1f); // (goes with it; then client/Following)
        }
        player.getCooldowns().addCooldown(this, 20);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
