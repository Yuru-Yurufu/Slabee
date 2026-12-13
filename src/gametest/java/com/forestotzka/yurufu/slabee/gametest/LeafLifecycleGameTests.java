package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.LeafDistance;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringNbtReader;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.tick.ChunkTickScheduler;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;
import static net.minecraft.state.property.Properties.DISTANCE_1_7;
import static net.minecraft.state.property.Properties.PERSISTENT;

public class LeafLifecycleGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 6, 1);

    private static BlockState natural(Direction side) {
        return half(Blocks.OAK_LEAVES, side).with(PERSISTENT, false);
    }

    private static void randomTick(ServerWorld world, BlockPos pos) {
        world.getBlockState(pos).randomTick(world, pos, Random.create(35));
    }

    private static void distance(TestContext ctx, BlockPos pos, int expected) {
        var leaves = ComponentLookup.resolve(ctx.getWorld(), pos).orElseThrow().components().stream()
                .filter(ref -> LeafDistance.isHalf(ref.state())).toList();
        ctx.assertTrue(!leaves.isEmpty() && leaves.stream().allMatch(ref -> ref.state().get(DISTANCE_1_7) == expected),
                "距離 " + expected + " " + pos + " " + leaves);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay")
    public void legacyPaletteAndPlacement(TestContext ctx) throws Exception {
        for (var species : List.of(Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.BIRCH_LEAVES, Blocks.JUNGLE_LEAVES,
                Blocks.ACACIA_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES, Blocks.CHERRY_LEAVES,
                Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES)) {
            for (var slab : List.of(ModBlockMap.toSlab(species), ModBlockMap.toVerticalSlab(species))) {
                String props = slab == ModBlockMap.toSlab(species) ? "type:'top'" : "facing:'east',is_double:'false'";
                var nbt = StringNbtReader.parse("{Name:'" + Registries.BLOCK.getId(slab) + "',Properties:{waterlogged:'true'," + props + "}}");
                var old = BlockState.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
                ctx.assertTrue(old.get(PERSISTENT) && old.get(Properties.WATERLOGGED) && !old.hasRandomTicks(), "旧単体 " + old);
                ctx.assertTrue(!species.getDefaultState().get(PERSISTENT), "バニラの葉の初期値");
            }
        }
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        world.setBlockState(pos, natural(Direction.DOWN));
        SlabeeTestUtil.placeItemOn(ctx, ModBlocks.BIRCH_LEAF_SLAB, POS, Direction.UP, new Vec3d(.5, .5, .5));
        var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        ctx.assertTrue(be.getPositiveSlabState().get(PERSISTENT) && !be.getNegativeSlabState().get(PERSISTENT), "手置きした側だけ永続");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay")
    public void onlyOverlappingFacesCarryDistance(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (var side : Direction.values()) {
            var log = half(Blocks.OAK_LOG, side);
            var stone = half(Blocks.STONE, side.getOpposite());
            pair(world, pos, side, log, stone);
            for (var dir : Direction.values()) {
                var at = pos.offset(dir);
                var full = Blocks.BIRCH_LEAVES.getDefaultState().with(PERSISTENT, true);
                world.setBlockState(at, full);
                full.scheduledTick(world, at, Random.create(1));
                ctx.assertTrue(world.getBlockState(at).get(DISTANCE_1_7) == (dir == side.getOpposite() ? 7 : 1),
                        "バニラ葉への接触 " + side + " " + dir);
                for (var target : Direction.values()) {
                    world.setBlockState(at, half(Blocks.BIRCH_LEAVES, target));
                    LeafDistance.update(world, at);
                    boolean contact = dir != side.getOpposite() && target != dir
                            && !(dir.getAxis() != side.getAxis() && target == side.getOpposite());
                    distance(ctx, at, contact ? 1 : 7);
                }
                world.removeBlock(at, false);
            }
            pair(world, pos, side, natural(side), half(Blocks.STRIPPED_OAK_LOG, side.getOpposite()));
            LeafDistance.update(world, pos);
            distance(ctx, pos, 1);
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                LeafDistance.update(world, pos);
                ctx.assertTrue(probe.writes == 0 && probe.dirty == 0 && probe.listeners == 0 && probe.neighbors == 0, "距離が同じ");
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay", tickLimit = 160)
    public void scheduledPropagationAndUnsupportedCycle(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(POS.up(13));
        world.setBlockState(root, Blocks.OAK_LOG.getDefaultState());
        var split = root.east();
        pair(world, split, Direction.WEST, half(Blocks.BIRCH_LEAVES, Direction.WEST), half(Blocks.OAK_LEAVES, Direction.EAST));
        for (int i = 2; i <= 7; i++) {
            world.setBlockState(root.east(i), i == 2 ? Blocks.AZALEA_LEAVES.getDefaultState().with(PERSISTENT, true)
                    : half(Blocks.CHERRY_LEAVES, Direction.DOWN));
        }
        var runner = ctx.createTimedTaskRunner();
        runner.createAndAdd(() -> {
            distance(ctx, split, 1);
            for (int i = 2; i <= 7; i++) ctx.assertTrue(world.getBlockState(root.east(i)).get(DISTANCE_1_7) == i, "距離 " + i);
        }).createAndAddReported(() -> world.removeBlock(root, false)).createAndAdd(() -> {
            distance(ctx, split, 7);
            for (int i = 2; i <= 7; i++) ctx.assertTrue(world.getBlockState(root.east(i)).get(DISTANCE_1_7) == 7, "原木除去後 " + i);
        }).createAndAddReported(() -> world.setBlockState(root, Blocks.BIRCH_LOG.getDefaultState())).createAndAdd(() -> {
            distance(ctx, split, 1);
            ctx.assertTrue(world.getBlockState(root.east(6)).get(DISTANCE_1_7) == 6, "原木を再設置");
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay")
    public void decayUsesOneRemovalAndOneLootRollPerLeaf(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(24));
        for (var side : Direction.values()) {
            var leaf = natural(side);
            var partner = half(Blocks.BIRCH_LEAVES, side.getOpposite());
            pair(world, pos, side, leaf, partner);
            ctx.assertTrue(world.getBlockState(pos).hasRandomTicks(), "自然葉があるセル");
            randomTick(world, pos);
            ctx.assertTrue(world.getBlockState(pos) == partner && !partner.hasRandomTicks(), "片側だけが消える " + side);

            var sequence = world.getOrCreateRandom(leaf.getBlock().getLootTableKey().getValue());
            sequence.setSeed(1811);
            for (int i = 0; i < 2; i++) Block.getDroppedStacks(leaf, world, pos, null, null, ItemStack.EMPTY);
            long next = sequence.nextLong();
            sequence.setSeed(1811);
            pair(world, pos, side, leaf, natural(side.getOpposite()));
            try (var probe = new ReplacementProbe(world, pos, () -> ctx.assertTrue(world.isAir(pos), "途中の単体が見えた"))) {
                randomTick(world, pos);
                ctx.assertTrue(world.isAir(pos) && probe.writes == 1 && probe.neighbors == 1, "両側を一括除去");
            }
            ctx.assertTrue(next == sequence.nextLong(), "各ハーフにつき1回のドロップ");
        }
        var wet = natural(Direction.DOWN).with(Properties.WATERLOGGED, true);
        world.setBlockState(pos, wet);
        randomTick(world, pos);
        ctx.assertTrue(world.getBlockState(pos).isOf(Blocks.WATER) && world.getFluidState(pos).isStill(), "水源を戻す");
        world.setBlockState(pos, natural(Direction.DOWN).with(Properties.SLAB_TYPE, SlabType.DOUBLE));
        randomTick(world, pos);
        ctx.assertTrue(world.isAir(pos), "コマンド設置の葉セル");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay")
    public void randomTickBeforeDistancePropagation(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(33));
        for (int i = 0; i < 6; i++) world.setBlockState(pos.east(i), natural(Direction.DOWN));
        world.setBlockState(pos.east(6), Blocks.OAK_LOG.getDefaultState());
        randomTick(world, pos);
        ctx.assertTrue(world.getBlockState(pos).isOf(ModBlocks.OAK_LEAF_SLAB), "距離6の原木が伝播する前に枯れた");
        world.setBlockState(pos.east(6), natural(Direction.DOWN));
        world.setBlockState(pos.east(7), Blocks.OAK_LOG.getDefaultState());
        randomTick(world, pos);
        ctx.assertTrue(world.isAir(pos), "距離7の幹が支えている");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay", tickLimit = 120)
    public void oldDoubleWithoutPlacementHistory(TestContext ctx) throws Exception {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(42));
        var at = pos.south(2);
        pair(world, pos, Direction.UP, half(Blocks.STONE, Direction.UP), half(Blocks.STONE, Direction.DOWN));
        pair(world, at, Direction.WEST, half(Blocks.STONE, Direction.WEST), half(Blocks.STONE, Direction.EAST));
        var horizontal = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        var vertical = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(at);
        horizontal.read(StringNbtReader.parse("{positive_slab:{id:'slabee:oak_leaf_slab'},negative_slab:{id:'slabee:birch_leaf_slab'}}"),
                world.getRegistryManager());
        vertical.read(StringNbtReader.parse("{slabee_components:{version:1,positive:{Name:'slabee:oak_leaf_vertical_slab'},"
                + "negative:{Name:'slabee:birch_leaf_vertical_slab'}}}"), world.getRegistryManager());
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            for (var be : List.of(horizontal, vertical)) {
                ctx.assertTrue(!be.hasPendingRead() && LeafDistance.isHalf(be.getPositiveSlabState())
                        && LeafDistance.isHalf(be.getNegativeSlabState()), "旧Doubleの復元待ち");
                ctx.assertTrue(be.getPositiveSlabState().get(PERSISTENT) && be.getNegativeSlabState().get(PERSISTENT), "旧Doubleは永続");
                randomTick(world, be.getPos());
                ctx.assertTrue(!be.isRemoved() && !be.getCachedState().hasRandomTicks(), "装飾が消えた");
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "canopy_and_decay", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void unloadedBorderAndReloadedDistances(TestContext ctx) {
        var world = ctx.getWorld();
        var manager = world.getChunkManager();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.west(2304)));
        var pos = chunk.getBlockPos(15, 110, 8);
        var outside = pos.east();
        var single = pos.west();
        var stale = pos.west(5);
        var edge = pos.south(4);
        world.setBlockState(outside, Blocks.OAK_LOG.getDefaultState());
        pair(world, pos, Direction.EAST, natural(Direction.EAST), half(Blocks.BIRCH_LEAVES, Direction.WEST));
        world.setBlockState(single, natural(Direction.DOWN));
        world.setBlockState(edge, natural(Direction.EAST));
        world.setBlockState(stale, half(Blocks.OAK_LEAVES, Direction.DOWN).with(DISTANCE_1_7, 2));
        // 保存済みの予約がない古い単体でも、再読込だけで距離を修正する。
        var ticks = (ChunkTickScheduler<Block>)world.getWorldChunk(stale).getBlockTickScheduler();
        ticks.removeTicksIf(t -> t.pos().equals(stale));
        var first = world.getBlockEntity(pos);
        var probe = new ReplacementProbe(world, pos, () -> {});
        var neighbor = new ReplacementProbe(world, outside, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos)
                && !world.isChunkLoaded(outside), "境界を含む両チャンクの実アンロード待ち")).createAndAddReported(() -> {
            manager.addTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
            world.getWorldChunk(pos);
            int loads = neighbor.chunkLoads;
            var pending = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
            ctx.assertTrue(pending != first && pending.hasPendingRead(), "未確定の葉Doubleを再読込");
            randomTick(world, pos);
            randomTick(world, single);
            randomTick(world, edge);
            ctx.assertTrue(world.getBlockState(edge).isOf(ModBlocks.OAK_LEAF_VERTICAL_SLAB), "未ロードの面で枯れた");
            ctx.assertTrue(world.getBlockState(single).isOf(ModBlocks.OAK_LEAF_SLAB) && !pending.isRemoved(), "未確定の支えで消滅した");
            ctx.assertTrue(!world.isChunkLoaded(outside) && loads == neighbor.chunkLoads, "隣を読み込んだ");
            manager.removeTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
            world.setChunkForced(chunk.x, chunk.z, true);
        }).createAndAdd(() -> {
            ctx.assertTrue(manager.isTickingFutureReady(chunk.toLong()), "ブロックtick待ち");
            var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
            ctx.assertTrue(!be.hasPendingRead() && be.getPositiveSlabState().get(DISTANCE_1_7) == 1, "境界の原木を再発見");
            ctx.assertTrue(!be.getPositiveSlabState().get(PERSISTENT) && be.getNegativeSlabState().get(PERSISTENT), "各側の由来を保存");
            ctx.assertTrue(world.getBlockState(single).get(DISTANCE_1_7) == 2 && world.getBlockState(stale).get(DISTANCE_1_7) == 7,
                    "再読込した単体の距離");
            var disk = be.createComponentlessNbt(world.getRegistryManager()).getCompound("slabee_components").getCompound("positive").getCompound("Properties");
            var sync = be.toInitialChunkDataNbt(world.getRegistryManager()).getCompound("slabee_components").getCompound("positive").getCompound("Properties");
            ctx.assertTrue(disk.getString("persistent").equals("false") && !disk.contains("distance") && sync.getString("distance").equals("1"),
                    "ディスクと初回同期の葉の状態");
        }).createAndAddReported(() -> {
            neighbor.close();
            probe.close();
            world.setChunkForced(chunk.x, chunk.z, false);
        }).completeIfSuccessful();
    }
}
