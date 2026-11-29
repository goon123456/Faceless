package com.faceless.compat;

import java.lang.reflect.Method;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.InterModComms;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;

/**
 * The One Probe (another "what am I looking at" mod) shows nothing for him and his things.
 * No compile-time dependency: TOP hands us its API object and we find its entity blacklist by name.
 * (Its blacklist arrived in TOP 1.21_neo-12.0.9; older versions simply keep showing him.)
 */
public final class TopCompat {
    private TopCompat() {}

    public static void onEnqueue(InterModEnqueueEvent event) {
        if (!ModList.get().isLoaded("theoneprobe")) return;
        InterModComms.sendTo("theoneprobe", "getTheOneProbe", () -> (Function<Object, Void>) top -> {
            try {
                Method blacklist = top.getClass().getMethod("registerEntityBlacklist", BiPredicate.class);
                BiPredicate<Player, Entity> hidden = (player, entity) -> Unseen.is(entity.getType());
                blacklist.invoke(top, hidden);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                com.faceless.Faceless.LOGGER.debug("The One Probe has no entity blacklist here", e);
            }
            return null;
        });
    }
}
