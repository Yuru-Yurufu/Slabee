package com.forestotzka.yurufu.slabee.a1;

import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.util.math.random.Random;

/** 水柱には何も保存せず、同じ x/z の根元を読む。負・正は西／東または北／南。 */
public record ColumnField(boolean alongX, int negative, int positive) {
    static final double EPSILON = 1e-9;

    public static ColumnField read(BlockView view, BlockPos pos) {
        BlockPos.Mutable base = pos.mutableCopy();
        BlockState state;
        do {
            state = view.getBlockState(base.move(Direction.DOWN));
        } while (state.isOf(Blocks.BUBBLE_COLUMN));

        if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            boolean x = state.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.X;
            if (view.getBlockEntityRenderData(base) instanceof DoubleSlabRenderData data) {
                return new ColumnField(x, sign(data.negative()), sign(data.positive()));
            }
            return new ColumnField(x, 0, 0);
        }
        int sign = sign(state);
        if (sign == 0 || state.get(VerticalSlabBlock.IS_DOUBLE)) return null;
        Direction side = state.get(VerticalSlabBlock.FACING);
        boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
        return new ColumnField(side.getAxis() == Direction.Axis.X, positive ? 0 : sign, positive ? sign : 0);
    }

    private static int sign(BlockState state) {
        if (state != null && state.isOf(ModBlocks.SOUL_SAND_VERTICAL_SLAB)) return 1;
        if (state != null && state.isOf(ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB)) return -1;
        return 0;
    }

    public int direction(double x, double z) {
        return (alongX ? x : z) < 0.5 ? negative : positive;
    }

    public record Trace(double x, double y, double z, double step) {
        public static final int LIFETIME = 12;
    }

    public Trace sample(int side, Random random) {
        double along = 0.08 + 0.5 * side + random.nextDouble() * 0.34;
        double across = 0.08 + random.nextDouble() * 0.84;
        double x = alongX ? along : across;
        double z = alongX ? across : along;
        int sign = direction(x, z);
        return sign == 0 ? null : new Trace(x, sign > 0 ? 0.12 : 0.88, z, 0.055 * sign);
    }

    public Weights weights(BlockPos pos, Box box) {
        double minX = box.minX - pos.getX(), maxX = box.maxX - pos.getX();
        double minZ = box.minZ - pos.getZ(), maxZ = box.maxZ - pos.getZ();
        double min = alongX ? minX : minZ, max = alongX ? maxX : maxZ;
        double across = alongX ? overlap(minZ, maxZ, 0, 1) : overlap(minX, maxX, 0, 1);
        double area = box.getLengthX() * box.getLengthZ();
        if (area <= 0) return new Weights(0, 0);
        double scale = across / area;
        double n = overlap(min, max, 0, 0.5) * scale;
        double p = overlap(min, max, 0.5, 1) * scale;
        return new Weights((negative == 1 ? n : 0) + (positive == 1 ? p : 0),
                (negative == -1 ? n : 0) + (positive == -1 ? p : 0));
    }

    private static double overlap(double min, double max, double a, double b) {
        return Math.max(0, Math.min(max, b) - Math.max(min, a));
    }

    public record Weights(double up, double down) {
        // 同じ初速から両方の上限を適用し、速度差を合成する。
        double delta(double v, boolean surface) {
            double rise = Math.min(surface ? 1.8 : 0.7, v + (surface ? 0.1 : 0.06));
            double sink = Math.max(surface ? -0.9 : -0.3, v - 0.03);
            return up * (rise - v) + down * (sink - v);
        }

        public double boatLaunch(double v, boolean player) {
            double delta = up * ((player ? 2.7 : 0.6) - v) - down * 0.7;
            return Math.abs(delta) < EPSILON ? v : v + delta;
        }

        Weights plus(Weights other) {
            return new Weights(up + other.up, down + other.down);
        }
    }
}
