package com.faceless.item;

import com.faceless.haunt.Camcorder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * An old camcorder. Hold right-click to look through its grainy green viewfinder. The tape sees
 * things your eyes don't: sometimes he's standing right there, and only the camera knows.
 */
public class CamcorderItem extends Item {
    public CamcorderItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp && com.faceless.world.SpindlyVictim.footage(stack) != null) {
            // the first look: what's on the tape (the run to its tree, if that's near; or it ends here), and then it's blank
            net.minecraft.core.BlockPos tree = com.faceless.world.SpindlyVictim.footageAt(stack);
            boolean near = tree != null && level.dimension() == Level.OVERWORLD && tree.closerThan(sp.blockPosition(), 72);
            com.faceless.world.SpindlyVictim.wipe(stack);
            com.faceless.network.Net.send(sp, new com.faceless.network.FootagePayload((near ? tree : sp.blockPosition()).asLong(),
                    sp.getRandom().nextLong()));
        }
        player.startUsingItem(hand);
        level.playSound(null, player.blockPosition(), com.faceless.registry.ModSounds.CAMCORDER.get(), SoundSource.PLAYERS, 0.5f, 1f);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPYGLASS;
    }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int remaining) {
        if (!level.isClientSide && entity instanceof ServerPlayer player) Camcorder.recordingTick(player, getUseDuration(stack, entity) - remaining);
    }

    public static boolean recording(LivingEntity entity) {
        return entity.isUsingItem() && entity.getUseItem().getItem() instanceof CamcorderItem;
    }
}
