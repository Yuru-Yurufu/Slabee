package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.event.GameEvent;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class FarmlandGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(1, 15, 1);
    private static final String BATCH = "farmland";

    private static BlockState bed(Direction side, int moisture) {
        return half(Blocks.FARMLAND, side).with(Properties.MOISTURE, moisture);
    }

    private static void tick(ServerWorld world, BlockPos pos) {
        world.getBlockState(pos).randomTick(world, pos, world.random);
    }

    private static void clear(ServerWorld world, BlockPos pos) {
        world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void waterRangeFlowAndWaterlogging(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var soil = bed(Direction.DOWN, 3);
        var events = listen(ctx, BED);
        for (var delta : List.of(new BlockPos(-4, 0, 4), new BlockPos(4, 1, -4), new BlockPos(5, 0, 0),
                new BlockPos(0, -1, 0), new BlockPos(0, 2, 0))) {
            var sample = pos.add(delta);
            var source = delta.getY() == 1 ? Blocks.STONE_SLAB.getDefaultState().with(Properties.WATERLOGGED, true)
                    : Blocks.WATER.getDefaultState().with(Properties.LEVEL_15, 3);
            world.setBlockState(sample, source, Block.FORCE_STATE);
            world.setBlockState(pos, soil, Block.FORCE_STATE);
            tick(world, pos);
            boolean inside = delta.getY() >= 0 && delta.getY() <= 1 && Math.abs(delta.getX()) <= 4;
            expectState(ctx, BED, soil.with(Properties.MOISTURE, inside ? 7 : 2));
            clear(world, sample);
        }
        var logged = bed(Direction.WEST, 0).with(Properties.WATERLOGGED, true);
        world.setBlockState(pos, logged, Block.FORCE_STATE);
        tick(world, pos);
        expectState(ctx, BED, logged.with(Properties.MOISTURE, 7));
        ctx.assertTrue(events.isEmpty(), "給水・乾燥の数値変更でゲームイベント");
        clear(world, pos);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void rainReachesOnlyOpenSky(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var soil = bed(Direction.UP, 1);
        float rain = world.getRainGradient(1);
        try {
            world.setRainGradient(1);
            world.setBlockState(pos, soil, Block.FORCE_STATE);
            ctx.assertTrue(world.hasRain(pos.up()), "試験場所に雨が降る");
            tick(world, pos);
            expectState(ctx, BED, soil.with(Properties.MOISTURE, 7));
            world.setBlockState(pos.up(3), Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
            tick(world, pos);
            expectState(ctx, BED, soil.with(Properties.MOISTURE, 6));
        } finally {
            world.setRainGradient(rain);
            clear(world, pos.up(3));
            clear(world, pos);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void twoHalvesDryIndependentlyAndOnlyDirtEmits(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        pair(world, pos, Direction.EAST, bed(Direction.EAST, 1), bed(Direction.WEST, 3));
        var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        var events = listen(ctx, BED);
        try (var probe = new ReplacementProbe(world, pos, () -> {})) {
            tick(world, pos);
            ctx.assertTrue(entity.getPositiveSlabState() == bed(Direction.EAST, 0)
                    && entity.getNegativeSlabState() == bed(Direction.WEST, 2), "各側を1だけ乾燥");
            ctx.assertTrue(events.isEmpty() && probe.neighbors == 0 && probe.listeners == 1, "数値はまとめて描画だけ更新");
        }
        tick(world, pos);
        ctx.assertTrue(entity.getPositiveSlabState() == half(Blocks.DIRT, Direction.EAST)
                && entity.getNegativeSlabState() == bed(Direction.WEST, 1), "乾き切った片側だけ土");
        ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE)), "土への変化だけを通知");
        ComponentMutations.removeComponent(world, ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow(),
                MutationCause.natural());
        expectState(ctx, BED, bed(Direction.WEST, 1));
        ctx.assertTrue(world.getBlockState(pos).hasRandomTicks(), "相方を外した畑もランダム更新");
        tick(world, pos);
        tick(world, pos);
        expectState(ctx, BED, half(Blocks.DIRT, Direction.WEST));
        ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "土に戻ったらランダム更新を終了");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void retainingPlantNeedsAPlantableSurface(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (var side : List.of(Direction.DOWN, Direction.UP, Direction.WEST)) {
            var soil = bed(side, 0);
            world.setBlockState(pos, soil, Block.FORCE_STATE);
            world.setBlockState(pos.up(), Blocks.WHEAT.getDefaultState(), Block.FORCE_STATE);
            tick(world, pos);
            expectState(ctx, BED, side == Direction.WEST ? half(Blocks.DIRT, side) : soil);
            clear(world, pos.up());
        }
        pair(world, pos, Direction.SOUTH, bed(Direction.SOUTH, 0), bed(Direction.NORTH, 0));
        world.setBlockState(pos.up(), Blocks.WHEAT.getDefaultState(), Block.FORCE_STATE);
        tick(world, pos);
        var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        expectHalves(ctx, entity, ModBlocks.FARMLAND_VERTICAL_SLAB, ModBlocks.FARMLAND_VERTICAL_SLAB);
        clear(world, pos.up());
        tick(world, pos);
        expectHalves(ctx, entity, ModBlocks.DIRT_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB);
        ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "畑のないダブルは対象外");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void unknownWaterAtChunkBoundary(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(BED.west(2304)));
        var pos = chunk.getBlockPos(15, ctx.getAbsolutePos(BED).getY(), 8);
        world.getWorldChunk(pos);
        try (var east = new ReplacementProbe(world, pos.east(), () -> {})) {
            ctx.assertFalse(world.isChunkLoaded(pos.east()), "境界の東側は未読込");
            for (int level : List.of(0, 3)) {
                var soil = bed(Direction.DOWN, level);
                world.setBlockState(pos, soil, Block.FORCE_STATE);
                tick(world, pos);
                ctx.assertTrue(world.getBlockState(pos) == soil, "範囲が不明なら乾燥も土への復帰も保留");
            }
            world.setBlockState(pos.west(), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
            tick(world, pos);
            ctx.assertTrue(world.getBlockState(pos) == bed(Direction.DOWN, 7), "既知の水で境界でも給水");
            ctx.assertTrue(east.chunkLoads == 0 && !world.isChunkLoaded(pos.east()), "水探索が隣をロードした");
            clear(world, pos.west());
            clear(world, pos);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void solidCoverIsDeferredAndUsesItsFootprint(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var upper = bed(Direction.UP, 7);
        var lower = bed(Direction.DOWN, 7);
        List<BlockState> covers = List.of(Blocks.STONE.getDefaultState(), Blocks.OAK_FENCE_GATE.getDefaultState(),
                Blocks.MOVING_PISTON.getDefaultState(), half(Blocks.STONE, Direction.UP), Blocks.STONE.getDefaultState());
        for (int i = 0; i < covers.size(); i++) {
            world.setBlockState(pos.up(i * 3), upper, Block.FORCE_STATE);
            world.setBlockState(pos.up(i * 3 + 1), covers.get(i));
        }
        world.removeBlock(pos.up(13), false);
        world.setBlockState(pos.up(15), lower, Block.FORCE_STATE);
        world.setBlockState(pos.up(16), Blocks.STONE.getDefaultState());
        var pairPos = pos.up(18);
        pair(world, pairPos, Direction.SOUTH, bed(Direction.SOUTH, 7), bed(Direction.NORTH, 7));
        world.setBlockState(pairPos.up(), half(Blocks.STONE, Direction.NORTH));
        var events = listen(ctx, BED.up(18));
        ctx.assertTrue(world.getBlockState(pos) == upper, "覆った瞬間には土にしない");
        ctx.waitAndRun(2, () -> {
            ctx.assertTrue(world.getBlockState(pos) == half(Blocks.DIRT, Direction.UP), "固体の下は土");
            for (int i = 1; i < covers.size(); i++) {
                ctx.assertTrue(world.getBlockState(pos.up(i * 3)).isOf(ModBlocks.FARMLAND_SLAB), "覆いの例外 " + i);
            }
            ctx.assertTrue(world.getBlockState(pos.up(15)).isOf(ModBlocks.FARMLAND_SLAB), "下付きの半マスの空間");
            var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pairPos);
            expectHalves(ctx, entity, ModBlocks.FARMLAND_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB);
            ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE)), "覆われた側だけ通知");
            for (int y = 0; y <= 19; y++) clear(world, pos.up(y));
            ctx.complete();
        });
    }

    private static void land(ServerWorld world, BlockPos pos, Entity entity, double x, double height, float distance) {
        entity.setPosition(pos.getX() + x, pos.getY() + height, pos.getZ() + .5);
        var state = world.getBlockState(pos);
        state.getBlock().onLandedUpon(world, state, pos, entity, distance);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void landingChoosesOneContactAndHonorsMobGriefing(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var cow = EntityType.COW.create(world);
        var chicken = EntityType.CHICKEN.create(world);
        var rule = world.getGameRules().get(GameRules.DO_MOB_GRIEFING);
        boolean old = rule.get();
        try {
            rule.set(false, world.getServer());
            var soil = bed(Direction.DOWN, 7);
            world.setBlockState(pos, soil, Block.FORCE_STATE);
            land(world, pos, cow, .5, 7 / 16.0, 2);
            land(world, pos, player, .5, 7 / 16.0, .5F);
            expectState(ctx, BED, soil);
            land(world, pos, player, .5, 7 / 16.0, 2);
            expectState(ctx, BED, half(Blocks.DIRT, Direction.DOWN));
            rule.set(true, world.getServer());
            pair(world, pos, Direction.EAST, half(Blocks.STONE, Direction.EAST), bed(Direction.WEST, 7));
            var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
            land(world, pos, cow, .55, 1, 2);
            land(world, pos, chicken, .20, 15 / 16.0, 2);
            expectHalves(ctx, entity, ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.FARMLAND_VERTICAL_SLAB);
            land(world, pos, cow, .1, 15 / 16.0, 2);
            expectHalves(ctx, entity, ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB);

            pair(world, pos, Direction.EAST, bed(Direction.EAST, 7), bed(Direction.WEST, 7));
            var events = listen(ctx, BED);
            land(world, pos, player, .5, 15 / 16.0, 2);
            expectHalves(ctx, entity, ModBlocks.DIRT_VERTICAL_SLAB, ModBlocks.FARMLAND_VERTICAL_SLAB);
            ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE)), "境目で1枚だけ踏みつけ");
        } finally {
            rule.set(old, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void landingThroughMovementRaisesFeetAndDealsNormalDamage(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var healthAfterLanding = new float[2];
        int index = 0;
        for (var soil : List.of(Blocks.FARMLAND.getDefaultState(), bed(Direction.UP, 7))) {
            world.setBlockState(pos, soil, Block.FORCE_STATE);
            var cow = EntityType.COW.create(world);
            cow.setPosition(pos.getX() + .5, pos.getY() + 1.25, pos.getZ() + .5);
            world.spawnEntity(cow);
            try {
                cow.fallDistance = 6;
                cow.move(MovementType.SELF, new Vec3d(0, -1, 0));
                ctx.assertTrue(world.getBlockState(pos).isOf(index == 0 ? Blocks.DIRT : ModBlocks.DIRT_SLAB),
                        "落下移動で畑を踏む");
                ctx.assertTrue(Math.abs(cow.getY() - (pos.getY() + 1)) < .00001, "土の天面に押し上げる");
                ctx.assertTrue(cow.getHealth() < cow.getMaxHealth(), "落下ダメージが入る");
                healthAfterLanding[index++] = cow.getHealth();
            } finally {
                cow.discard();
            }
        }
        ctx.assertTrue(healthAfterLanding[0] > 0 && healthAfterLanding[0] == healthAfterLanding[1], "通常の落下ダメージ1回");
        clear(world, pos);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void stickyPistonMovesWetSinglesAndLeavesDoubleIntact(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var beds = List.of(Blocks.FARMLAND.getDefaultState().with(Properties.MOISTURE, 6),
                bed(Direction.DOWN, 6), bed(Direction.NORTH, 6));
        for (int i = 0; i <= beds.size(); i++) {
            var row = pos.up(3 * i);
            if (i < beds.size()) world.setBlockState(row, beds.get(i), Block.FORCE_STATE);
            else pair(world, row, Direction.WEST, bed(Direction.WEST, 6), half(Blocks.STONE, Direction.EAST));
            world.setBlockState(row.west(), Blocks.STICKY_PISTON.getDefaultState().with(Properties.FACING, Direction.EAST));
            world.setBlockState(row.west(2), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        ctx.waitAndRun(5, () -> {
            for (int i = 0; i < beds.size(); i++) {
                ctx.assertTrue(world.getBlockState(pos.up(3 * i).east()) == beds.get(i), "押した後の向き・湿り気 " + i);
            }
            var blocked = pos.up(3 * beds.size());
            var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(blocked);
            ctx.assertTrue(entity != null && entity.getNegativeSlabState() == bed(Direction.WEST, 6)
                    && entity.getPositiveSlabState() == half(Blocks.STONE, Direction.EAST) && world.isAir(blocked.east()),
                    "ダブルは相方を含めて元の位置に残る");
            for (int i = 0; i <= beds.size(); i++) world.removeBlock(pos.up(3 * i).west(2), false);
            ctx.waitAndRun(5, () -> {
                for (int i = 0; i < beds.size(); i++) {
                    ctx.assertTrue(world.getBlockState(pos.up(3 * i)) == beds.get(i), "引いた後の向き・湿り気 " + i);
                }
                for (int i = 0; i <= beds.size(); i++) {
                    clear(world, pos.up(3 * i));
                    clear(world, pos.up(3 * i).west());
                }
                ctx.complete();
            });
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = CHUNK_RELOAD_TICKS)
    public void prOneSavedBedRecoversRandomTicksAndMoisture(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(BED.south(1808)));
        var pos = chunk.getBlockPos(8, ctx.getAbsolutePos(BED).getY(), 8);
        pair(world, pos, Direction.UP, bed(Direction.UP, 4), half(Blocks.STONE, Direction.DOWN));
        tick(world, pos);
        world.setBlockState(pos, world.getBlockState(pos).with(AbstractDoubleSlabBlock.POSITIVE_SLAB,
                DoubleSlabVariant.NON_OPAQUE), Block.FORCE_STATE);
        var old = world.getBlockEntity(pos);
        var probe = new ReplacementProbe(world, pos, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos), "アンロード待ち"))
                .createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true))
                .createAndAdd(() -> ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong())
                        && world.getBlockState(pos).hasRandomTicks(), "耕地の更新が復元されるまで待つ"))
                .createAndAddReported(() -> {
                    try (probe) {
                        var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
                        ctx.assertTrue(entity != old && entity.getPositiveSlabState() == bed(Direction.UP, 3)
                                && entity.getNegativeSlabState() == half(Blocks.STONE, Direction.DOWN), "旧形式の湿り気・相方");
                        ctx.assertTrue(probe.neighbors == 0, "保存形式の移行で隣に通知");
                        ComponentPersistenceGameTests.checkNetworkAt(ctx, pos);
                        clear(world, pos);
                    } finally {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                }).completeIfSuccessful();
    }
}
