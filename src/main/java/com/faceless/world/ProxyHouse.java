package com.faceless.world;

import com.faceless.Faceless;
import com.mojang.serialization.Codec;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

/**
 * The houses the named proxies live in: what each is built of, and how it's put into the world. Every one is only ever
 * built into open air: nothing that was there is moved, dug out or built over. The floor's level with the highest
 * ground under it, and where the ground falls away there's a footing down to it, and steps down from the door.
 *
 * <p>Places in a house are counted in its own blocks, as it was drawn (tools/house_designs.py): x to the right, y up
 * from the floor, z towards you as you stand looking at the front. {@link Site} turns those into places in the world.
 */
public enum ProxyHouse implements StringRepresentable {
    CABIN("cabin", 15, 11, 14, Blocks.COBBLESTONE, Blocks.SPRUCE_STAIRS, new int[]{5, -1, 13, 2, 0}),
    CLINIC("clinic", 17, 8, 13, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS, new int[]{6, -1, 12, 2, 0}),
    TENT("tent", 28, 16, 20, Blocks.COARSE_DIRT, Blocks.DARK_OAK_STAIRS, new int[]{8, 0, 19, 3, 0}, new int[]{18, -1, 11, 1, 1}),
    BURNT("burnt", 15, 15, 13, Blocks.COBBLESTONE, Blocks.COBBLESTONE_STAIRS, new int[]{6, -1, 12, 1, 0}),
    HOUSE("house", 17, 14, 16, Blocks.BRICKS, Blocks.BRICK_STAIRS, new int[]{6, -1, 15, 3, 0});

    public static final Codec<ProxyHouse> CODEC = StringRepresentable.fromEnum(ProxyHouse::values);

    /** The most the ground can rise and fall under one, and round it. */
    public static final int SLOPE = 3;

    public final String key;
    /** How far it goes (one block's margin at the left and the back, where the eaves are). */
    public final int wide, high, deep;
    private final Block footing, steps;
    /** Where steps start down from a door, if they're needed: x, y, z, how many side by side; and 0 out of the front, 1 out to the left. */
    private final int[][] doors;

    ProxyHouse(String key, int wide, int high, int deep, Block footing, Block steps, int[]... doors) {
        this.key = key;
        this.wide = wide;
        this.high = high;
        this.deep = deep;
        this.footing = footing;
        this.steps = steps;
        this.doors = doors;
    }

    @Override
    public String getSerializedName() {
        return key;
    }

    @Nullable
    public static ProxyHouse byKey(String key) {
        for (ProxyHouse h : values()) if (h.key.equals(key)) return h;
        return null;
    }

    /** One of them, where it stands. {@code origin}: its back left corner, at the height of its floor blocks. */
    public record Site(ProxyHouse house, BlockPos origin, Rotation turn) {
        /** That block of the house, in the world. */
        public BlockPos at(int x, int y, int z) {
            int a = x + 1, b = z + 1;
            return switch (turn) {
                case CLOCKWISE_90 -> origin.offset(-b, y, a);
                case CLOCKWISE_180 -> origin.offset(-a, y, -b);
                case COUNTERCLOCKWISE_90 -> origin.offset(b, y, -a);
                default -> origin.offset(a, y, b);
            };
        }

        /** The same for a point ({@code 1.5, 1, 4.5} is the middle of the floor of a block). */
        public Vec3 at(double x, double y, double z) {
            double a = x + 1 - 0.5, b = z + 1 - 0.5;
            Vec3 v = switch (turn) {
                case CLOCKWISE_90 -> new Vec3(-b, y, a);
                case CLOCKWISE_180 -> new Vec3(-a, y, -b);
                case COUNTERCLOCKWISE_90 -> new Vec3(b, y, -a);
                default -> new Vec3(a, y, b);
            };
            return v.add(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
        }

        /** Which way the front faces. */
        public Direction front() {
            return turn.rotate(Direction.SOUTH);
        }

        public BlockPos middle() {
            return at(house.wide / 2 - 1, 1, house.deep / 2 - 1);
        }

        /** A step or two out from the front door. */
        public BlockPos doorstep() {
            int[] d = house.doors[0];
            return at(d[0] + d[3] / 2, 1, d[2] + 1);
        }

        public BoundingBox box(int margin) {
            BoundingBox b = BoundingBox.fromCorners(at(-1, 0, -1), at(house.wide - 2, house.high - 1, house.deep - 2));
            return new BoundingBox(b.minX() - margin, b.minY() - (margin > 0 ? 8 : 0), b.minZ() - margin, b.maxX() + margin, b.maxY(), b.maxZ() + margin);
        }

        /** Inside it, or right up against it. */
        public boolean holds(Vec3 p) {
            BoundingBox b = box(0);
            return p.x > b.minX() && p.x < b.maxX() + 1 && p.z > b.minZ() && p.z < b.maxZ() + 1 && p.y > b.minY() - 0.5 && p.y < b.maxY() + 1;
        }
    }

    /** The site whose footprint's middle is about there. */
    public Site site(int x, int floor, int z, Rotation turn) {
        Site s = new Site(this, new BlockPos(0, floor, 0), turn);
        BoundingBox b = s.box(0);
        return new Site(this, new BlockPos(x - (b.minX() + b.maxX()) / 2, floor, z - (b.minZ() + b.maxZ()) / 2), turn);
    }

    /** Only where there's nothing at all. */
    private static final StructureProcessor OPEN_AIR = new StructureProcessor() {
        @Nullable
        @Override
        public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo drawn,
                                                                 StructureTemplate.StructureBlockInfo there, StructurePlaceSettings settings) {
            BoundingBox box = settings.getBoundingBox();
            return (box == null || box.isInside(there.pos())) && level.getBlockState(there.pos()).isAir() ? there : null;
        }

        @Override
        protected StructureProcessorType<?> getType() {
            return StructureProcessorType.NOP;
        }
    };

    /** As much of it as is inside {@code region} (all of it, if null). Doing it twice makes no difference. */
    public static void build(ServerLevelAccessor level, Site site, @Nullable BoundingBox region, RandomSource random) {
        ProxyHouse h = site.house;
        StructureTemplate drawn = level.getLevel().getServer().getStructureManager().getOrCreate(Faceless.id("house_" + h.key));
        StructurePlaceSettings how = new StructurePlaceSettings().setRotation(site.turn).setIgnoreEntities(true).setKnownShape(true)
                .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING).addProcessor(OPEN_AIR);
        if (region != null) how.setBoundingBox(region);
        drawn.placeInWorld(level, site.origin, site.origin, how, random, 2 | 16);
        // where the ground falls away: a footing under the floor
        for (int x = -1; x < h.wide - 1; x++) for (int z = -1; z < h.deep - 1; z++) {
            BlockPos at = site.at(x, 0, z);
            if (region != null && !region.isInside(at)) continue;
            BlockState floor = level.getBlockState(at);
            BlockState under = floor.getBlock() instanceof FenceBlock || floor.getBlock() instanceof IronBarsBlock ? floor.getBlock().defaultBlockState()
                    : floor.getBlock() instanceof StairBlock || floor.getBlock() instanceof SlabBlock && floor.getValue(SlabBlock.TYPE) != SlabType.TOP
                    || !floor.is(net.minecraft.tags.BlockTags.LEAVES) && !floor.is(net.minecraft.tags.BlockTags.LOGS_THAT_BURN) && floor.isCollisionShapeFullBlock(level, at)
                    ? h.footing.defaultBlockState() : null;
            if (under != null) foot(level, at.below(), under);
        }
        // and steps down from the door
        for (int[] d : h.doors) {
            Direction up = site.turn.rotate(d[4] == 0 ? Direction.NORTH : Direction.EAST);
            for (int i = 0; i < SLOPE + 1; i++) for (int side = 0; side < d[3]; side++) {
                BlockPos at = d[4] == 0 ? site.at(d[0] + side, d[1] - i, d[2] + i) : site.at(d[0] - i, d[1] - i, d[2] + side);
                if (region != null && !region.isInside(at) || !level.getBlockState(at).isAir()) continue;
                // (only while it's still over the ground it's going down to)
                level.setBlock(at, h.steps.defaultBlockState().setValue(StairBlock.FACING, up), 2 | 16);
                foot(level, at.below(), h.footing.defaultBlockState());
            }
        }
    }

    private static void foot(ServerLevelAccessor level, BlockPos from, BlockState of) {
        BlockPos.MutableBlockPos p = from.mutable();
        for (int i = 0; i < 8 && level.getBlockState(p).isAir(); i++) {
            level.setBlock(p, of, 2 | 16);
            p.move(Direction.DOWN);
        }
    }

    /** For whoever runs the place: one of these, there, its front towards {@code from}. Null: there's no level, open ground for it. */
    @Nullable
    public Site raise(ServerLevel level, BlockPos middle, Direction front) {
        Rotation turn = switch (front) {
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        BoundingBox b = site(middle.getX(), 0, middle.getZ(), turn).box(0);
        int low = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
            low = Math.min(low, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
            top = Math.max(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
        }
        if (top - low > SLOPE + 1) return null;
        Site s = site(middle.getX(), top, middle.getZ(), turn);
        build(level, s, null, level.getRandom());
        return s;
    }
}
