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
    public static final IntegerProperty SHAPE = IntegerProperty.create("shape", 0, 3);
    private static final VoxelShape FLAT = Block.box(0, 0, 0, 16, 0.5, 16);

    public PuddleBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SHAPE, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAPE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FLAT;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    /** It dries: quickly in the sun, slowly in shade or at night; not while it's raining on it. */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.isRainingAt(pos.above())) return;
        boolean sun = level.isDay() && !level.isRaining() && level.canSeeSky(pos.above());
        if (random.nextInt(sun ? 3 : 24) == 0) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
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
        for (int i = 0; i < 2; i++) {
            level.addParticle(ParticleTypes.SPLASH, pos.getX() + random.nextDouble(), pos.getY() + 0.08, pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
    }
}
