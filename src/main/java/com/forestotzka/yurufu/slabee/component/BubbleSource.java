package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

/** 西／北が負側、東／南が正側。各値の符号は流れの向き、絶対値は厚さによる強さ。 */
public record BubbleSource(boolean alongX, double negative, double positive) {
    private static BubbleSource uniform(double strength) {
        return new BubbleSource(true, strength, strength);
    }

    public static @Nullable BubbleSource read(BlockView view, BlockPos pos) {
        BlockPos.Mutable base = pos.mutableCopy();
        BlockState state;
        do {
            state = view.getBlockState(base.move(Direction.DOWN));
        } while (state.isOf(Blocks.BUBBLE_COLUMN));

        return atBase(view, base, state);
    }

    /** バニラの柱は null。中身がまだ届いていないダブルは流れのない領域として扱う。 */
    public static @Nullable BubbleSource atBase(BlockView view, BlockPos pos, BlockState state) {
        boolean container = state.getBlock() instanceof AbstractDoubleSlabBlock;
        if (!container && !isSourceHalf(state.getBlock())) return null;
        var cell = ComponentLookup.resolve(view, pos, state).orElse(null);
        // TYPE=DOUBLE／IS_DOUBLE の同素材ブロックは高さ1。
        if (cell == null) return uniform(sign(state.getBlock()));
        if (cell.axis() != Direction.Axis.Y) return vertical(cell);
        if (cell.isDouble()) {
            int top = sign(cell.components().getFirst().state().getBlock());
            int bottom = sign(cell.components().getLast().state().getBlock());
            return uniform(top == bottom ? top : top * .5);
        }
        int material = sign(cell.single().state().getBlock());
        if (cell.single().side() == Direction.UP) return uniform(material * .5);
        // 下付きだけが一段下の上面までつながる。縦ハーフの上では半面ずつ厚さが異なる。
        var below = pos.down();
        var support = topMaterials(view, below);
        return new BubbleSource(support.alongX, support.negative == material ? material : material * .5,
                support.positive == material ? material : material * .5);
    }

    private static BubbleSource topMaterials(BlockView view, BlockPos pos) {
        var state = view.getBlockState(pos);
        var cell = ComponentLookup.resolve(view, pos, state).orElse(null);
        if (cell == null) return uniform(sign(state.getBlock()));
        if (cell.axis() != Direction.Axis.Y) return vertical(cell);
        var top = cell.components().getFirst();
        return uniform(top.side() == Direction.UP ? sign(top.state().getBlock()) : 0);
    }

    private static BubbleSource vertical(ComponentContainer cell) {
        int negative = 0, positive = 0;
        for (var half : cell.components()) {
            int material = sign(half.state().getBlock());
            if (half.side().getDirection() == Direction.AxisDirection.POSITIVE) positive = material;
            else negative = material;
        }
        return new BubbleSource(cell.axis() == Direction.Axis.X, negative, positive);
    }

    public boolean active() {
        return negative != 0 || positive != 0;
    }

    public static boolean isSourceHalf(Block block) {
        return (block instanceof SlabBlock || block instanceof VerticalSlabBlock) && sign(block) != 0;
    }

    private static int sign(Block block) {
        if (block == Blocks.SOUL_SAND || block == ModBlocks.SOUL_SAND_SLAB || block == ModBlocks.SOUL_SAND_VERTICAL_SLAB) return 1;
        if (block == Blocks.MAGMA_BLOCK || block == ModBlocks.MAGMA_BLOCK_SLAB || block == ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB) return -1;
        return 0;
    }

    public double strengthAt(double x, double z) {
        return (alongX ? x : z) < .5 ? negative : positive;
    }

    public record Trace(double x, double y, double z, double step) {
        public static final int LIFETIME = 12;
        public static final double FULL_STEP = .055;
    }

    public Trace sample(int side, Random random) {
        double along = 0.08 + 0.5 * side + random.nextDouble() * 0.34;
        double across = 0.08 + random.nextDouble() * 0.84;
        double strength = side == 0 ? negative : positive;
        return strength == 0 ? null : new Trace(alongX ? along : across, strength > 0 ? .12 : .88,
                alongX ? across : along, Trace.FULL_STEP * strength);
    }

    public boolean touches(BlockPos pos, Box box, boolean positiveSide) {
        double start = positiveSide ? .5 : 0;
        double x = pos.getX() + (alongX ? start : 0);
        double z = pos.getZ() + (alongX ? 0 : start);
        return box.maxX > x && box.minX < x + (alongX ? .5 : 1)
                && box.maxZ > z && box.minZ < z + (alongX ? 1 : .5);
    }
}
