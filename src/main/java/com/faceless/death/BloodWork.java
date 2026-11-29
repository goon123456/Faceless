package com.faceless.death;

import com.faceless.block.BloodBlock;
import com.faceless.block.WallDecalBlock;
import com.faceless.entity.CorpseEntity;
import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModItems;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.cauldron.CauldronInteraction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Blood, as something to collect. A body on a meat hook bleeds, a level at a time, into a cauldron under it (a
 * person fills one; a chicken barely starts one), and turns pale once there's nothing left. A glass bottle takes a level
 * out; an empty bucket takes a full cauldron. Blood doesn't pour out onto the ground: a bucket of it only goes back into
 * a cauldron. What it's for: poured out under one of his marks (an offering; his missions ask for it), or drunk (a
 * proxy's sickness eases for a while, though they come to need it: see haunt/Thirst; anyone else is just sick).
 */
public final class BloodWork {
    private BloodWork() {}

    /** What can be done to a cauldron of blood. */
    public static final CauldronInteraction.InteractionMap CAULDRON = CauldronInteraction.newInteractionMap("faceless_blood");

    /** Seconds between levels of blood running out of a body on a hook. */
    public static final int DRIP_SECONDS = 40;

    // ================================================================ cauldrons

    /** At common setup (after the game's own cauldron uses are in place): what bottles and buckets do with blood. */
    public static void setup() {
        var blood = CAULDRON.map();
        blood.put(Items.GLASS_BOTTLE, (state, level, pos, player, hand, stack) -> {
            if (!level.isClientSide) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(ModItems.BLOOD_BOTTLE.get())));
                player.awardStat(Stats.USE_CAULDRON);
                player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
                LayeredCauldronBlock.lowerFillLevel(state, level, pos);
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1f, 0.75f);
                level.gameEvent(null, GameEvent.FLUID_PICKUP, pos);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        });
        blood.put(ModItems.BLOOD_BOTTLE.get(), (state, level, pos, player, hand, stack) -> {
            if (state.getValue(LayeredCauldronBlock.LEVEL) >= 3) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            return pourBottle(level, pos, player, hand, stack, state.setValue(LayeredCauldronBlock.LEVEL, state.getValue(LayeredCauldronBlock.LEVEL) + 1));
        });
        blood.put(Items.BUCKET, (state, level, pos, player, hand, stack) -> CauldronInteraction.fillBucket(state, level, pos, player, hand, stack,
                new ItemStack(ModItems.BLOOD_BUCKET.get()), s -> s.getValue(LayeredCauldronBlock.LEVEL) == 3, SoundEvents.BUCKET_FILL));
        blood.put(ModItems.BLOOD_BUCKET.get(), BloodWork::pourBucket);
        var empty = CauldronInteraction.EMPTY.map();
        empty.put(ModItems.BLOOD_BUCKET.get(), BloodWork::pourBucket);
        empty.put(ModItems.BLOOD_BOTTLE.get(), (state, level, pos, player, hand, stack) -> pourBottle(level, pos, player, hand, stack, full(1)));
    }

    private static ItemInteractionResult pourBucket(BlockState state, Level level, BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                    InteractionHand hand, ItemStack stack) {
        return CauldronInteraction.emptyBucket(level, pos, player, hand, stack, full(3), SoundEvents.BUCKET_EMPTY);
    }

    private static ItemInteractionResult pourBottle(Level level, BlockPos pos, net.minecraft.world.entity.player.Player player, InteractionHand hand,
                                                    ItemStack stack, BlockState to) {
        if (!level.isClientSide) {
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
            player.awardStat(Stats.USE_CAULDRON);
            player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
            level.setBlockAndUpdate(pos, to);
            level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1f, 0.75f);
            level.gameEvent(null, GameEvent.FLUID_PLACE, pos);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** A blood cauldron with {@code levels} in it. */
    public static BlockState full(int levels) {
        return ModBlocks.BLOOD_CAULDRON.get().defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, Math.max(1, Math.min(3, levels)));
    }

    // ================================================================ a body on a hook

    /** Every second, for a body on a hook: every so often a level of its blood runs down, into a cauldron under it (or the floor). */
    public static void drip(CorpseEntity body, ServerLevel level, BlockPos hook) {
        if ((body.age() / 20) % DRIP_SECONDS == DRIP_SECONDS - 1) bleed(body, level, hook);
    }

    /** A level of a hooked body's blood runs out of it: into the cauldron under the hook, or onto the floor. */
    public static void bleed(CorpseEntity body, ServerLevel level, BlockPos hook) {
        if (body.blood() <= 0 || body.stage() != CorpseEntity.FRESH) return;
        body.bleedOne();
        BlockPos.MutableBlockPos p = hook.below().mutable();
        for (int i = 0; i < 6 && level.getBlockState(p).isAir(); i++) p.move(Direction.DOWN);
        BlockState below = level.getBlockState(p);
        if (below.is(Blocks.CAULDRON)) {
            level.setBlockAndUpdate(p, full(1));
        } else if (below.is(ModBlocks.BLOOD_CAULDRON.get()) && below.getValue(LayeredCauldronBlock.LEVEL) < 3) {
            level.setBlockAndUpdate(p, below.setValue(LayeredCauldronBlock.LEVEL, below.getValue(LayeredCauldronBlock.LEVEL) + 1));
        } else {
            // nothing to catch it (or it's full): it runs onto the floor
            Bleeding.drip(level, new Vec3(hook.getX() + 0.5, p.getY() + 1.2, hook.getZ() + 0.5), body.getRandom());
            Bleeding.drip(level, new Vec3(hook.getX() + 0.5, p.getY() + 1.2, hook.getZ() + 0.5), body.getRandom());
            return;
        }
        level.playSound(null, p, SoundEvents.POINTED_DRIPSTONE_DRIP_WATER_INTO_CAULDRON, SoundSource.BLOCKS, 1f, 0.6f);
        level.gameEvent(null, GameEvent.BLOCK_CHANGE, p);
    }

    /** How much blood something this big has in it (cauldron levels). */
    public static int bloodIn(double width, double height, boolean person) {
        if (person) return 3;
        double v = width * width * height;
        return v < 0.2 ? 1 : v < 0.6 ? 2 : 3;
    }

    // ================================================================ offerings

    /** His sign: his mark drawn on a tree, or a mask hung up for him (an altar's top). */
    public static boolean hisSign(BlockState state) {
        return state.is(ModBlocks.HIS_MARK.get()) || state.is(ModBlocks.MASK_HANGING.get());
    }

    /** One of his signs within {@code radius} of {@code pos}, or null. */
    @Nullable
    public static BlockPos hisSignNear(Level level, BlockPos pos, int radius) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-radius, -2, -radius), pos.offset(radius, 3, radius))) {
            if (hisSign(level.getBlockState(p))) return p.immutable();
        }
        return null;
    }

    /**
     * {@code levels} of blood (a bottle: one; a bucket: three) poured out under his sign at {@code sign}. It soaks into
     * the ground there. A proxy's mission may want it; anyone else's offering pleases him (now and then).
     */
    public static void offer(ServerPlayer player, InteractionHand hand, BlockPos sign, int levels) {
        ServerLevel level = player.serverLevel();
        ItemStack held = player.getItemInHand(hand);
        ItemStack after = new ItemStack(levels >= 3 ? Items.BUCKET : Items.GLASS_BOTTLE);
        player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, after));
        // it runs down to the foot of whatever the sign is on
        BlockState s = level.getBlockState(sign);
        Direction facing = s.hasProperty(WallDecalBlock.FACING) ? s.getValue(WallDecalBlock.FACING) : Direction.NORTH;
        BlockPos.MutableBlockPos p = sign.mutable();
        for (int i = 0; i < 8 && (level.getBlockState(p.below()).isAir() || level.getBlockState(p.below()).is(ModBlocks.BLOOD.get())); i++) {
            p.move(Direction.DOWN);
        }
        var r = player.getRandom();
        BloodBlock.splash(level, p.immutable(), r, levels >= 3 ? BloodBlock.SOAKED : BloodBlock.POOL, facing);
        if (levels >= 3) BloodBlock.splash(level, p.immutable(), r, BloodBlock.POOL, facing);
        level.playSound(null, sign, levels >= 3 ? SoundEvents.BUCKET_EMPTY : SoundEvents.BOTTLE_EMPTY, SoundSource.PLAYERS, 1f, 0.6f);
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (data.proxy) {
            com.faceless.haunt.Proxy.onOffering(player, data, levels, now);
        } else if (now - data.lastOffering > HauntData.DAY / 2) {
            data.lastOffering = now;
            com.faceless.haunt.Him.add(player, 2 + levels, null);
            if (com.faceless.haunt.Correspondence.hasShownHimself(data, now) && r.nextInt(3) == 0) {
                com.faceless.haunt.Him.whisper(player, r.nextBoolean() ? "for me?" : "i saw that.");
            }
        }
    }

    // ================================================================ drinking it

    /** Someone drank a bottle of it. His proxies feel better for a while; anyone else just feels sick. */
    public static void drink(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.proxy) {
            com.faceless.haunt.Thirst.drank(player, data, player.getServer().overworld().getGameTime());
            return;
        }
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 20 * 10, 0));
        player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 20 * 30, 1));
        player.displayClientMessage(Component.literal("It's still warm.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
    }
}
