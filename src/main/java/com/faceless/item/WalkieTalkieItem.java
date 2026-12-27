package com.faceless.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * A walkie-talkie. Hold it while you talk in chat and everyone with one on the same channel hears you, wherever they
 * are (crackling, and broken up the further off they are). Crouch and use it to change the channel. Mostly the channel
 * is static. Mostly. (See haunt/Radio.)
 */
public class WalkieTalkieItem extends Item {
    public static final int CHANNELS = 9;

    public WalkieTalkieItem(Properties properties) {
        super(properties);
    }

    public static int channel(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        int c = data == null ? 1 : data.copyTag().getInt("channel");
        return c < 1 || c > CHANNELS ? 1 : c;
    }

    public static void setChannel(ItemStack stack, int channel) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, (CompoundTag t) -> t.putInt("channel", channel));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            int c = channel(stack);
            if (player.isShiftKeyDown()) {
                c = c % CHANNELS + 1;
                setChannel(stack, c);
            }
            level.playSound(null, player.blockPosition(), com.faceless.registry.ModSounds.RADIO_KEY.get(), SoundSource.PLAYERS, 0.4f, 1f);
            if (player instanceof net.minecraft.server.level.ServerPlayer sp) com.faceless.haunt.PlayerGestures.show(sp, com.faceless.haunt.PlayerGestures.RADIO_LOOK);
            player.displayClientMessage(Component.translatable(player.isShiftKeyDown() ? "item.faceless.walkie_talkie.tuned" : "item.faceless.walkie_talkie.hint", c)
                    .withStyle(ChatFormatting.GRAY), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.faceless.walkie_talkie.channel", channel(stack)).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.faceless.walkie_talkie.help").withStyle(ChatFormatting.DARK_GRAY));
    }
}
