package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.MushroomFaces;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.state.StateManager;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldAccess;
import org.jetbrains.annotations.Nullable;

public class MushroomSlabBlock extends SlabBlock {
    public MushroomSlabBlock(Settings settings) {
        super(settings);
        setDefaultState(MushroomFaces.outside(getDefaultState()));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        MushroomFaces.append(builder);
    }

    @Override
    public @Nullable BlockState getPlacementState(ItemPlacementContext ctx) {
        BlockState state = super.getPlacementState(ctx);
        if (state == null || !state.isOf(this) || state == ctx.getWorld().getBlockState(ctx.getBlockPos())) return state;
        return MushroomFaces.onPlacement(state, ctx.getWorld(), ctx.getBlockPos());
    }

    @Override
    protected BlockState getStateForNeighborUpdate(BlockState state, Direction face, BlockState neighbor, WorldAccess world,
                                                    BlockPos pos, BlockPos neighborPos) {
        state = super.getStateForNeighborUpdate(state, face, neighbor, world, pos, neighborPos);
        return MushroomFaces.contact(state, face, neighbor, world, neighborPos);
    }

    @Override
    protected BlockState rotate(BlockState state, BlockRotation rotation) {
        return MushroomFaces.transform(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, BlockMirror mirror) {
        return MushroomFaces.transform(state, mirror::apply);
    }
}
