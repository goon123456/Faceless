package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** The Dead Forest itself is defined in data/faceless/dimension/dead_forest.json. */
public final class ModDimensions {
    public static final ResourceKey<Level> DEAD_FOREST = ResourceKey.create(Registries.DIMENSION, Faceless.id("dead_forest"));
    /** Other times he takes you, it's somewhere else: his woods under deep snow, or burned black. */
    public static final ResourceKey<Level> DEAD_FOREST_SNOW = ResourceKey.create(Registries.DIMENSION, Faceless.id("dead_forest_snow"));
    public static final ResourceKey<Level> DEAD_FOREST_BURNED = ResourceKey.create(Registries.DIMENSION, Faceless.id("dead_forest_burned"));
    /** Every version of his woods, by number (the one a trip goes to is kept in ForestState.variant). */
    public static final java.util.List<ResourceKey<Level>> FORESTS = java.util.List.of(DEAD_FOREST, DEAD_FOREST_SNOW, DEAD_FOREST_BURNED);

    public static boolean isForest(ResourceKey<Level> key) {
        return FORESTS.contains(key);
    }

    private ModDimensions() {}
}
