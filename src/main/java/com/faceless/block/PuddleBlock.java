package com.faceless.block;

import com.faceless.registry.ModSounds;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A puddle. They gather on open ground when it's been raining hard for a while (see world/Puddles), the rain dances on
 * them, they splash when something walks through, and on a dry day they shrink away in the sun (slowly at night or in
 * the shade). No item; nothing can be made of one.
 */
public class PuddleBlock extends Block {
    public static final MapCodec<PuddleBlock> CODEC = simpleCodec(PuddleBlock::new);
    /** Which neighbours are water too: north 1, east 2, south 4, west 8. The picture's shoreline runs along the sides that aren't. */
    public static final IntegerProperty MASK = IntegerProperty.create("mask", 0, 15);
    /** One of three shorelines, so a long edge doesn't repeat. */
    public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0, 2);
    /** How much water: 1 a puddle, 2 a pool (the film of wet that comes before either is never a block: see world/Puddles). */
    public static final IntegerProperty DEPTH = IntegerProperty.create("depth", 1, 2);
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    public PuddleBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(MASK, 0).setValue(VARIANT, 0).setValue(DEPTH, 1));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MASK, VARIANT, DEPTH);
    }

    /** Nothing to point at or punch: it's water lying on the ground, not a thing (and no black outline to give the block away). */
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return net.minecraft.world.phys.shapes.Shapes.empty();
    }

    /** Nothing in the chunk's own picture: client/PuddleSurface draws all standing water (it can make a mirror of it; the chunk can't). */
    @Override
    protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) {
        return net.minecraft.world.level.block.RenderShape.INVISIBLE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Water lies here: a puddle, or (on the server's word) under a plant. */
    public static boolean water(LevelReader level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof PuddleBlock
                || level instanceof ServerLevel server && com.faceless.world.Puddles.wet(server, pos);
    }

    public static int mask(LevelReader level, BlockPos pos) {
        int mask = 0;
        for (int i = 0; i < 4; i++) if (water(level, pos.relative(SIDES[i]))) mask |= 1 << i;
        return mask;
    }

    /** A puddle for this spot, joined to whatever water is next to it. */
    public static BlockState at(LevelReader level, BlockPos pos) {
        return com.faceless.registry.ModBlocks.PUDDLE.get().defaultBlockState().setValue(MASK, mask(level, pos))
                .setValue(VARIANT, Math.floorMod(pos.getX() * 7 + pos.getZ() * 13 + pos.getY(), 3));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return direction.getAxis().isHorizontal() ? state.setValue(MASK, mask(level, pos)) : state;
    }

    /** It goes when the ground is no longer wet enough to hold it (world/Puddles looks after the ones near players; this is for the rest). */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(4) == 0 && com.faceless.world.Puddles.spent(level, pos)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    /** Something walks through it: a splash. */
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (!(level instanceof ServerLevel server) || !(entity instanceof LivingEntity) || entity.isShiftKeyDown()) return;
        double moved = entity.getX() - entity.xOld, movedZ = entity.getZ() - entity.zOld;
        if (moved * moved + movedZ * movedZ < 0.0015 || entity.tickCount % 5 != 0) return;
        server.sendParticles(ParticleTypes.SPLASH, entity.getX(), pos.getY() + 0.1, entity.getZ(), 10, 0.25, 0.02, 0.25, 0.3);
        server.playSound(null, entity.getX(), entity.getY(), entity.getZ(), ModSounds.STEP_WET.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.25f);
    }

    /** The rain dancing on it. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!level.isRainingAt(pos.above())) return;
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.SPLASH, pos.getX() + random.nextDouble(), pos.getY() + 0.08, pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        // (the rings are drawn into the water itself when it's drawn as real water: then no ring particles are wanted)
        if (random.nextInt(2) == 0 && !com.faceless.client.ClientHooks.puddleRings()) {
            level.addParticle(com.faceless.registry.ModParticles.RIPPLE.get(), pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 0.02, pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0, 0, 0);
        }
    }
}
