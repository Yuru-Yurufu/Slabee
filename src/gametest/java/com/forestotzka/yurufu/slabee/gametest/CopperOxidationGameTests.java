package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabUtils;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.Oxidizable;
import net.minecraft.block.enums.SlabType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.random.Random;
import org.slf4j.LoggerFactory;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class CopperOxidationGameTests implements FabricGameTest {
    private static final Block FRESH = Blocks.CUT_COPPER, EXPOSED = Blocks.EXPOSED_CUT_COPPER,
            WEATHERED = Blocks.WEATHERED_CUT_COPPER, FINAL = Blocks.OXIDIZED_CUT_COPPER;
    private static final BlockPos POS = new BlockPos(1, 24, 1);

    private static void putPair(ServerWorld world, BlockPos pos, Direction side, Block first, Block second) {
        pair(world, pos, side, half(first, side), half(second, side.getOpposite()));
    }

    private static void tick(ServerWorld world, BlockPos pos, Random random) {
        world.getBlockState(pos).randomTick(world, pos, random);
    }

    // 抽選を余分に行ったときも検出する。
    private static class Rolls extends CheckedRandom {
        private final float[] values;
        private int draws;

        Rolls(float... values) {
            super(0);
            this.values = values;
        }

        @Override
        public float nextFloat() {
            if (draws == values.length) throw new GameTestException("予定外の酸化抽選");
            return values[draws++];
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void stagesShapesAndEligibility(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var stages = List.of(FRESH, EXPOSED, WEATHERED, FINAL, Blocks.WAXED_CUT_COPPER, Blocks.WAXED_EXPOSED_CUT_COPPER,
                Blocks.WAXED_WEATHERED_CUT_COPPER, Blocks.WAXED_OXIDIZED_CUT_COPPER);
        for (var side : Direction.values()) {
            for (int i = 0; i < stages.size(); i++) {
                var stage = stages.get(i);
                boolean active = i < 3;
                var next = active ? stages.get(i + 1) : stage;
                var single = half(stage, side).with(Properties.WATERLOGGED, true);
                world.setBlockState(pos, single);
                ctx.assertTrue(single.hasRandomTicks() == active, "単体の tick 対象 " + single);
                if (active) tick(world, pos, new Rolls(0, 0));
                ctx.assertTrue(world.getBlockState(pos) == half(next, side).with(Properties.WATERLOGGED, true), "水没と向き " + single);

                putPair(world, pos, side, stage, Blocks.STONE);
                var outer = world.getBlockState(pos);
                ctx.assertTrue(outer.hasRandomTicks() == active, "ダブルの tick 対象 " + stage);
                ctx.assertTrue(DoubleSlabUtils.isPositiveOpaque(outer) && DoubleSlabUtils.isNegativeOpaque(outer)
                        && !DoubleSlabUtils.isPositiveSeeThrough(outer) && !DoubleSlabUtils.isNegativeSeeThrough(outer), "銅は不透明");
                if (active) tick(world, pos, new Rolls(0, 0));
                var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
                for (var ref : halves) ctx.assertTrue(ref.state() == half(ref.side() == side ? next : Blocks.STONE, ref.side()), "スロット " + ref);
            }
        }
        putPair(world, pos, Direction.DOWN, Blocks.STONE, Blocks.STONE);
        ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "石だけでは tick しない");
        ctx.complete();
    }

    private static void chance(TestContext ctx, BlockPos pos, Block source, float probability) {
        var copper = (Oxidizable)source;
        // 実際のバニラの tryDegrade で境界値の直前だけが通ることを確認する。
        for (float roll : new float[]{Math.nextDown(probability), probability}) {
            var random = probability == 0 ? new Rolls() : new Rolls(roll);
            var next = copper.tryDegrade(source.getDefaultState(), ctx.getWorld(), pos, random);
            ctx.assertTrue(next.isPresent() == (probability > 0 && roll < probability)
                    && random.draws == random.values.length, "確率 " + probability + " 抽選値 " + roll);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void weightedCellsAndEarlyExit(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var neighbor = pos.add(2, 2, 0);
        world.setBlockState(pos.add(2, 2, 1), FRESH.getDefaultState());
        for (var source : List.of(EXPOSED, Blocks.EXPOSED_CUT_COPPER_SLAB)) {
            for (var side : Direction.values()) {
                putPair(world, neighbor, side, EXPOSED, WEATHERED);
                chance(ctx, pos, source, .5625F);
                putPair(world, neighbor, side, EXPOSED, EXPOSED);
                chance(ctx, pos, source, .25F);
                putPair(world, neighbor, side, EXPOSED, Blocks.STONE);
                chance(ctx, pos, source, .25F);
                putPair(world, neighbor, side, Blocks.WAXED_CUT_COPPER, EXPOSED);
                chance(ctx, pos, source, .25F);
                putPair(world, neighbor, side, FINAL, FRESH);
                chance(ctx, pos, source, 0);
                putPair(world, neighbor, side, Blocks.WAXED_CUT_COPPER, Blocks.STONE);
                chance(ctx, pos, source, 1);
                world.setBlockState(neighbor, half(EXPOSED, side));
                chance(ctx, pos, source, .25F);
            }
            world.setBlockState(neighbor, Blocks.EXPOSED_CUT_COPPER_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.DOUBLE));
            chance(ctx, pos, source, .25F);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void separateDrawsOneCommit(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        world.setBlockState(pos.up(2), WEATHERED.getDefaultState());
        for (var side : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) {
            for (int mask = 0; mask < 4; mask++) {
                boolean first = (mask & 1) != 0, second = (mask & 2) != 0;
                putPair(world, pos, side, WEATHERED, FRESH);
                Runnable verify = () -> {
                    var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
                    ctx.assertTrue(halves.getFirst().sourceBlock() == (first ? FINAL : WEATHERED)
                            && halves.getLast().sourceBlock() == (second ? EXPOSED : FRESH), "通知時に両側が確定");
                };
                try (var probe = new ReplacementProbe(world, pos, verify)) {
                    var random = new Rolls(0, first ? 0 : .875F, 0, second ? 0 : .875F);
                    tick(world, pos, random);
                    verify.run();
                    int commits = mask == 0 ? 0 : 1;
                    ctx.assertTrue(random.draws == 4 && probe.dirty == commits && probe.listeners == commits
                            && probe.neighbors == commits && probe.writes == (first ? 1 : 0), "抽選回数と一括反映 " + mask);
                }
            }
        }
        for (var partner : List.of(Blocks.GRASS_BLOCK, Blocks.ICE)) {
            putPair(world, pos, Direction.UP, WEATHERED, partner);
            tick(world, pos, new Rolls(0, 0));
            var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
            ctx.assertTrue(halves.getFirst().sourceBlock() == FINAL && halves.getLast().sourceBlock()
                    == (partner == Blocks.GRASS_BLOCK ? Blocks.DIRT : Blocks.ICE), "氷・埋まった草の tick と共存");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void seededVanillaParity(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var control = pos.up(11);
        world.setBlockState(control.east(), Blocks.EXPOSED_CUT_COPPER_SLAB.getDefaultState());
        world.setBlockState(control.west(), FINAL.getDefaultState());
        putPair(world, pos.east(), Direction.EAST, EXPOSED, Blocks.STONE);
        world.setBlockState(pos.west(), half(FINAL, Direction.NORTH));
        // 同段階1・古い1の近傍。バニラのみの対照も1.21.1の抽選式と比較する。
        for (var stage : List.of(FRESH, EXPOSED, WEATHERED)) {
            for (var vanilla : List.of(stage.getDefaultState(), half(stage, Direction.DOWN),
                    half(stage, Direction.UP).with(Properties.SLAB_TYPE, SlabType.DOUBLE))) {
                var ref = Random.create(1102);
                var actual = Random.create(1102);
                var expected = Random.create(1102);
                var single = half(stage, Direction.SOUTH);
                for (int i = 0; i < 256; i++) {
                    world.setBlockState(pos, single, Block.FORCE_STATE);
                    world.setBlockState(control, vanilla, Block.FORCE_STATE);
                    tick(world, pos, actual);
                    tick(world, control, ref);
                    boolean advance = false;
                    if (expected.nextFloat() < .05688889F && stage != WEATHERED) {
                        float ratio = stage == FRESH ? 1F : 2F / 3F;
                        advance = expected.nextFloat() < ratio * ratio * (stage == FRESH ? .75F : 1F);
                    }
                    ctx.assertTrue((world.getBlockState(pos) != single) == advance && (world.getBlockState(control) != vanilla) == advance,
                            "同じ近傍・乱数で成否が一致 " + stage);
                    long next = expected.nextLong();
                    ctx.assertTrue(ref.nextLong() == next && actual.nextLong() == next, "抽選後の乱数が一致");
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void doubleMatchesTwoVanillaRolls(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var topControl = pos.up(10);
        var bottomControl = pos.up(20);
        // 近傍は3か所とも同じ。同じセルのもう一枚だけは互いの近傍に含めない。
        for (var source : List.of(pos, topControl, bottomControl)) {
            world.setBlockState(source.west(), FINAL.getDefaultState());
        }
        var vanilla = Random.create(1213);
        var slab = Random.create(1213);
        for (var side : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) {
            for (int i = 0; i < 256; i++) {
                putPair(world, pos, side, EXPOSED, FRESH);
                world.setBlockState(topControl, EXPOSED.getDefaultState(), Block.FORCE_STATE);
                world.setBlockState(bottomControl, FRESH.getDefaultState(), Block.FORCE_STATE);
                tick(world, topControl, vanilla);
                tick(world, bottomControl, vanilla);
                tick(world, pos, slab);
                var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
                ctx.assertTrue(halves.getFirst().sourceBlock() == world.getBlockState(topControl).getBlock()
                        && halves.getLast().sourceBlock() == world.getBlockState(bottomControl).getBlock()
                        && vanilla.nextLong() == slab.nextLong(), "ダブル両側の成否と乱数消費 " + side);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper")
    public void independentTransitionRates(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var control = pos.up(11);
        putPair(world, pos.east(), Direction.UP, EXPOSED, Blocks.STONE);
        world.setBlockState(control.east(), EXPOSED.getDefaultState());
        world.setBlockState(pos.west(), half(FINAL, Direction.EAST));
        world.setBlockState(control.west(), FINAL.getDefaultState());
        int trials = 16384;
        int vanilla = transitions(world, control, EXPOSED.getDefaultState(), Random.create(11721), trials);
        int slab = transitions(world, pos, half(EXPOSED, Direction.WEST), Random.create(91213), trials);
        double p = vanilla / (double)trials, q = slab / (double)trials;
        double se = Math.sqrt((p * (1 - p) + q * (1 - q)) / trials);
        LoggerFactory.getLogger("slabee-gametest").info("Copper transitions per {} random ticks: vanilla={}, vertical={}, SE={}", trials, vanilla, slab, se);
        ctx.assertTrue(vanilla > 0 && slab > 0 && Math.abs(p - q) <= 3 * se, "独立試行の遷移率が3標準誤差以内");
        ctx.complete();
    }

    private static int transitions(ServerWorld world, BlockPos pos, BlockState state, Random random, int trials) {
        world.setBlockState(pos, state, Block.FORCE_STATE);
        int changes = 0;
        for (int i = 0; i < trials; i++) {
            tick(world, pos, random);
            if (world.getBlockState(pos) == state) continue;
            changes++;
            world.setBlockState(pos, state, Block.FORCE_STATE);
        }
        return changes;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "copper", tickLimit = CHUNK_RELOAD_TICKS)
    public void legacyTickFlagAndUnloadedBoundary(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.north(3072)));
        var pos = chunk.getBlockPos(14, 140, 8);
        var east = pos.east(2);
        putPair(world, pos, Direction.NORTH, EXPOSED, Blocks.WAXED_CUT_COPPER);
        try (var probe = new ReplacementProbe(world, east, () -> {})) {
            ctx.assertFalse(world.isChunkLoaded(east), "境界の東は未ロード");
            tick(world, pos, new Rolls(0, 0));
            ctx.assertTrue(probe.chunkLoads == 0 && !world.isChunkLoaded(east), "酸化で東隣をロードしない");
        }
        var before = world.getBlockEntity(pos);
        world.setBlockState(pos, world.getBlockState(pos).with(AbstractDoubleSlabBlock.NEGATIVE_SLAB, DoubleSlabVariant.NORMAL), Block.FORCE_STATE);
        var probe = new ReplacementProbe(world, pos, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos), "アンロード待ち")
        ).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() ->
                ctx.assertTrue(world.getBlockState(pos).hasRandomTicks(), "旧分類から酸化の tick 対象を復元")
        ).createAndAddReported(() -> {
            try (probe) {
                var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
                ctx.assertTrue(before != world.getBlockEntity(pos) && halves.getFirst().sourceBlock() == Blocks.WAXED_CUT_COPPER
                        && halves.getLast().sourceBlock() == WEATHERED && probe.neighbors == 0, "相方を保って静かに移行");
                tick(world, pos, new Rolls(0, 0));
                ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "最終段階に達したら tick 終了");
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }
}
