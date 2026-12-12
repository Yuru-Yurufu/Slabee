package com.forestotzka.yurufu.slabee.a1;

import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;

/** 符号は向き、絶対値は厚さによる強さ。横ハーフは全幅で一つの発生源。 */
public record ColumnField(boolean alongX, boolean whole, double negative, double positive) {
    private static ColumnField uniform(double strength) {
        return new ColumnField(true, true, strength, strength);
    }

    public static ColumnField read(BlockView view, BlockPos pos) {
        BlockPos.Mutable base = pos.mutableCopy();
        BlockState state;
        do {
            state = view.getBlockState(base.move(Direction.DOWN));
        } while (state.isOf(Blocks.BUBBLE_COLUMN));

        if (state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
            if (!(view.getBlockEntityRenderData(base) instanceof DoubleSlabRenderData data)) return uniform(0);
            int top = sign(data.positive());
            return uniform(top == sign(data.negative()) ? top : top * 0.5);
        }
        if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK) || state.getBlock() instanceof VerticalSlabBlock) {
            if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK) || sign(state) != 0) return vertical(view, base, state);
            return null;
        }
        int sign = sign(state);
        if (!(state.getBlock() instanceof SlabBlock) || sign == 0) return null;
        SlabType type = state.get(SlabBlock.TYPE);
        if (type == SlabType.DOUBLE) return uniform(sign);
        if (type == SlabType.TOP) return uniform(sign * 0.5);
        // 下付きなら一段下の上面まで同じ素材が連続する部分だけ全力。
        base.move(Direction.DOWN);
        var below = view.getBlockState(base);
        if (below.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK) || below.getBlock() instanceof VerticalSlabBlock) {
            var support = vertical(view, base, below);
            return new ColumnField(support.alongX, true, sign == support.negative ? sign : sign * .5,
                    sign == support.positive ? sign : sign * .5);
        }
        if (below.isOf(ModBlocks.DOUBLE_SLAB_BLOCK) && view.getBlockEntityRenderData(base) instanceof DoubleSlabRenderData data) {
            below = data.positive();
        }
        boolean continues = sign(below) == sign && (!below.contains(SlabBlock.TYPE) || below.get(SlabBlock.TYPE) != SlabType.BOTTOM);
        return uniform(continues ? sign : sign * .5);
    }

    private static ColumnField vertical(BlockView view, BlockPos pos, BlockState state) {
        if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            boolean x = state.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.X;
            if (view.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData data) {
                return new ColumnField(x, false, sign(data.negative()), sign(data.positive()));
            }
            return uniform(0);
        }
        int sign = sign(state);
        if (state.get(VerticalSlabBlock.IS_DOUBLE)) return uniform(sign);
        Direction side = state.get(VerticalSlabBlock.FACING);
        boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
        return new ColumnField(side.getAxis() == Direction.Axis.X, false, positive ? 0 : sign, positive ? sign : 0);
    }

    private static int sign(BlockState state) {
        if (state == null) return 0;
        if (state.isOf(Blocks.SOUL_SAND) || state.isOf(ModBlocks.SOUL_SAND_SLAB) || state.isOf(ModBlocks.SOUL_SAND_VERTICAL_SLAB)) return 1;
        if (state.isOf(Blocks.MAGMA_BLOCK) || state.isOf(ModBlocks.MAGMA_BLOCK_SLAB) || state.isOf(ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB)) return -1;
        return 0;
    }

    public int direction(double x, double z) {
        return (int)Math.signum((alongX ? x : z) < 0.5 ? negative : positive);
    }

    public record Trace(double x, double y, double z, double step) {
        public static final int LIFETIME = 12;
    }

    public Trace sample(int side, Random random) {
        double along = 0.08 + 0.5 * side + random.nextDouble() * 0.34;
        double across = 0.08 + random.nextDouble() * 0.84;
        double strength = side == 0 ? negative : positive;
        return strength == 0 ? null : new Trace(alongX ? along : across, strength > 0 ? .12 : .88,
                alongX ? across : along, .055 * strength);
    }

    public double area(BlockPos pos, Box box, boolean positiveSide) {
        double start = positiveSide ? .5 : 0;
        double x = pos.getX(), z = pos.getZ();
        return overlap(box.minX, box.maxX, x + (alongX ? start : 0), x + (alongX ? start + .5 : 1))
                * overlap(box.minZ, box.maxZ, z + (alongX ? 0 : start), z + (alongX ? 1 : start + .5));
    }

    private static double overlap(double min, double max, double a, double b) {
        return Math.max(0, Math.min(max, b) - Math.max(min, a));
    }
}
