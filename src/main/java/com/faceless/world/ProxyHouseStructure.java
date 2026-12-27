package com.faceless.world;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** One of the named proxies' houses (world/ProxyHouse), out in the woods, on level ground, its front to the open side. */
public class ProxyHouseStructure extends Structure {
    public static final MapCodec<ProxyHouseStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i), ProxyHouse.CODEC.fieldOf("house").forGetter(s -> s.house)).apply(i, ProxyHouseStructure::new));

    private final ProxyHouse house;

    public ProxyHouseStructure(StructureSettings settings, ProxyHouse house) {
        super(settings);
        this.house = house;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        ChunkPos c = ctx.chunkPos();
        int cx = c.getMiddleBlockX(), cz = c.getMiddleBlockZ(), sea = ctx.chunkGenerator().getSeaLevel();
        Map<Long, Integer> heights = new HashMap<>();
        ProxyHouse.Site best = null;
        int least = Integer.MAX_VALUE;
        for (int[] off : new int[][]{{0, 0}, {-8, 0}, {8, 0}, {0, -8}, {0, 8}}) {
            // (in among the trees, not at the edge of them)
            if (!woods(ctx, cx + off[0] - 20, cz + off[1]) || !woods(ctx, cx + off[0] + 20, cz + off[1]) || !woods(ctx, cx + off[0], cz + off[1] - 20)
                    || !woods(ctx, cx + off[0], cz + off[1] + 20)) continue;
            for (Rotation turn : Rotation.values()) {
                ProxyHouse.Site flat = house.site(cx + off[0], 0, cz + off[1], turn);
                BoundingBox b = flat.box(0);
                int low = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
                for (int x = b.minX() - 1; low == Integer.MAX_VALUE || top - low <= ProxyHouse.SLOPE && x <= b.maxX() + 1; x += 3) {
                    for (int z = b.minZ() - 1; z <= b.maxZ() + 1; z += 3) {
                        int h = height(ctx, heights, x, z);
                        low = Math.min(low, h);
                        top = Math.max(top, h);
                    }
                }
                if (top - low > ProxyHouse.SLOPE || low <= sea) continue;
                BlockPos door = flat.doorstep().relative(flat.front(), 2);
                int at = height(ctx, heights, door.getX(), door.getZ());
                if (at > top + 1 || at < top - ProxyHouse.SLOPE) continue; // (a bank in front of the door, or a drop)
                int bad = (top - low) * 4 + (top - at) * 3 + (off[0] == 0 && off[1] == 0 ? 0 : 1);
                if (bad < least) {
                    least = bad;
                    best = house.site(cx + off[0], top, cz + off[1], turn);
                }
            }
            if (least <= 4) break; // (good enough)
        }
        if (best == null) return Optional.empty();
        ProxyHouse.Site site = best;
        return Optional.of(new GenerationStub(site.middle(), b -> b.addPiece(new Piece(site))));
    }

    /** The first air over the ground there. */
    private static int height(GenerationContext ctx, Map<Long, Integer> known, int x, int z) {
        return known.computeIfAbsent(ChunkPos.asLong(x, z), k -> ctx.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState()));
    }

    private static boolean woods(GenerationContext ctx, int x, int z) {
        return ctx.validBiome().test(ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(70), QuartPos.fromBlock(z), ctx.randomState().sampler()));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.PROXY_HOUSE.get();
    }

    public static class Piece extends StructurePiece {
        /** (So the chunks round it have it built before their own trees can lean into where it'll be.) */
        private static final int ROUND = 14;
        public final ProxyHouse.Site site;

        Piece(ProxyHouse.Site site) {
            super(ModStructures.PROXY_HOUSE_PIECE.get(), 0, site.box(ROUND));
            this.site = site;
        }

        public Piece(StructurePieceSerializationContext ctx, CompoundTag tag) {
            super(ModStructures.PROXY_HOUSE_PIECE.get(), tag);
            int[] at = tag.getIntArray("At");
            ProxyHouse h = ProxyHouse.byKey(tag.getString("House"));
            site = new ProxyHouse.Site(h == null ? ProxyHouse.CABIN : h, at.length == 3 ? new BlockPos(at[0], at[1], at[2]) : BlockPos.ZERO,
                    Rotation.values()[Math.floorMod(tag.getInt("Turn"), 4)]);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
            tag.putString("House", site.house().key);
            tag.putIntArray("At", new int[]{site.origin().getX(), site.origin().getY(), site.origin().getZ()});
            tag.putInt("Turn", site.turn().ordinal());
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
                                ChunkPos chunk, BlockPos pivot) {
            if (!FacelessConfig.landmarks()) return;
            // as much of it as can be reached from this chunk: whichever chunk comes first, nothing's grown there yet
            BoundingBox reach = new BoundingBox(chunk.getMinBlockX() - 16, level.getMinBuildHeight(), chunk.getMinBlockZ() - 16,
                    chunk.getMaxBlockX() + 16, level.getMaxBuildHeight() - 1, chunk.getMaxBlockZ() + 16);
            ProxyHouse.build(level, site, reach, random);
        }
    }
}
