package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.persistence.ComponentStateCodec.Family;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;

public class DoubleSlabBlockEntity extends AbstractDoubleSlabBlockEntity {
    public DoubleSlabBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DOUBLE_SLAB_BLOCK_ENTITY, pos, state, Family.HORIZONTAL,
                ModBlocks.PURPLE_CONCRETE_SLAB, ModBlocks.BLACK_CONCRETE_SLAB);
    }

    @Override
    public VoxelShape getPositiveOutlineShape() {
        if (ModBlocks.hasLoweredSoilSurface(this.positiveSlabState)) {
            return DirtPathSlabBlock.TOP_SHAPE;
        } else {
            return Block.createCuboidShape(0.0, 8.0, 0.0, 16.0, 16.0, 16.0);
        }
    }

    @Override
    public VoxelShape getNegativeOutlineShape() {
        return Block.createCuboidShape(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
    }

}
