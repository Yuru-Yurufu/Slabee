package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.falling.ConcretePowderHardening;
import com.forestotzka.yurufu.slabee.falling.FallingTransfer;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

public final class GravityVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<GravityVerticalSlabBlock> CODEC = createCodec(GravityVerticalSlabBlock::new);

    @Override
    public MapCodec<GravityVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    public GravityVerticalSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        return ConcretePowderHardening.placement(ctx, super.getPlacementState(ctx));
    }

    @Override
    public boolean tryFillWithFluid(WorldAccess world, BlockPos pos, BlockState state, FluidState fluid) {
        boolean filled = super.tryFillWithFluid(world, pos, state, fluid);
        if (filled) ConcretePowderHardening.afterFill(world, pos, this);
        return filled;
    }

    @Override
    protected void onBlockAdded(BlockState state, World world, BlockPos pos, BlockState old, boolean moved) {
        super.onBlockAdded(state, world, pos, old, moved);
        FallingTransfer.schedulePlacement(world, pos, this);
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighbor, WorldAccess world,
                                                   BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.DOWN) FallingTransfer.schedule(world, pos, this);
        var updated = super.getStateForNeighborUpdate(state, direction, neighbor, world, pos, neighborPos);
        return ConcretePowderHardening.single(world, pos, updated, false);
    }

    @Override
    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        FallingTransfer.gravityTick(world, pos);
    }
}
