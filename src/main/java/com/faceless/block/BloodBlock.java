package com.faceless.block;

import com.faceless.block.BloodBlockEntity.Splat;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModParticles;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Blood on the ground, or on a wall: splatters picked from hundreds of hand-made designs (see {@link BloodBlockEntity}),
 * each turned, sized and placed its own way. They dry over about a day; rain makes them go four times as fast, and
 * carries wall blood (and blood at the edge of a drop) down onto the blocks below.
 *
 * Only something you see: no outline, nothing to aim at or click, nothing to bump into, no colour on maps (vanilla or
 * minimap mods: it draws nothing as a block, like a barrier), and anything can be built over it. Only ever placed
 * into empty air.
 */
public class BloodBlock extends Block implements EntityBlock {
    public static final MapCodec<BloodBlock> CODEC = simpleCodec(BloodBlock::new);
    /** How often each block of blood checks on itself (ticks): drying away, and the rain. */
    private static final int CHECK = 200;
    /** How far rain carries blood down a wall (blocks, counting where it started). */
    private static final int MAX_RUN = 4;

    /** The kinds of stain {@link #splash} makes. */
    public static final int SPRAY = BloodBlockEntity.SPRAY, POOL = BloodBlockEntity.POOL, SOAKED = BloodBlockEntity.SOAKED,
            EDGE = BloodBlockEntity.EDGE, CORNER = BloodBlockEntity.CORNER;

    public BloodBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BloodBlockEntity(pos, state);
    }

    /** Drawn only by its block entity: no block model (so nothing for maps to pick up either). */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    // ---------------------------------------------------------------- nothing to see but the blood
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    // ---------------------------------------------------------------- holding on

    /** Can blood lie on {@code plane} ({@link Direction#UP} for the floor, else the wall facing that way) in this space? */
    public static boolean holds(BlockGetter level, BlockPos pos, Direction plane) {
        BlockPos on = pos.relative(plane.getOpposite());
        return level.getBlockState(on).isFaceSturdy(level, on, plane);
    }

    /** Empty air, or blood already. */
    private static boolean room(BlockGetter level, BlockPos pos) {
        BlockState here = level.getBlockState(pos);
        return here.isAir() || here.is(ModBlocks.BLOOD.get());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        // the floor or a wall it's on went: so does the blood that was on it
        if (dir != Direction.UP && level.getBlockEntity(pos) instanceof BloodBlockEntity be && be.dropUnsupported(level, pos, dir) && be.isEmpty()) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    // ---------------------------------------------------------------- drying, and the rain
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, CHECK + level.random.nextInt(CHECK));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof BloodBlockEntity be)) {
            level.removeBlock(pos, false);
            return;
        }
        long now = level.getGameTime();
        if (level.isRainingAt(pos)) {
            be.washBy(CHECK * 3f); // the rain: four times as fast
            rainCarries(level, pos, be, random, now);
        }
        be.prune(now);
        if (be.isEmpty()) {
            level.removeBlock(pos, false);
            return;
        }
        level.scheduleTick(pos, this, CHECK + random.nextInt(40));
    }

    /** Rain carries fresh blood down: down the wall it's on, and over the edge of a drop next to it. */
    private static void rainCarries(ServerLevel level, BlockPos pos, BloodBlockEntity be, RandomSource random, long now) {
        for (Splat s : be.splats()) {
            if (be.age(s, now) > BloodBlockEntity.LIFETIME * 0.5f || random.nextInt(3) != 0) continue;
            if (!s.onFloor()) {
                Direction face = s.face();
                BlockPos below = pos.below();
                if (runLength(level, pos, face) < MAX_RUN) run(level, below, face, random, s.cx());
            } else {
                // at the edge of a drop: it runs down the side
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos side = pos.relative(d);
                    if (level.getBlockState(side).isAir() && random.nextInt(4) == 0) {
                        Direction face = d;
                        float across = acrossOnWall(face, s.cx(), s.cy());
                        run(level, side.below(), face, random, across);
                    }
                }
            }
        }
    }

    /** Where (across, to the right as you look at it) a point on the floor of a block lands on a wall facing {@code face} just past it. */
    private static float acrossOnWall(Direction face, float x, float z) {
        Direction right = face.getCounterClockWise();
        float along = right.getAxis() == Direction.Axis.X ? x : z;
        return Mth.clamp(right.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along : 1 - along, 0.15f, 0.85f);
    }

    /** How many blocks in a row (this one and up) have blood on the wall facing {@code face}. */
    private static int runLength(BlockGetter level, BlockPos pos, Direction face) {
        int n = 0;
        for (BlockPos p = pos; n < MAX_RUN && level.getBlockEntity(p) instanceof BloodBlockEntity be && be.hasWall(face); p = p.above()) n++;
        return n;
    }

    /** Rain-thinned blood running down the wall facing {@code face}, in the space at {@code pos}. */
    private static void run(ServerLevel level, BlockPos pos, Direction face, RandomSource random, float across) {
        if (!room(level, pos) || !holds(level, pos, face)) return;
        if (level.getBlockEntity(pos) instanceof BloodBlockEntity be && be.has(BloodBlockEntity.RUN, (byte) face.get3DDataValue())) return;
        float size = 0.55f + random.nextFloat() * 0.35f;
        place(level, pos, new Splat(BloodBlockEntity.RUN, design(random, BloodBlockEntity.RUN), (byte) face.get3DDataValue(),
                random.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS, 0f,
                Mth.clamp(across + (random.nextFloat() - 0.5f) * 0.2f, size * 0.3f, 1 - size * 0.3f), 0.5f, size, level.getGameTime(), 0f), true);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof BloodBlockEntity be)) return;
        boolean rain = level.isRainingAt(pos);
        long now = level.getGameTime();
        for (Splat s : be.splats()) {
            if (s.onFloor() || s.kind() == BloodBlockEntity.RUN) continue;
            float age = be.age(s, now);
            // fresh blood on a wall drips; in the rain, it runs
            boolean dripping = age < 300 || (rain && age < BloodBlockEntity.LIFETIME * 0.5f);
            if (!dripping || random.nextInt(rain ? 6 : 14) != 0) continue;
            Direction face = s.face();
            Direction right = face.getCounterClockWise();
            float a = Mth.clamp(s.cx() + (random.nextFloat() - 0.5f) * s.size() * 0.4f, 0.05f, 0.95f);
            float b = Mth.clamp(s.cy() + s.size() * 0.25f, 0.05f, 0.98f);
            double along = right.getAxisDirection() == Direction.AxisDirection.POSITIVE ? a : 1 - a;
            double depth = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0.04 : 0.96;
            double x = pos.getX() + (face.getAxis() == Direction.Axis.X ? depth : along);
            double z = pos.getZ() + (face.getAxis() == Direction.Axis.Z ? depth : along);
            level.addParticle(ModParticles.BLOOD_DROP.get(), x, pos.getY() + 1 - b, z, 0, -0.02, 0);
        }
    }

    // ---------------------------------------------------------------- making it

    private static short design(RandomSource random, int kind) {
        return (short) random.nextInt(BloodBlockEntity.designs(kind));
    }

    /**
     * A splatter on the floor of the empty space {@code pos} (just above the ground): {@code kind} (a random design of it),
     * centred {@code cx, cz} across that block (0..1, or past it), turned {@code rot} radians (0: as drawn, the top of
     * the picture north; a spray flies that way), {@code size} blocks across. It reaches onto the floor around as far
     * as the design does. True if any of it landed.
     */
    public static boolean floor(Level level, BlockPos pos, RandomSource random, int kind, float cx, float cz, float rot, float size, byte flip) {
        return place(level, pos, new Splat((byte) kind, design(random, kind), BloodBlockEntity.FLOOR, flip, rot, cx, cz, size, level.getGameTime(), 0f), false);
    }

    /**
     * A splatter on the wall facing {@code face}, seen from the empty space {@code pos} in front of it, centred
     * {@code across} (to the right, as you look at the wall) and {@code down} (from the top of the block). Upright: blood
     * runs down. It reaches onto the wall around it as far as the design does.
     */
    public static boolean wall(Level level, BlockPos pos, Direction face, RandomSource random, int kind, float across, float down, float size, byte flip) {
        return place(level, pos, new Splat((byte) kind, design(random, kind), (byte) face.get3DDataValue(), flip, 0f, across, down, size,
                level.getGameTime(), 0f), false);
    }

    /**
     * The old way to stain a block: {@code kind} {@link #SOAKED} (the middle of a big pool), {@link #EDGE} or
     * {@link #CORNER} (its ragged edge; facing the middle, or naming the corner it's in: north = north-west, clockwise),
     * {@link #POOL} (a puddle of its own) or {@link #SPRAY} (flung the way it faces, reaching past this block).
     */
    public static boolean splash(Level level, BlockPos pos, RandomSource random, int kind, Direction facing) {
        float toward = (float) Math.atan2(facing.getStepZ(), facing.getStepX()) + Mth.HALF_PI;
        byte mirror = random.nextBoolean() ? BloodBlockEntity.MIRROR : BloodBlockEntity.AS_IS;
        return switch (kind) {
            case BloodBlockEntity.SPRAY -> floor(level, pos, random, kind, 0.3f + random.nextFloat() * 0.4f, 0.3f + random.nextFloat() * 0.4f,
                    toward + (float) random.nextGaussian() * 0.35f, 0.8f + random.nextFloat() * 0.6f, mirror);
            case BloodBlockEntity.POOL -> floor(level, pos, random, kind, 0.5f, 0.5f, random.nextFloat() * Mth.TWO_PI, 1.1f + random.nextFloat() * 0.7f, mirror);
            case BloodBlockEntity.SOAKED -> floor(level, pos, random, kind, 0.5f, 0.5f, random.nextInt(4) * Mth.HALF_PI, 1f, mirror);
            case BloodBlockEntity.EDGE -> floor(level, pos, random, kind, 0.5f, 0.5f, toward, 1f, mirror);
            case BloodBlockEntity.CORNER -> floor(level, pos, random, kind, 0.5f, 0.5f, toward,
                    1f, random.nextBoolean() ? BloodBlockEntity.TRANSPOSE : BloodBlockEntity.AS_IS);
            default -> false;
        };
    }

    /**
     * Puts {@code s} into every block its design reaches (from {@code origin}, along its floor or wall), each block
     * drawing only its own part. Only into empty air (or blood) that has something to lie on.
     */
    private static boolean place(Level level, BlockPos origin, Splat s, boolean originOnly) {
        boolean landed = false;
        LongSet reached = reach(s);
        Direction plane = s.onFloor() ? Direction.UP : s.face();
        Direction right = s.onFloor() ? Direction.EAST : s.face().getCounterClockWise();
        Direction down = s.onFloor() ? Direction.SOUTH : Direction.DOWN;
        for (long key : reached) {
            int da = (int) (key >> 32), db = (int) key;
            if (originOnly && (da != 0 || db != 0)) continue;
            BlockPos p = origin.relative(right, da).relative(down, db);
            if (!level.isLoaded(p) || !room(level, p) || !holds(level, p, plane)) continue;
            if (!level.getBlockState(p).is(ModBlocks.BLOOD.get())) {
                if (!level.setBlock(p, ModBlocks.BLOOD.get().defaultBlockState(), Block.UPDATE_ALL)) continue;
            }
            if (level.getBlockEntity(p) instanceof BloodBlockEntity be) {
                be.add(s.shifted(da, db));
                landed = true;
            }
        }
        return landed;
    }

    /** Which blocks (along, down from the one it's centred in... as offsets) a splatter's blood reaches. */
    private static LongSet reach(Splat s) {
        LongSet out = new LongOpenHashSet();
        long mask = BloodBlockEntity.mask(s.kind(), s.design());
        float cos = Mth.cos(s.rot()), sin = Mth.sin(s.rot());
        for (int bit = 0; bit < 64; bit++) {
            if ((mask >>> bit & 1L) == 0) continue;
            int row = bit >> 3, col = bit & 7;
            for (int corner = 0; corner < 4; corner++) {
                // a corner of this eighth of the picture, just inside it
                float tu = (col + 0.5f + ((corner & 1) == 0 ? -0.45f : 0.45f)) / 8f;
                float tv = (row + 0.5f + ((corner & 2) == 0 ? -0.45f : 0.45f)) / 8f;
                float su = tu, sv = tv;
                if (s.flip() == BloodBlockEntity.MIRROR) su = 1 - tu;
                else if (s.flip() == BloodBlockEntity.TRANSPOSE) { su = tv; sv = tu; }
                float gx = (su - 0.5f) * s.size(), gy = (sv - 0.5f) * s.size();
                float x = s.cx() + gx * cos - gy * sin, y = s.cy() + gx * sin + gy * cos;
                out.add(((long) Mth.floor(x) << 32) | (Mth.floor(y) & 0xFFFFFFFFL));
            }
        }
        return out;
    }

    @Nullable
    public static BloodBlockEntity at(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BloodBlockEntity be ? be : null;
    }
}
