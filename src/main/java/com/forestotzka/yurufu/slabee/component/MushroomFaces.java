package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.*;
import net.minecraft.block.*;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

import java.util.function.UnaryOperator;

import static net.minecraft.block.ConnectingBlock.FACING_PROPERTIES;

/** A false bit records past contact, even when that face is exposed again. */
public final class MushroomFaces {
    private MushroomFaces() {}

    public static boolean isHalf(Block block) {
        return block instanceof MushroomSlabBlock || block instanceof MushroomVerticalSlabBlock;
    }

    public static void append(StateManager.Builder<Block, BlockState> builder) {
        FACING_PROPERTIES.values().forEach(property -> builder.add(property));
    }

    public static BlockState outside(BlockState state) {
        for (var property : FACING_PROPERTIES.values()) state = state.with(property, true);
        return state;
    }

    public static BlockState transform(BlockState state, UnaryOperator<Direction> transform) {
        BlockState result = state;
        for (Direction direction : Direction.Type.HORIZONTAL) {
            result = result.with(FACING_PROPERTIES.get(transform.apply(direction)), state.get(FACING_PROPERTIES.get(direction)));
        }
        if (state.contains(VerticalSlabBlock.FACING)) {
            result = result.with(VerticalSlabBlock.FACING, transform.apply(state.get(VerticalSlabBlock.FACING)));
        }
        return result;
    }

    /** Occupied half of the cell, or null for a full cube. */
    public static @Nullable Direction occupiedSide(BlockState state) {
        if (state.contains(Properties.SLAB_TYPE)) {
            return switch (state.get(Properties.SLAB_TYPE)) {
                case TOP -> Direction.UP;
                case BOTTOM -> Direction.DOWN;
                case DOUBLE -> null;
            };
        }
        if (state.contains(VerticalSlabBlock.FACING) && !state.get(VerticalSlabBlock.IS_DOUBLE)) {
            return state.get(VerticalSlabBlock.FACING);
        }
        return null;
    }

    public static BlockState onPlacement(BlockState state, BlockView world, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.offset(direction);
            state = contact(state, direction, world.getBlockState(neighbor), world, neighbor);
        }
        return state;
    }

    public static BlockState stacked(BlockState state, BlockState partner, boolean placed, BlockView world, BlockPos pos) {
        if (!isHalf(state.getBlock())) return state;
        if (placed) state = onPlacement(state, world, pos);
        if (state.isOf(partner.getBlock())) {
            Direction seam = occupiedSide(state).getOpposite();
            state = state.with(FACING_PROPERTIES.get(seam), false);
        }
        return state;
    }

    public static BlockState contact(BlockState state, Direction face, BlockState neighbor, BlockView world, BlockPos neighborPos) {
        var bit = FACING_PROPERTIES.get(face);
        if (!state.get(bit)) return state;
        Block material = ModBlockMap.toOriginal(state.getBlock());
        if (material == null) return state;
        VoxelShape covering;
        if (neighbor.getBlock() instanceof AbstractDoubleSlabBlock) {
            if (!(world.getBlockEntity(neighborPos) instanceof AbstractDoubleSlabBlockEntity pair)
                    || !pair.hasDecodedPair()) return state;
            var a = materialShape(pair.getPositiveSlabState(), material, world, neighborPos);
            var b = materialShape(pair.getNegativeSlabState(), material, world, neighborPos);
            covering = VoxelShapes.union(a, b);
        } else {
            covering = materialShape(neighbor, material, world, neighborPos);
        }
        if (covering.isEmpty()) return state;
        var shape = state.getOutlineShape(world, neighborPos.offset(face.getOpposite()));
        return VoxelShapes.isSideCovered(shape, covering, face) ? state.with(bit, false) : state;
    }

    private static VoxelShape materialShape(BlockState other, Block material, BlockView world, BlockPos pos) {
        if (other.isOf(material)) return VoxelShapes.fullCube();
        if (isHalf(other.getBlock()) && ModBlockMap.toOriginal(other.getBlock()) == material) {
            return other.getOutlineShape(world, pos);
        }
        return VoxelShapes.empty();
    }
}
