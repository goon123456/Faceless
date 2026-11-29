package com.faceless.item;

import com.faceless.haunt.HauntData;
import com.faceless.haunt.Thirst;
import com.faceless.registry.ModAttachments;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A bottle of the black: thick, cold, and it doesn't settle. His proxies come to need it, and he's the only one who has
 * any: he pays for work in it. To anyone else it's poison.
 */
public class BlackBottleItem extends Item {
    public BlackBottleItem(Properties properties) {
        super(properties);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 32;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public SoundEvent getDrinkingSound() {
        return SoundEvents.HONEY_DRINK;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            HauntData data = player.getData(ModAttachments.HAUNT);
            if (data.proxy) {
                Thirst.drank(player, data, player.getServer().overworld().getGameTime());
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.POISON, 20 * 12, 1));
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20 * 8, 0));
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 15, 0));
                player.displayClientMessage(Component.literal("It isn't meant for you.").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC), true);
            }
        }
        if (entity instanceof Player p && p.getAbilities().instabuild) return stack;
        return ItemUtils.createFilledResult(stack, entity instanceof Player p ? p : null, new ItemStack(Items.GLASS_BOTTLE));
    }
}
