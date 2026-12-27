package com.faceless.item;

import com.faceless.registry.ModSounds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.phys.HitResult;

/** The knife: you hear it go through the air (and, in haunt/Proxy, go in). */
public class KnifeItem extends SwordItem {
    public KnifeItem(Tier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
        // (one for each swing; and none for scraping at a block or opening a door with it in your hand)
        if (!entity.level().isClientSide && hand == InteractionHand.MAIN_HAND && (!entity.swinging || entity.swingTime >= 3 || entity.swingTime < 0)
                && !(entity instanceof ServerPlayer p && p.pick(p.blockInteractionRange(), 1f, false).getType() == HitResult.Type.BLOCK)) {
            entity.level().playSound(null, entity.getX(), entity.getEyeY() - 0.3, entity.getZ(), ModSounds.KNIFE_SWING.get(), entity.getSoundSource(),
                    0.45f, 0.95f + entity.getRandom().nextFloat() * 0.12f);
        }
        return super.onEntitySwing(stack, entity, hand);
    }
}
