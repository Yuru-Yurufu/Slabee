package com.forestotzka.yurufu.slabee.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public class MudSlabBlock extends SlabBlock {
    private static final MapCodec<MudSlabBlock> CODEC = createCodec(MudSlabBlock::new);
    static final VoxelShape FULL = Block.createCuboidShape(0, 0, 0, 16, 14, 16);

    public MudSlabBlock(Settings settings) { super(settings); }

    @Override
    public MapCodec<? extends SlabBlock> getCodec() { return CODEC; }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return switch (state.get(TYPE)) {
            case BOTTOM -> SoulSandSlabBlock.COLLISION_SHAPE_BOTTOM;
            case TOP -> SoulSandSlabBlock.COLLISION_SHAPE_TOP;
            case DOUBLE -> FULL;
        };
    }
}
