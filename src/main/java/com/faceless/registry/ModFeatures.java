package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.world.SpindlyTreeFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What grows out in the world (placed by data/faceless/worldgen and the biome modifier in data/faceless/neoforge). */
public final class ModFeatures {
    private ModFeatures() {}

    public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, Faceless.MODID);

    /** An abandoned camp. */
    public static final DeferredHolder<Feature<?>, com.faceless.world.CampFeature> CAMP = FEATURES.register("camp",
            () -> new com.faceless.world.CampFeature(NoneFeatureConfiguration.CODEC));

    /** An old fire lookout tower. */
    public static final DeferredHolder<Feature<?>, com.faceless.world.LookoutFeature> LOOKOUT = FEATURES.register("lookout",
            () -> new com.faceless.world.LookoutFeature(NoneFeatureConfiguration.CODEC));
    /** One of his encampments, his people living in it. */
    public static final DeferredHolder<Feature<?>, com.faceless.world.ProxyCampFeature> PROXY_CAMP = FEATURES.register("proxy_camp",
            () -> new com.faceless.world.ProxyCampFeature(NoneFeatureConfiguration.CODEC));
    /** An old radio shack. */
    public static final DeferredHolder<Feature<?>, com.faceless.world.RadioShackFeature> RADIO_SHACK = FEATURES.register("radio_shack",
            () -> new com.faceless.world.RadioShackFeature(NoneFeatureConfiguration.CODEC));
    /** An old well. */
    public static final DeferredHolder<Feature<?>, com.faceless.world.WellFeature> WELL = FEATURES.register("well",
            () -> new com.faceless.world.WellFeature(NoneFeatureConfiguration.CODEC));

    /** His spindly tree, with someone on it. */
    public static final DeferredHolder<Feature<?>, SpindlyTreeFeature> SPINDLY_TREE = FEATURES.register("spindly_tree",
            () -> new SpindlyTreeFeature(NoneFeatureConfiguration.CODEC));
}
