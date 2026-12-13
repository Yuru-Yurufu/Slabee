package com.forestotzka.yurufu.slabee.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;

public class MudVerticalSlabBlock extends VerticalSlabBlock {
    private static final MapCodec<MudVerticalSlabBlock> CODEC = createCodec(MudVerticalSlabBlock::new);

    public MudVerticalSlabBlock(Settings settings) { super(settings); }

    @Override
    public MapCodec<? extends VerticalSlabBlock> getCodec() { return CODEC; }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (state.get(IS_DOUBLE)) return MudSlabBlock.FULL;
        return switch (state.get(FACING)) {
            case EAST -> SoulSandVerticalSlabBlock.COLLISION_SHAPE_EAST;
            case WEST -> SoulSandVerticalSlabBlock.COLLISION_SHAPE_WEST;
            case NORTH -> SoulSandVerticalSlabBlock.COLLISION_SHAPE_NORTH;
            default -> SoulSandVerticalSlabBlock.COLLISION_SHAPE_SOUTH;
        };
    }
}
