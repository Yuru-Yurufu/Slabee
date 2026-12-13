package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.persistence.ComponentStateCodec.Family;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;

public class DoubleVerticalSlabBlockEntity extends AbstractDoubleSlabBlockEntity {
    public DoubleVerticalSlabBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DOUBLE_VERTICAL_SLAB_BLOCK_ENTITY, pos, state, Family.VERTICAL,
                ModBlocks.PURPLE_CONCRETE_VERTICAL_SLAB, ModBlocks.BLACK_CONCRETE_VERTICAL_SLAB);
    }

    public String getAxis() {
        return getCachedState().get(DoubleVerticalSlabBlock.AXIS).asString();
    }

    @Override
    protected boolean isRenderDataX() {
        return isX();
    }

    public boolean isX() {
        return getCachedState().get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.X;
    }

    @Override
    public VoxelShape getPositiveOutlineShape() {
        if (positiveSlabState.getBlock() instanceof MudVerticalSlabBlock) return positiveSlabState.getOutlineShape(world, pos);
        if (ModBlocks.hasLoweredSoilSurface(this.positiveSlabState)) {
            if (isX()) {
                return DirtPathVerticalSlabBlock.EAST;
            } else {
                return DirtPathVerticalSlabBlock.SOUTH;
            }
        } else {
            if (isX()) {
                return VerticalSlabBlock.EAST;
            } else {
                return VerticalSlabBlock.SOUTH;
            }
        }
    }

    @Override
    public VoxelShape getNegativeOutlineShape() {
        if (negativeSlabState.getBlock() instanceof MudVerticalSlabBlock) return negativeSlabState.getOutlineShape(world, pos);
        if (ModBlocks.hasLoweredSoilSurface(this.negativeSlabState)) {
            if (isX()) {
                return DirtPathVerticalSlabBlock.WEST;
            } else {
                return DirtPathVerticalSlabBlock.NORTH;
            }
        } else {
            if (isX()) {
                return VerticalSlabBlock.WEST;
            } else {
                return VerticalSlabBlock.NORTH;
            }
        }
    }

}
