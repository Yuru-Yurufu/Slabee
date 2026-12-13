package com.forestotzka.yurufu.slabee.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

public class DoubleSlabBlock extends AbstractDoubleSlabBlock {
    protected static final VoxelShape DOWN_OPAQUE_SHAPE = Block.createCuboidShape(0.0, 0.0, 0.0, 16.0, 8.0001, 16.0);
    protected static final VoxelShape UP_OPAQUE_SHAPE = Block.createCuboidShape(0.0, 7.9999, 0.0, 16.0, 16.0, 16.0);

    public DoubleSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends DoubleSlabBlock> getCodec() {
        return createCodec(DoubleSlabBlock::new);
    }

    @Override
    public @Nullable BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new DoubleSlabBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getCullingShape(BlockState state, BlockView world, BlockPos pos) {
        return switch (calcCullingShapeType(state)) {
            case FULL -> VoxelShapes.fullCube();
            case POSITIVE -> (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity e && ModBlocks.hasLoweredSoilSurface(e.getPositiveSlabState())) ? DirtPathSlabBlock.TOP_SHAPE : UP_OPAQUE_SHAPE;
            case NEGATIVE -> (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity e && ModBlocks.hasLoweredSoilSurface(e.getNegativeSlabState())) ? DirtPathSlabBlock.BOTTOM_SHAPE : DOWN_OPAQUE_SHAPE;
            default -> VoxelShapes.empty();
        };
    }

    public static VoxelShape getLightingShape(BlockState state, BlockView world, BlockPos pos) {
        return switch (calcLightingShapeType(state)) {
            case FULL -> VoxelShapes.fullCube();
            case POSITIVE -> (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity e && ModBlocks.hasLoweredSoilSurface(e.getPositiveSlabState())) ? DirtPathSlabBlock.TOP_SHAPE : UP_OPAQUE_SHAPE;
            case NEGATIVE -> (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity e && ModBlocks.hasLoweredSoilSurface(e.getNegativeSlabState())) ? DirtPathSlabBlock.BOTTOM_SHAPE : DOWN_OPAQUE_SHAPE;
            default -> VoxelShapes.empty();
        };
    }

    protected VoxelShape getSidesShape(BlockState state, BlockView world, BlockPos pos) {
        if (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity entity) {
            if (ModBlocks.hasLoweredSoilSurface(entity.getPositiveSlabState())) {
                return DIRT_PATH_COLLISION_SHAPE;
            }
        }

        return VoxelShapes.fullCube();
    }

    protected VoxelShape getCameraCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity entity) {
            if (ModBlocks.hasLoweredSoilSurface(entity.getPositiveSlabState())) {
                return DIRT_PATH_COLLISION_SHAPE;
            }
        }

        return VoxelShapes.fullCube();
    }

    @Override
    protected VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        if (world.getBlockEntity(pos) instanceof DoubleSlabBlockEntity entity) {
            if (ModBlocks.hasLoweredSoilSurface(entity.getPositiveSlabState())) {
                return DIRT_PATH_COLLISION_SHAPE;
            }
        }

        return VoxelShapes.fullCube();
    }

    public static boolean canPlaceAt(BlockState state) {
        return !state.isSolid() || state.getBlock() instanceof FenceGateBlock;
    }
}
