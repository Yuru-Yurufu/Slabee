package com.forestotzka.yurufu.slabee.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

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
