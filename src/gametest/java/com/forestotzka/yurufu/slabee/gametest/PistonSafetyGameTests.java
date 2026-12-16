package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.MushroomBlock;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.ChunkData;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class PistonSafetyGameTests implements FabricGameTest {
    private static final String BATCH = "piston_safety";
    /** バニラのピストンが動かさない素材。ハーフも同じく動かない。 */
    private static final List<Block> VANILLA_BLOCKED = List.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.REINFORCED_DEEPSLATE);
    /** 岩盤は硬さ −1 のため動かない。 */
    private static final List<Block> IMMOVABLE = List.of(Blocks.BEDROCK, Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.REINFORCED_DEEPSLATE);
    private static final BlockState STICKY = Blocks.STICKY_PISTON.getDefaultState().with(PistonBlock.FACING, Direction.EAST);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void stackedPairsPushRetractAndBreak(TestContext ctx) {
        var world = ctx.getWorld();
        var runner = ctx.createTimedTaskRunner();
        var rel = new BlockPos(2, 10, 2);
        var pos = ctx.getAbsolutePos(rel);
        var player = PlayerBreakGameTests.survivalPlayer(ctx, new ItemStack(Items.IRON_PICKAXE));
        for (boolean sticky : List.of(false, true)) {
            var slab = sticky ? Blocks.OAK_SLAB : Blocks.STONE_SLAB;
            var full = slab.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
            var piston = (sticky ? Blocks.STICKY_PISTON : Blocks.PISTON).getDefaultState().with(PistonBlock.FACING, Direction.EAST);
            runner.createAndAddReported(() -> {
                world.setBlockState(pos.west(), piston);
                world.setBlockState(pos, slab.getDefaultState().with(SlabBlock.TYPE, sticky ? SlabType.TOP : SlabType.BOTTOM)
                        .with(SlabBlock.WATERLOGGED, true));
                placeItemOn(ctx, slab, rel, sticky ? Direction.DOWN : Direction.UP, new Vec3d(.5, .5, .5));
                expect(ctx, pos, full);
                power(world, pos.west());
            }).expectMinDurationAndRun(5, () -> {
                expect(ctx, pos.east(), full);
                ctx.assertTrue(world.getBlockState(pos).isOf(Blocks.PISTON_HEAD), "伸びたヘッド");
                world.removeBlock(pos.west(2), false);
            }).expectMinDurationAndRun(5, () -> {
                var target = sticky ? pos : pos.east();
                expect(ctx, pos.west(), piston);
                expect(ctx, sticky ? pos.east() : pos, Blocks.AIR.getDefaultState());
                expect(ctx, target, full);
                var area = new Box(pos).stretch(1, 0, 0).expand(.5);
                ctx.assertTrue(world.getEntitiesByClass(ItemEntity.class, area, e -> true).isEmpty(), "移動中のドロップ");
                player.setSneaking(true);
                var eye = Vec3d.of(target).add(.5, sticky ? .25 : .75, -1);
                HalfBreakGameTests.aimAt(player, eye, eye.add(0, 0, 2));
                int damage = player.getMainHandStack().getDamage();
                int stat = player.getStatHandler().getStat(Stats.MINED, slab);
                player.interactionManager.tryBreakBlock(target);
                expect(ctx, target, slab.getDefaultState().with(SlabBlock.TYPE, sticky ? SlabType.TOP : SlabType.BOTTOM));
                var drops = world.getEntitiesByClass(ItemEntity.class, area, e -> true);
                ctx.assertTrue(drops.size() == 1 && drops.getFirst().getStack().isOf(slab.asItem())
                        && drops.getFirst().getStack().getCount() == 1 && player.getMainHandStack().getDamage() == damage + 1
                        && player.getStatHandler().getStat(Stats.MINED, slab) == stat + 1, "片側のドロップ・道具・統計");
                drops.getFirst().discard();
                world.removeBlock(target, false);
            });
        }
        runner.completeIfSuccessful();
    }

    private static void power(ServerWorld world, BlockPos base) {
        world.setBlockState(base.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
    }

    private static void expect(TestContext ctx, BlockPos pos, BlockState state) {
        var actual = ctx.getWorld().getBlockState(pos);
        ctx.assertTrue(actual == state, pos + " 期待 " + state + " 実際 " + actual);
        ctx.assertTrue(state.hasBlockEntity() == (ctx.getWorld().getBlockEntity(pos) != null), "BEの有無 " + pos);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = 900)
    public void everyMappedSinglePushesAndPulls(TestContext ctx) {
        var world = ctx.getWorld();
        var origin = ctx.getAbsolutePos(new BlockPos(1, 20, 1));
        var states = new ArrayList<BlockState>();
        for (var source : Registries.BLOCK) {
            if (ModBlockMap.originalToSlab(source) == null) continue;
            states.add(half(source, Direction.DOWN));
            states.add(half(source, Direction.EAST));
        }
        ctx.assertTrue(states.size() == 266 * 2, "監査対象の登録数 " + states.size());
        var runner = ctx.createTimedTaskRunner();
        // 16列ずつ使い回し、落下する素材には移動先まで床を置く。
        for (int offset = 0; offset < states.size(); offset += 16) {
            var batch = states.subList(offset, Math.min(offset + 16, states.size()));
            runner.createAndAddReported(() -> {
                for (int i = 0; i < batch.size(); i++) {
                    var base = origin.up(i * 3);
                    var state = batch.get(i);
                    var pos = base.east();
                    boolean moves = !IMMOVABLE.contains(ModBlockMap.toOriginal(state.getBlock()));
                    ctx.assertTrue(state.getPistonBehavior() == (VANILLA_BLOCKED.contains(ModBlockMap.toOriginal(state.getBlock()))
                            ? PistonBehavior.BLOCK : PistonBehavior.NORMAL) && !state.hasBlockEntity()
                            && PistonBlock.isMovable(state, world, pos, Direction.EAST, true, Direction.EAST) == moves
                            && PistonBlock.isMovable(state, world, pos, Direction.WEST, false, Direction.EAST) == moves,
                            "1.21.1の押し引き判定 " + state);
                    world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
                    world.setBlockState(pos.east().down(), Blocks.STONE.getDefaultState());
                    world.setBlockState(base, STICKY);
                    world.setBlockState(pos, state);
                    power(world, base);
                }
            }).expectMinDurationAndRun(5, () -> {
                for (int i = 0; i < batch.size(); i++) {
                    var base = origin.up(i * 3);
                    var state = batch.get(i);
                    boolean moves = !IMMOVABLE.contains(ModBlockMap.toOriginal(state.getBlock()));
                    expect(ctx, base, STICKY.with(PistonBlock.EXTENDED, moves));
                    expect(ctx, base.east(2), moves ? state : Blocks.AIR.getDefaultState());
                    if (moves) ctx.assertTrue(world.getBlockState(base.east()).isOf(Blocks.PISTON_HEAD), "押した跡はヘッド");
                    else expect(ctx, base.east(), state);
                    world.removeBlock(base.west(), false);
                }
            }).expectMinDurationAndRun(5, () -> {
                for (int i = 0; i < batch.size(); i++) {
                    var base = origin.up(i * 3);
                    expect(ctx, base, STICKY);
                    expect(ctx, base.east(), batch.get(i));
                    expect(ctx, base.east(2), Blocks.AIR.getDefaultState());
                    ctx.assertTrue(world.getEntitiesByClass(ItemEntity.class, new Box(base.east()).stretch(1, 0, 0),
                            item -> true).isEmpty(), "移動時のアイテム複製 " + batch.get(i));
                    world.removeBlock(base.east(), false);
                }
            });
        }
        runner.completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void twelveCellsAndObstructedDestination(TestContext ctx) {
        var world = ctx.getWorld();
        var origin = ctx.getAbsolutePos(new BlockPos(1, 84, 1));
        var piston = Blocks.PISTON.getDefaultState().with(PistonBlock.FACING, Direction.EAST);
        var states = List.of(half(Blocks.STONE, Direction.UP), half(Blocks.OAK_PLANKS, Direction.NORTH));
        for (int row = 0; row < 3; row++) {
            var base = origin.up(3 * row);
            world.setBlockState(base, piston);
            for (int n = 1; n <= (row == 1 ? 13 : 12); n++) world.setBlockState(base.east(n), states.get(n % 2));
            if (row == 2) world.setBlockState(base.east(13), Blocks.OBSIDIAN.getDefaultState());
            power(world, base);
        }
        ctx.waitAndRun(5, () -> {
            for (int row = 0; row < 3; row++) {
                var base = origin.up(3 * row);
                boolean moved = row == 0;
                expect(ctx, base, piston.with(PistonBlock.EXTENDED, moved));
                if (moved) ctx.assertTrue(world.getBlockState(base.east()).isOf(Blocks.PISTON_HEAD), "12個押す");
                for (int n = 1; n <= (row == 1 ? 13 : 12); n++)
                    expect(ctx, base.east(moved ? n + 1 : n), states.get(n % 2));
                if (row == 2) expect(ctx, base.east(13), Blocks.OBSIDIAN.getDefaultState());
                expect(ctx, base.east(14), Blocks.AIR.getDefaultState());
            }
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void stickyHeadCannotPullBedrockHalves(TestContext ctx) {
        var world = ctx.getWorld();
        var origin = ctx.getAbsolutePos(new BlockPos(1, 97, 1));
        var states = List.of(Blocks.BEDROCK.getDefaultState(), half(Blocks.BEDROCK, Direction.UP),
                half(Blocks.BEDROCK, Direction.NORTH));
        for (int i = 0; i < states.size(); i++) {
            var base = origin.up(3 * i);
            world.setBlockState(base, STICKY);
            world.setBlockState(base.east(2), states.get(i));
            power(world, base);
        }
        ctx.createTimedTaskRunner().expectMinDurationAndRun(5, () -> {
            for (int i = 0; i < states.size(); i++) {
                var base = origin.up(3 * i);
                expect(ctx, base, STICKY.with(PistonBlock.EXTENDED, true));
                world.removeBlock(base.west(), false);
            }
        }).expectMinDurationAndRun(5, () -> {
            for (int i = 0; i < states.size(); i++) {
                var base = origin.up(3 * i);
                expect(ctx, base, STICKY);
                expect(ctx, base.east(), Blocks.AIR.getDefaultState());
                expect(ctx, base.east(2), states.get(i));
            }
        }).completeIfSuccessful();
    }

    private static final List<Direction> AXES = List.of(Direction.UP, Direction.EAST, Direction.SOUTH);

    private static void checkDouble(TestContext ctx, BlockPos pos, Direction side) {
        var world = ctx.getWorld();
        var state = world.getBlockState(pos);
        boolean axisMatches = side == Direction.UP ? state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)
                : state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK) && state.get(DoubleVerticalSlabBlock.AXIS)
                        == (side == Direction.EAST ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
        ctx.assertTrue(axisMatches && state.get(AbstractDoubleSlabBlock.LIGHT_LEVEL) == 15
                && state.getPistonBehavior() == PistonBehavior.NORMAL
                && world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity be && !be.hasPendingRead()
                && be.getPositiveSlabState() == half(Blocks.GLOWSTONE, side)
                && be.getNegativeSlabState() == half(Blocks.RED_MUSHROOM_BLOCK, side.getOpposite()).with(MushroomBlock.NORTH, false), "ダブルの軸と両側 " + pos);
        ctx.assertTrue(world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1), item -> true).isEmpty(), "拒否時のドロップ");
        ComponentPersistenceGameTests.checkNetworkAt(ctx, pos);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = CHUNK_RELOAD_TICKS)
    public void refusedDoublesSurvivePushPullAndReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(new BlockPos(1, 1, 2936)));
        var origin = chunk.getBlockPos(5, 128, 5);
        world.setChunkForced(chunk.x, chunk.z, true);
        var runner = ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "ブロックtick待ち"));
        runner.createAndAddReported(() -> {
            for (int i = 0; i < AXES.size(); i++) {
                var side = AXES.get(i);
                // 手前の列は押しを拒否。奥の列はヘッドを伸ばしてから引く。
                for (int distance : List.of(1, 2)) {
                    var base = origin.up(i * 3).south(3 * (distance - 1));
                    pair(world, base.east(distance), side, half(Blocks.GLOWSTONE, side), half(Blocks.RED_MUSHROOM_BLOCK, side.getOpposite()).with(MushroomBlock.NORTH, false));
                    world.setBlockState(base, STICKY);
                    power(world, base);
                }
            }
        }).createAndAdd(() -> {
            for (int i = 0; i < AXES.size(); i++) {
                var base = origin.up(i * 3);
                expect(ctx, base, STICKY);
                expect(ctx, base.south(3), STICKY.with(PistonBlock.EXTENDED, true));
                ctx.assertTrue(world.getBlockState(base.south(3).east()).isOf(Blocks.PISTON_HEAD), "引く前にヘッドが伸びきる");
            }
        }).createAndAddReported(() -> {
            for (int i = 0; i < AXES.size(); i++) {
                var base = origin.up(i * 3);
                world.removeBlock(base.west(), false);
                world.removeBlock(base.south(3).west(), false);
            }
        });
        Runnable check = () -> {
            for (int i = 0; i < AXES.size(); i++) {
                var base = origin.up(i * 3);
                expect(ctx, base, STICKY);
                expect(ctx, base.south(3), STICKY);
                checkDouble(ctx, base.east(), AXES.get(i));
                checkDouble(ctx, base.south(3).east(2), AXES.get(i));
                expect(ctx, base.east(2), Blocks.AIR.getDefaultState());
                expect(ctx, base.south(3).east(), Blocks.AIR.getDefaultState());
            }
        };
        var unload = new ReplacementProbe(world, origin, () -> {});
        runner.createAndAdd(() -> {
            for (int i = 0; i < AXES.size(); i++) expect(ctx, origin.up(i * 3).south(3), STICKY);
        }).createAndAddReported(() -> {
            check.run();
            world.setChunkForced(chunk.x, chunk.z, false);
        }).createAndAdd(() -> ctx.assertTrue(unload.chunkUnloads > 0 && !world.isChunkLoaded(origin), "実アンロード待ち"))
                .createAndAddReported(() -> {
                    unload.close();
                    world.setChunkForced(chunk.x, chunk.z, true);
                }).createAndAdd(() -> {
                    ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "再読み込み待ち");
                    check.run();
                }).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, false)).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = CHUNK_RELOAD_TICKS)
    public void movingSinglesResumeFromDisk(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(new BlockPos(1, 1, 3216)));
        var origin = chunk.getBlockPos(4, 128, 5);
        var states = List.of(half(Blocks.SCULK, Direction.UP), half(Blocks.GLASS, Direction.WEST));
        for (int i = 0; i < states.size(); i++) {
            var base = origin.up(3 * i);
            world.setBlockState(base, STICKY);
            world.setBlockState(base.east(), states.get(i));
            world.setBlockState(base.west(), Blocks.REDSTONE_BLOCK.getDefaultState(), Block.FORCE_STATE);
            // tick対象外でバニラの伸長イベントを実行し、移動途中のBEを保存する。
            STICKY.onSyncedBlockEvent(world, base, 0, Direction.EAST.getId());
            ctx.assertTrue(world.getBlockEntity(base.east(2)) instanceof PistonBlockEntity moving
                    && moving.getPushedBlock() == states.get(i), "保存前の移動中のハーフ");
        }
        var probe = new ReplacementProbe(world, origin, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(origin),
                "移動中チャンクの実アンロード待ち")).createAndAddReported(() -> {
            probe.close();
            world.setChunkForced(chunk.x, chunk.z, true);
        }).createAndAdd(() -> {
            for (int i = 0; i < states.size(); i++) expect(ctx, origin.up(i * 3).east(2), states.get(i));
        }).createAndAddReported(() -> {
            for (int i = 0; i < states.size(); i++) world.removeBlock(origin.up(i * 3).west(), false);
        }).expectMinDurationAndRun(5, () -> {
            try {
                var packet = new ChunkData(world.getWorldChunk(origin));
                var mirror = new WorldChunk(world, chunk);
                mirror.loadFromPacket(packet.getSectionsDataBuf(), packet.getHeightmap(), packet.getBlockEntities(chunk.x, chunk.z));
                for (int i = 0; i < states.size(); i++) {
                    var base = origin.up(i * 3);
                    expect(ctx, base, STICKY);
                    expect(ctx, base.east(), states.get(i));
                    expect(ctx, base.east(2), Blocks.AIR.getDefaultState());
                    for (int n = 0; n <= 2; n++) ctx.assertTrue(mirror.getBlockState(base.east(n)) == world.getBlockState(base.east(n)),
                            "参加側のセル " + base.east(n));
                }
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }
}
