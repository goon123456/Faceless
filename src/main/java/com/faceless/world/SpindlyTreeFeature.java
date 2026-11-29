package com.faceless.world;

import com.faceless.config.FacelessConfig;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Now and then, deep in an oak wood, a dark oak forest or the spruce: one of his spindly trees, standing in a gap in
 * the trees, someone run through on its low branch and their camcorder lying at its foot. Only where there's
 * clear sky right up over it (it never pushes anything aside).
 */
public class SpindlyTreeFeature extends Feature<NoneFeatureConfiguration> {
    public SpindlyTreeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!FacelessConfig.paleTrees()) return false;
        WorldGenLevel level = ctx.level();
        RandomSource r = ctx.random();
        ChunkPos chunk = new ChunkPos(ctx.origin());
        // somewhere in this chunk with room for it (the first try where it was sent)
        for (int attempt = 0; attempt < 12; attempt++) {
            int x = attempt == 0 ? ctx.origin().getX() : chunk.getMinBlockX() + r.nextInt(16);
            int z = attempt == 0 ? ctx.origin().getZ() : chunk.getMinBlockZ() + r.nextInt(16);
            BlockPos base = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            SpindlyTree.Grown tree = SpindlyTree.grow(level, base, r, false);
            if (tree == null) continue;
            SpindlyVictim.dress(level.getLevel(), level, tree, r, null);
            return true;
        }
        return false;
    }
}
