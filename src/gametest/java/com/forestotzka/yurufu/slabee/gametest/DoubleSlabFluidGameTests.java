package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class DoubleSlabFluidGameTests implements FabricGameTest {
    private static final BlockPos BASE = new BlockPos(1, 2, 1);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void soulSandBlockUnderWater(TestContext ctx) {
        checkFullBlock(ctx, Blocks.SOUL_SAND);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void dirtPathBlockUnderWater(TestContext ctx) {
        checkFullBlock(ctx, Blocks.DIRT_PATH);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void upperSoulSandUnderWater(TestContext ctx) {
        checkPair(ctx, Blocks.SOUL_SAND, Direction.UP);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void upperDirtPathUnderWater(TestContext ctx) {
        checkPair(ctx, Blocks.DIRT_PATH, Direction.UP);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void verticalSoulSandUnderWater(TestContext ctx) {
        checkPair(ctx, Blocks.SOUL_SAND, Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "water_column")
    public void verticalDirtPathUnderWater(TestContext ctx) {
        checkPair(ctx, Blocks.DIRT_PATH, Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH);
    }

    private static void checkFullBlock(TestContext ctx, Block material) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BASE);
        world.setBlockState(pos, material.getDefaultState());
        waterColumn(world, pos);
        // 同じ水柱の下を空けた対照に、実際に水が流れ落ちるまで進める。
        var drain = pos.east(2);
        world.setBlockState(drain, Blocks.AIR.getDefaultState());
        waterColumn(world, drain);
        ctx.runAtTick(60, () -> {
            ctx.assertTrue(world.getFluidState(drain).isIn(FluidTags.WATER), "対照の空間に水が流れ込む");
            ctx.assertTrue(world.getBlockState(pos).isOf(material), "通常ブロックを保持 " + material);
            ctx.complete();
        });
    }

    private static void checkPair(TestContext ctx, Block material, Direction... sides) {
        var world = ctx.getWorld();
        for (int i = 0; i < sides.length; i++) {
            var pos = ctx.getAbsolutePos(BASE.add(2 * (i % 2), 0, 2 * (i / 2)));
            Direction side = sides[i];
            var subject = half(material, side);
            var stone = half(Blocks.STONE, side.getOpposite());
            pair(world, pos, side, subject, stone);
            BlockState outer = world.getBlockState(pos);
            var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
            waterColumn(world, pos);
            ctx.runAtTick(60, () -> {
                var actual = world.getBlockState(pos);
                ctx.assertTrue(actual == outer && world.getBlockEntity(pos) == entity,
                        material + " " + side + " のダブルが " + actual + " に変わった");
                boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
                ctx.assertTrue(entity.getPositiveSlabState() == (positive ? subject : stone)
                        && entity.getNegativeSlabState() == (positive ? stone : subject), "両ハーフの状態を保持");
                ctx.assertTrue(world.getFluidState(pos).isEmpty() && world.getFluidState(pos.up()).isIn(FluidTags.WATER),
                        "水はダブルの上だけに残る");
            });
        }
        ctx.runAtTick(61, ctx::complete);
    }

    private static void waterColumn(ServerWorld world, BlockPos base) {
        world.setBlockState(base.down(), Blocks.GLASS.getDefaultState(), Block.FORCE_STATE);
        for (int height = 0; height <= 8; height++) {
            var pos = base.up(height);
            for (var side : Direction.Type.HORIZONTAL) {
                world.setBlockState(pos.offset(side), Blocks.GLASS.getDefaultState(), Block.FORCE_STATE);
            }
            if (height > 0) world.setBlockState(pos, Blocks.WATER.getDefaultState());
        }
    }
}
