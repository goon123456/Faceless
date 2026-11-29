package com.faceless.haunt;

import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

/**
 * His favorite: a proxy who has done a hundred and fifty jobs for him. That's as close as anyone gets. He doesn't care
 * for them; he's pleased with them, the way you're pleased with a good tool. Now and then (rarely: every few days) he
 * leaves something by their bed, and when they fail him, he goes easier on them than on the others.
 */
public final class Favorite {
    private Favorite() {}

    /** Jobs done before a proxy becomes his favorite. */
    public static final int JOBS = 150;

    public static boolean is(HauntData data) {
        return data.missionsDone >= JOBS;
    }

    /** The job that made them his favorite. */
    public static void become(ServerPlayer player, HauntData data, long now) {
        Him.whisper(player, "a hundred and fifty. no one has ever done so much for me.");
        Correspondence.later(player, 80, p -> Him.whisper(p, "you're my favorite now. the others will never be what you are."));
        Correspondence.later(player, 160, p -> {
            give(p, named(sharpKnife(p), "for my favorite"));
            Him.musicBox(p, p.position());
        });
        data.nextFavoriteGift = now + HauntData.DAY * 3;
    }

    /** Every second, for his proxies: every few days, something left by the bed. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (!data.proxy || !is(data)) return;
        RandomSource r = player.getRandom();
        if (data.nextFavoriteGift <= 0) data.nextFavoriteGift = now + HauntData.DAY * (3 + r.nextInt(3));
        if (now < data.nextFavoriteGift) return;
        if (!leaveGift(player)) {
            data.nextFavoriteGift = now + 1200; // (not while they're watching: in a minute)
            return;
        }
        data.nextFavoriteGift = now + HauntData.DAY * (3 + r.nextInt(4)) * (long) com.faceless.config.FacelessConfig.rarity();
    }

    /** How long a punishment lasts: all of it for the others, half for his favorite. */
    public static long lighter(HauntData data, long ticks) {
        return is(data) ? ticks / 2 : ticks;
    }

    // ================================================================ his gifts

    /** Something by the bed, while they weren't looking. False if they were (try again later). */
    public static boolean leaveGift(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos home = PageManager.home(player);
        if (player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || !level.isLoaded(home)
                || Torment.isInView(player, Vec3.atCenterOf(home))) {
            return false;
        }
        BlockPos spot = home.above();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = home.relative(d);
            if (level.getBlockState(p).canBeReplaced() && level.getBlockState(p.below()).isSolid()) {
                spot = p;
                break;
            }
        }
        ItemEntity item = new ItemEntity(level, spot.getX() + 0.5, spot.getY() + 0.1, spot.getZ() + 0.5, gift(player));
        item.setDeltaMovement(Vec3.ZERO);
        item.setUnlimitedLifetime();
        level.addFreshEntity(item);
        Him.musicBox(player, Vec3.atCenterOf(spot));
        return true;
    }

    /** What he leaves: useful for the work, mostly; now and then, something that was someone's. */
    public static ItemStack gift(ServerPlayer player) {
        RandomSource r = player.getRandom();
        return switch (r.nextInt(9)) {
            case 0 -> named(new ItemStack(Items.ENDER_PEARL, 8), "so you're where i need you");
            case 1 -> named(new ItemStack(Items.GOLDEN_APPLE, 3), "eat. you're no use to me weak.");
            case 2 -> named(sharpKnife(player), "a better edge");
            case 3 -> named(new ItemStack(Items.SKELETON_SKULL), "the one before you");
            case 4 -> named(new ItemStack(Items.NAME_TAG), "someone's. they won't need it.");
            case 5 -> named(new ItemStack(Items.SPYGLASS), "watch them for me");
            case 6 -> named(new ItemStack(ModItems.CHARCOAL.get(), 4), "write my marks well");
            case 7 -> r.nextInt(4) == 0 ? named(new ItemStack(Items.TOTEM_OF_UNDYING), "not yet. i'm not done with you.")
                    : named(new ItemStack(Items.EXPERIENCE_BOTTLE, 12), "you've earned it");
            default -> named(new ItemStack(Items.DIAMOND, 4), "you've earned it");
        };
    }

    private static ItemStack sharpKnife(ServerPlayer player) {
        ItemStack knife = new ItemStack(ModItems.KNIFE.get());
        var lookup = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        knife.enchant(lookup.getHolderOrThrow(Enchantments.SHARPNESS), 3 + player.getRandom().nextInt(2));
        return knife;
    }

    private static ItemStack named(ItemStack stack, String name) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" " + name).withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        return stack;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) player.drop(stack, false);
    }

    /** (For the admin panel.) */
    public static void leaveGiftNow(ServerPlayer player) {
        if (!leaveGift(player)) give(player, gift(player));
        player.getData(ModAttachments.HAUNT).nextFavoriteGift = player.getServer().overworld().getGameTime() + HauntData.DAY * 3;
    }
}
