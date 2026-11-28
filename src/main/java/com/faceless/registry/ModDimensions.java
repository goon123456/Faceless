package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** The Dead Forest itself is defined in data/faceless/dimension/dead_forest.json. */
public final class ModDimensions {
    public static final ResourceKey<Level> DEAD_FOREST = ResourceKey.create(Registries.DIMENSION, Faceless.id("dead_forest"));

    private ModDimensions() {}
}
