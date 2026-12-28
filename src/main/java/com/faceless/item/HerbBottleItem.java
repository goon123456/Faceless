package com.faceless.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Plants in a bottle of water: boiled over a campfire (or in a furnace or smoker), it's a bitter tonic (see TonicItem). */
public class HerbBottleItem extends Item {
    public HerbBottleItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.faceless.herb_bottle.about").withStyle(ChatFormatting.GRAY));
    }
}
