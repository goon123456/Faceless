package com.faceless.item;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * A tape left on your pillow (see haunt/SleepTapes): someone filmed your house while you slept. Each one is closer.
 * Use it to watch (as often as you can stand to).
 */
public class TapeItem extends Item {
    public TapeItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(BlockPos bed, int which, long seed) {
        ItemStack st = new ItemStack(com.faceless.registry.ModItems.TAPE.get());
        CompoundTag t = new CompoundTag();
        t.putLong("bed", bed.asLong());
        t.putInt("which", which);
        t.putLong("seed", seed);
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        return st;
    }

    private static CompoundTag data(ItemStack st) {
        return st.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        CompoundTag t = data(st);
        if (!level.isClientSide && player instanceof ServerPlayer sp && t.contains("bed")) {
            level.playSound(null, player.blockPosition(), com.faceless.registry.ModSounds.CAMCORDER.get(), SoundSource.PLAYERS, 0.5f, 0.9f);
            com.faceless.network.Net.send(sp, new com.faceless.network.SleepTapePayload(t.getLong("bed"), t.getLong("seed"), t.getInt("which")));
        }
        return InteractionResultHolder.sidedSuccess(st, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        CompoundTag t = data(stack);
        String[] labels = {"No label. It was on your pillow.", "No label. Another one.", "No label. The tape is warm.", "Someone wrote on the label: “goodnight”"};
        tooltip.add(Component.literal(t.contains("which") ? labels[Math.min(3, t.getInt("which"))] : "Blank.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
