package com.faceless.world;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;

/**
 * His proxies' encampment, as a structure (so {@code /locate structure faceless:proxy_camp} finds it). It's built the
 * same way as before (see ProxyCampFeature): the one piece sits in the chunk at the camp's middle and builds the whole
 * camp from there, out into the neighbouring chunks as a feature would.
 */
public class ProxyCampStructure extends Structure {
    public static final MapCodec<ProxyCampStructure> CODEC = simpleCodec(ProxyCampStructure::new);

    public ProxyCampStructure(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        ChunkPos c = ctx.chunkPos();
        int x = c.getMiddleBlockX(), z = c.getMiddleBlockZ();
        int y = ctx.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
        // (not under water, and level ground: the camp needs a flat clearing's worth, so /locate never points at a cliff)
        if (y <= ctx.chunkGenerator().getSeaLevel()) return Optional.empty();
        for (int a = -8; a <= 8; a += 4) for (int b = -8; b <= 8; b += 4) {
            int h = ctx.chunkGenerator().getFirstOccupiedHeight(x + a, z + b, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
            if (Math.abs(h - y) > 1 || h <= ctx.chunkGenerator().getSeaLevel()) return Optional.empty();
        }
        BlockPos at = new BlockPos(x, y, z);
        return Optional.of(new GenerationStub(at, b -> b.addPiece(new Piece(at))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.PROXY_CAMP.get();
    }

    public static class Piece extends StructurePiece {
        Piece(BlockPos at) {
            super(ModStructures.PROXY_CAMP_PIECE.get(), 0, chunkBox(at));
        }

        public Piece(StructurePieceSerializationContext ctx, CompoundTag tag) {
            super(ModStructures.PROXY_CAMP_PIECE.get(), tag);
        }

        private static BoundingBox chunkBox(BlockPos at) {
            ChunkPos c = new ChunkPos(at);
            return new BoundingBox(c.getMinBlockX(), at.getY() - 4, c.getMinBlockZ(), c.getMaxBlockX(), at.getY() + 12, c.getMaxBlockZ());
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {}

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
                                ChunkPos chunk, BlockPos pivot) {
            if (!FacelessConfig.landmarks()) return;
            // the middle of the chunk if there's room (trees can be in the way: it only builds into open air), else the
            // nearest spot close by that has it
            BoundingBox box = getBoundingBox();
            int cx = box.getCenter().getX(), cz = box.getCenter().getZ();
            for (int ring = 0; ring <= 8; ring += 2) {
                for (int a = -ring; a <= ring; a += 2) for (int b = -ring; b <= ring; b += 2) {
                    if (Math.max(Math.abs(a), Math.abs(b)) != ring) continue;
                    if (ProxyCampFeature.build(level, new BlockPos(cx + a, 0, cz + b), random)) return;
                }
            }
        }
    }
}
