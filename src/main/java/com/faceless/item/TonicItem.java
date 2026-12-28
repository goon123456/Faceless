package com.faceless.item;

import com.faceless.haunt.Sickness;
import com.faceless.registry.ModAttachments;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A bitter tonic: dandelion, a wild flower and a mushroom in water, boiled over a fire. It holds his sickness back for a
 * few minutes (see haunt/Sickness). It doesn't cure it.
 */
public class TonicItem extends Item {
    public TonicItem(Properties properties) {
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
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            Sickness.tonic(player, player.getData(ModAttachments.HAUNT), player.getServer().overworld().getGameTime());
        }
        if (entity instanceof Player p && p.getAbilities().instabuild) return stack;
        return ItemUtils.createFilledResult(stack, entity instanceof Player p ? p : null, new ItemStack(Items.GLASS_BOTTLE));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.faceless.bitter_tonic.about").withStyle(ChatFormatting.GRAY));
    }
}
