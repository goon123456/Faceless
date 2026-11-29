package com.faceless.compat;

import com.faceless.registry.ModEntities;
import java.util.List;
import net.minecraft.world.entity.EntityType;

/**
 * Everything of his that other mods must not point out: no "look at" tooltips (Jade and the like),
 * no dots on minimaps. Him, the friends he copies, what's left of his victims, the pages he leaves.
 */
public final class Unseen {
    private Unseen() {}

    /** Call only after registration (any time once the game has loaded). */
    public static List<EntityType<?>> types() {
        return List.of(ModEntities.FACELESS.get(), ModEntities.DOPPELGANGER.get(), ModEntities.REMAINS.get(), ModEntities.PAGE.get());
    }

    public static boolean is(EntityType<?> type) {
        return types().contains(type);
    }
}
