package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** スロットと向き・範囲の対応（virtual-components.md「Canonical slot mapping」） */
public final class ComponentGeometry {
    /** ヒット位置を面の内側へずらす量。面ちょうどの座標で、隣のスロットと迷わないようにする */
    static final double HIT_INSET = 1.0E-4;

    private ComponentGeometry() {}

    /** ダブルハーフのスロットが占める側 */
    public static Direction doubleSide(Direction.Axis axis, ComponentLocation location) {
        boolean positive = location == ComponentLocation.POSITIVE;
        return switch (axis) {
            case Y -> positive ? Direction.UP : Direction.DOWN;
            case X -> positive ? Direction.EAST : Direction.WEST;
            case Z -> positive ? Direction.SOUTH : Direction.NORTH;
        };
    }

    /** セルの軸上の座標（0〜1）がスロットの境目より正の側か。境目ちょうどは NEGATIVE（既存の判定 {@code > 0.5} と同じ） */
    static boolean isPositive(double local) {
        return local > 0.5;
    }

    static double along(Vec3d vec, Direction.Axis axis) {
        return vec.getComponentAlongAxis(axis);
    }

    static Box halfBox(Direction side) {
        return switch (side) {
            case UP -> new Box(0.0, 0.5, 0.0, 1.0, 1.0, 1.0);
            case DOWN -> new Box(0.0, 0.0, 0.0, 1.0, 0.5, 1.0);
            case EAST -> new Box(0.5, 0.0, 0.0, 1.0, 1.0, 1.0);
            case WEST -> new Box(0.0, 0.0, 0.0, 0.5, 1.0, 1.0);
            case SOUTH -> new Box(0.0, 0.0, 0.5, 1.0, 1.0, 1.0);
            case NORTH -> new Box(0.0, 0.0, 0.0, 1.0, 1.0, 0.5);
        };
    }

    /** ダブルハーフの中身を、単体のハーフとしての状態に揃える */
    public static BlockState normalizeDoubleState(BlockState state, Direction side) {
        BlockState result = state;
        if (result.getBlock() instanceof SlabBlock && result.contains(Properties.SLAB_TYPE)) {
            result = result.with(Properties.SLAB_TYPE, side == Direction.UP ? SlabType.TOP : SlabType.BOTTOM);
        }
        if (result.getBlock() instanceof VerticalSlabBlock && result.contains(VerticalSlabBlock.FACING)) {
            result = result.with(VerticalSlabBlock.FACING, side);
        }
        if (result.contains(Properties.WATERLOGGED)) {
            result = result.with(Properties.WATERLOGGED, false);
        }
        if (result.contains(VerticalSlabBlock.IS_DOUBLE)) {
            result = result.with(VerticalSlabBlock.IS_DOUBLE, false);
        }
        return result;
    }
}
