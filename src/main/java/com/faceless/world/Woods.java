package com.faceless.world;

import com.faceless.Faceless;
import com.faceless.config.FacelessConfig;
import com.google.common.base.Suppliers;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/**
 * The Slender Woods: where he lives, out in the ordinary world. Grey dead-wood trees with thin leaves, no animals,
 * fog, and his pale trees with what he's hung on them standing in the gaps. In there he's at you half again as much.
 */
public final class Woods {
    public static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "slender_woods"));
    /** The biomes that are his woods instead, inside his patches. */
    public static final TagKey<Biome> BECOMES = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "becomes_slender_woods"));
    /** His woods where it's cold: the same dead trees, under snow. */
    public static final ResourceKey<Biome> FROZEN = ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "frozen_slender_woods"));
    public static final TagKey<Biome> BECOMES_FROZEN = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "becomes_frozen_slender_woods"));
    /** What else they take in, inside a patch: the open grass between the trees (so his woods are one wood, and not scraps of one). */
    public static final TagKey<Biome> TAKES_IN = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "slender_woods_take_in"));
    public static final TagKey<Biome> TAKES_IN_FROZEN = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Faceless.MODID, "frozen_slender_woods_take_in"));
    /** How much more he's at you in there. */
    public static final double PRESSURE = 1.5;

    private Woods() {}

    /** Before the world's made: lay his woods over the overworld's biomes (new chunks only; see WoodsBiomeSource). */
    public static void onAboutToStart(ServerAboutToStartEvent event) {
        if (!FacelessConfig.slenderWoods()) return;
        try {
            install(event.getServer());
        } catch (RuntimeException | LinkageError e) {
            Faceless.LOGGER.warn("The Slender Woods couldn't be added to this world's generation; everything else works without them.", e);
        }
    }

    private static void install(MinecraftServer server) {
        LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
        if (stem == null) return;
        ChunkGenerator generator = stem.generator();
        // only the ordinary kind of world (not flat, not one another mod has already swapped out)
        if (generator.getBiomeSource().getClass() != MultiNoiseBiomeSource.class) return;
        var biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        long seed = server.getWorldData().worldGenOptions().seed();
        WoodsBiomeSource source = new WoodsBiomeSource((MultiNoiseBiomeSource) generator.getBiomeSource(), List.of(
                new WoodsBiomeSource.Kind(biomes.getHolderOrThrow(BIOME), BECOMES, TAKES_IN),
                new WoodsBiomeSource.Kind(biomes.getHolderOrThrow(FROZEN), BECOMES_FROZEN, TAKES_IN_FROZEN)), seed);
        generator.biomeSource = source;
        // (what gets generated where is worked out from the biomes there can be: again, now there's one more)
        generator.featuresPerStep = Suppliers.memoize(() -> FeatureSorter.buildFeaturesPerStep(List.copyOf(source.possibleBiomes()),
                biome -> generator.generationSettingsGetter.apply(biome).features(), true));
    }

    /** Is {@code player} in his woods? */
    public static boolean in(ServerPlayer player) {
        Holder<Biome> here = player.serverLevel().getBiome(player.blockPosition());
        return here.is(BIOME) || here.is(FROZEN);
    }

    /** How much more he's at {@code player} for where they are: half again as much in his woods. */
    public static double pressure(ServerPlayer player) {
        return in(player) ? PRESSURE : 1.0;
    }
}
