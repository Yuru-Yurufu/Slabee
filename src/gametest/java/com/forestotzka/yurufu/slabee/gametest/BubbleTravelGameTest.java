package com.forestotzka.yurufu.slabee.gametest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class BubbleTravelGameTest implements FabricGameTest {
    private enum Source { VANILLA, VANILLA_PAIR, VERTICAL, DOUBLE, STACKED, OFFSET, HALF }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_travel_up", tickLimit = 200)
    public void playerRisesFiveBlocks(TestContext ctx) {
        compare(ctx, Blocks.SOUL_SAND);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_travel_down", tickLimit = 200)
    public void playerSinksFiveBlocks(TestContext ctx) {
        compare(ctx, Blocks.MAGMA_BLOCK);
    }

    private static void compare(TestContext ctx, Block material) {
        var world = ctx.getWorld();
        boolean up = material == Blocks.SOUL_SAND;
        var origin = ctx.getAbsolutePos(new BlockPos(1, 15, 1));
        double startY = origin.getY() + (up ? 2 : 10);
        var players = new EnumMap<Source, PlayerEntity>(Source.class);
        var arrivals = new EnumMap<Source, Integer>(Source.class);
        for (var source : Source.values()) {
            var root = origin.east(4 * source.ordinal());
            setup(world, root, material, source);
            var player = ctx.createMockPlayer(GameMode.SURVIVAL);
            player.setPosition(root.getX() + (paired(source) ? 1 : .5), startY, root.getZ() + .5);
            players.put(source, player);
        }
        ctx.runAtEveryTick(() -> {

            for (var source : Source.values()) {
                if (arrivals.containsKey(source)) continue;
                var player = players.get(source);
                world.tickEntity(player);
                var vanilla = players.get(paired(source) ? Source.VANILLA_PAIR : Source.VANILLA);
                if (source != Source.HALF && player != vanilla) {
                    ctx.assertTrue(Math.abs(player.getY() - vanilla.getY()) < 1e-8
                                    && Math.abs(player.getVelocity().y - vanilla.getVelocity().y) < 1e-8,
                            material + " " + source + " のバニラとの軌道差 tick=" + player.age
                                    + " Y=" + player.getY() + "/" + vanilla.getY()
                                    + " v=" + player.getVelocity().y + "/" + vanilla.getVelocity().y);
                }
                if ((player.getY() - startY) * (up ? 1 : -1) >= 5) arrivals.put(source, player.age);
            }
            if (arrivals.size() == players.size()) {
                for (var source : Source.values()) {
                    if (source != Source.HALF) ctx.assertTrue(arrivals.get(source).equals(arrivals.get(paired(source) ? Source.VANILLA_PAIR : Source.VANILLA)), "全力の到達時間");
                }
                ctx.assertTrue(arrivals.get(Source.OFFSET) < arrivals.get(Source.VANILLA), "2セルに触れると出だしが速い");
                ctx.assertTrue(arrivals.get(Source.HALF) > arrivals.get(Source.VANILLA), "半力の柱はゆっくり進む " + arrivals);
                LoggerFactory.getLogger("slabee-gametest").info("5-block player travel {} ticks {}", material, arrivals);
                ctx.complete();
            }
        });
    }

    private static boolean paired(Source source) {
        return source == Source.OFFSET || source == Source.VANILLA_PAIR;
    }

    private static void setup(ServerWorld world, BlockPos root, Block material, Source source) {
        var top = half(material, Direction.UP);
        var bottom = half(material, Direction.DOWN);
        switch (source) {
            case VANILLA -> world.setBlockState(root, material.getDefaultState());
            case VANILLA_PAIR -> {
                world.setBlockState(root, material.getDefaultState());
                world.setBlockState(root.east(), material.getDefaultState());
            }
            case VERTICAL -> world.setBlockState(root, half(material, Direction.EAST));
            case DOUBLE -> pair(world, root, Direction.UP, top, bottom);
            case STACKED -> {
                world.setBlockState(root.down(), top);
                world.setBlockState(root, bottom);
            }
            case OFFSET -> {
                pair(world, root, Direction.EAST, half(material, Direction.EAST), half(Blocks.DIRT, Direction.WEST));
                pair(world, root.east(), Direction.WEST, half(material, Direction.WEST), half(Blocks.DIRT, Direction.EAST));
            }
            case HALF -> world.setBlockState(root, top);
        }
        int width = paired(source) ? 2 : 1;
        for (int x = -1; x <= width; x++) {
            for (int z = -1; z <= 1; z++) {
                var p = root.add(x, 0, z);
                boolean wall = x < 0 || x == width || z != 0;
                for (int h = 1; h <= 14; h++) world.setBlockState(p.up(h),
                        (wall ? Blocks.GLASS : Blocks.WATER).getDefaultState(), Block.FORCE_STATE);
                if (!wall) BubbleColumnBlock.update(world, p.up(), world.getBlockState(p));
            }
        }
    }
}
