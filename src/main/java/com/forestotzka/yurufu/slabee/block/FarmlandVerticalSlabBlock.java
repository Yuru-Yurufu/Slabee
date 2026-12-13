package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.FarmlandComponents;
import com.forestotzka.yurufu.slabee.component.SoilSurface;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

public class FarmlandVerticalSlabBlock extends VerticalSlabBlock {
    private static final MapCodec<FarmlandVerticalSlabBlock> CODEC = createCodec(FarmlandVerticalSlabBlock::new);

    public FarmlandVerticalSlabBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(FarmlandBlock.MOISTURE, 0));
    }

    @Override
    public MapCodec<? extends VerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(FarmlandBlock.MOISTURE);
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        FarmlandComponents.randomTick(world, pos, state);
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onBlockAdded(state, world, pos, oldState, notify);
        if (!world.isClient && SoilSurface.farmlandCovered(world, pos, state)) world.scheduleBlockTick(pos, this, 1);
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighbor,
                                                   WorldAccess world, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.UP && !world.isClient() && SoilSurface.farmlandCovered(world, pos, state)) {
            world.scheduleBlockTick(pos, this, 1);
        }
        return super.getStateForNeighborUpdate(state, direction, neighbor, world, pos, neighborPos);
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        FarmlandComponents.checkCover(world, pos, state);
    }

    @Override
    public void onLandedUpon(World world, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
        if (world instanceof ServerWorld server) FarmlandComponents.land(server, pos, state, entity, fallDistance);
        super.onLandedUpon(world, state, pos, entity, fallDistance);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (state.get(IS_DOUBLE)) return FarmlandSlabBlock.DOUBLE_SHAPE;
        return switch (state.get(FACING)) {
            case EAST -> DirtPathVerticalSlabBlock.EAST;
            case WEST -> DirtPathVerticalSlabBlock.WEST;
            case SOUTH -> DirtPathVerticalSlabBlock.SOUTH;
            default -> DirtPathVerticalSlabBlock.NORTH;
        };
    }
}
