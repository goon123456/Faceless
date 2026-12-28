package com.faceless.item;

import com.faceless.registry.ModSounds;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A blank white porcelain mask that covers the whole face. Hold right-click to lift it, turn it round,
 * raise it to your eyes and pull it onto your face (a second and a half). Sneak and right-click with
 * an empty hand to take it off.
 */
public class MaskItem extends Item implements Equipable {
    /** Ticks it takes to put on. */
    public static final int PUT_ON_TICKS = 30;
    private static final int SOUND_BEFORE = 6;

    public MaskItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public Holder<SoundEvent> getEquipSound() {
        return ModSounds.MASK_ON;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (wearing(player)) return InteractionResultHolder.fail(stack);
        player.startUsingItem(hand); // raise it slowly; see finishUsingItem
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return PUT_ON_TICKS;
    }

    /** Heard just before it's on: it touches your face as it goes on, and then there's your own breath in it. */
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int left) {
        if (left == SOUND_BEFORE && !level.isClientSide) level.playSound(null, entity.blockPosition(), ModSounds.MASK_ON.get(), SoundSource.PLAYERS, 1f, 1f);
    }

    /** Its own animation: both hands bring it up to the face (see client MaskView and MaskPose). */
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof Player player) || wearing(player)) return stack;
        ItemStack old = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        // (straight into the slot: setItemSlot would play its sound a second time)
        player.getInventory().armor.set(EquipmentSlot.HEAD.getIndex(), stack.copyWithCount(1));
        stack.shrink(1);
        if (old.isEmpty()) return stack;
        // What you wore before goes into your bag, not your hand: in your hand, the button you're still
        // holding down would put it straight back on (the vanilla "right-click armour to wear it" swap).
        if (stowAwayFromHand(player, old)) return stack;
        if (stack.isEmpty()) return old; // nowhere else for it: your hand after all
        if (!player.getInventory().add(old)) player.drop(old, false);
        return stack;
    }

    /** Puts {@code item} in a free inventory slot that isn't the hand holding the mask. False if there's none. */
    private static boolean stowAwayFromHand(Player player, ItemStack item) {
        net.minecraft.world.entity.player.Inventory inv = player.getInventory();
        int hand = player.getUsedItemHand() == InteractionHand.MAIN_HAND ? inv.selected : -1;
        for (int i = 0; i < inv.items.size(); i++) {
            if (i != hand && inv.items.get(i).isEmpty()) {
                inv.items.set(i, item);
                return true;
            }
        }
        return false;
    }

    public static boolean wearing(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof MaskItem;
    }

    /** Take the mask off (server side): back into your inventory, or onto the ground if it's full. */
    public static void takeOff(ServerPlayer player) {
        if (!wearing(player)) return;
        ItemStack mask = player.getItemBySlot(EquipmentSlot.HEAD).copy();
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, mask);
        else if (!player.getInventory().add(mask)) player.drop(mask, false);
        player.level().playSound(null, player.blockPosition(), ModSounds.MASK_OFF.get(), SoundSource.PLAYERS, 1f, 1f);
    }
}
