package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.fluid.Fluids;
import net.minecraft.state.property.Properties;
import net.minecraft.test.*;
import net.minecraft.util.math.*;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class MangroveRootGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 14, 1);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mangrove_roots")
    public void rootPlacementAndDisplacedWater(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (var root : List.of(ModBlocks.MANGROVE_ROOT_SLAB, ModBlocks.MANGROVE_ROOT_VERTICAL_SLAB)) {
            for (int level : List.of(0, 3)) {
                world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
                world.setBlockState(pos, Blocks.WATER.getDefaultState().with(Properties.LEVEL_15, level), Block.FORCE_STATE);
                placeItemOn(ctx, root, POS.down(), Direction.UP, new Vec3d(.5, 1, .25));
                var placed = world.getBlockState(pos);
                ctx.assertTrue(placed.isOf(root) && placed.get(Properties.WATERLOGGED) == (level == 0), "根の水源・流水への設置");
                if (level == 0) {
                    world.setBlockState(pos.east(), Blocks.GLASS.getDefaultState());
                    ctx.assertTrue(world.getFluidTickScheduler().isQueued(pos, Fluids.WATER), "隣更新で根の流体更新を予約");
                    world.removeBlock(pos.east(), false);
                }
            }
        }
        for (var side : Direction.values()) {
            var wet = half(Blocks.MANGROVE_ROOTS, side).with(Properties.WATERLOGGED, true);
            var partner = half(Blocks.STONE, side.getOpposite());
            world.setBlockState(pos, wet, Block.FORCE_STATE);
            var outer = side.getAxis().isVertical() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                    : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                    side.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
            AbstractDoubleSlabBlock.stack(world, pos, wet, partner, side.getDirection() == Direction.AxisDirection.POSITIVE, outer);
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            var stone = cell.components().stream().filter(ref -> ref.sourceBlock() == Blocks.STONE).findFirst().orElseThrow();
            ctx.assertTrue(world.getFluidState(pos).isEmpty(), "重ねたら水は排出");
            ComponentMutations.removeComponent(world, stone, MutationCause.natural());
            ctx.assertTrue(world.getBlockState(pos) == wet.with(Properties.WATERLOGGED, false), "組み合わせ解除で水は復活しない " + side);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mangrove_roots", tickLimit = CHUNK_RELOAD_TICKS)
    public void wetRootAndDryPairSurviveReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.south(1888)));
        var pos = chunk.getBlockPos(7, 165, 7);
        var wet = half(Blocks.MANGROVE_ROOTS, Direction.UP).with(Properties.WATERLOGGED, true);
        world.setBlockState(pos, wet, Block.FORCE_STATE);
        var paired = pos.up(3);
        pair(world, paired, Direction.WEST, half(Blocks.MANGROVE_ROOTS, Direction.WEST), half(Blocks.STONE, Direction.EAST));
        var old = world.getBlockEntity(paired);
        var probe = new ReplacementProbe(world, paired, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos), "アンロード待ち"))
                .createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true))
                .createAndAdd(() -> ctx.assertTrue(world.getBlockEntity(paired) != old && ComponentLookup.resolve(world, paired).isPresent(), "再読込待ち"))
                .createAndAddReported(() -> {
                    try (probe) {
                        var cell = ComponentLookup.resolve(world, paired).orElseThrow();
                        ctx.assertTrue(world.getBlockState(pos) == wet && world.getFluidState(pos).isStill() && world.getFluidState(paired).isEmpty()
                                && cell.get(ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() == Blocks.MANGROVE_ROOTS, "根と水の保存");
                        ComponentMutations.removeComponent(world, cell.get(ComponentLocation.POSITIVE).orElseThrow(), MutationCause.natural());
                        ctx.assertTrue(world.getBlockState(paired) == half(Blocks.MANGROVE_ROOTS, Direction.WEST), "ロード後も水履歴なし");
                    } finally {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                }).completeIfSuccessful();
    }
}
