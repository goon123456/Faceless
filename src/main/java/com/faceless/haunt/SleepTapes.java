package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.item.TapeItem;
import com.faceless.registry.ModAttachments;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;

/**
 * While you slept, someone stood outside with a camcorder. You wake to a tape on your pillow: your house at night,
 * from the treeline. The next is from closer. Then from the window. Then from beside your bed.
 */
public final class SleepTapes {
    private SleepTapes() {}

    public static final int LAST = 3;

    public static void onWake(PlayerWakeUpEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isSleepingLongEnough()) return;
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        if (p.level().dimension() != Level.OVERWORLD || p.isSpectator() || d.proxy || d.forest.active || d.ending.stopsHaunting()
                || HimMode.active(p) || d.stage(now) < 1 || now < d.nextTape || p.getRandom().nextInt(2) != 0) return;
        BlockPos bed = p.getSleepingPos().orElse(null);
        if (bed == null) return;
        leave(p, d, bed, now);
    }

    /** A tape on their pillow (the next one: nearer than the last). */
    public static void leave(ServerPlayer p, HauntData d, BlockPos bed, long now) {
        int which = Math.min(LAST, d.tapes);
        d.tapes++;
        d.nextTape = now + HauntData.DAY * Math.max(1, FacelessConfig.rarity()) * (1 + p.getRandom().nextInt(2));
        ItemStack tape = TapeItem.of(bed, which, p.getRandom().nextLong());
        Correspondence.later(p, 30, q -> {
            if (!q.getInventory().add(tape)) q.drop(tape, false);
            q.displayClientMessage(Component.literal(which == 0 ? "There's a tape on your pillow. It wasn't there when you lay down."
                    : which < LAST ? "Another tape on your pillow." : "A tape on your pillow. The label says “goodnight”.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
        });
        com.faceless.ai.Events.note(p, "filmed_sleeping", "you filmed them while they slept (tape " + (which + 1) + ")");
    }
}
