package com.forestotzka.yurufu.slabee.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.SlabBlock;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public class FarmlandSlabBlock extends SlabBlock {
    private static final MapCodec<FarmlandSlabBlock> CODEC = createCodec(FarmlandSlabBlock::new);
    static final VoxelShape DOUBLE_SHAPE = Block.createCuboidShape(0, 0, 0, 16, 15, 16);

    public FarmlandSlabBlock(Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(FarmlandBlock.MOISTURE, 0));
    }

    @Override
    public MapCodec<? extends SlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        super.appendProperties(builder);
        builder.add(FarmlandBlock.MOISTURE);
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return switch (state.get(TYPE)) {
            case BOTTOM -> DirtPathSlabBlock.BOTTOM_SHAPE;
            case TOP -> DirtPathSlabBlock.TOP_SHAPE;
            case DOUBLE -> DOUBLE_SHAPE;
        };
    }
}
