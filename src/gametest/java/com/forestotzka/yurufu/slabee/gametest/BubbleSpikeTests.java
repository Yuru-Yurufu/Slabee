package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.a1.ColumnField;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlockEntity;
import com.forestotzka.yurufu.slabee.gametest.mixin.BoatBubbleInvoker;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.block.enums.SlabType;
import net.minecraft.block.SlabBlock;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class BubbleSpikeTests implements FabricGameTest {
    private static final BlockPos ROOT = new BlockPos(2, 2, 2);

    private static void source(ServerWorld world, BlockPos root, Direction soul, Block partner) {
        pair(world, root, soul, half(Blocks.SOUL_SAND, soul), half(partner, soul.getOpposite()));
    }

    private static void water(ServerWorld world, BlockPos root, int height) {
        for (int i = 1; i <= height; i++) world.setBlockState(root.up(i), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        BubbleColumnBlock.update(world, root.up(), world.getBlockState(root));
    }

    private static void hit(ServerWorld world, BlockPos pos, Entity entity) {
        BlockState state = world.getBlockState(pos);
        state.onEntityCollision(world, pos, entity);
    }

    private static void close(TestContext ctx, double actual, double expected) {
        ctx.assertTrue(Math.abs(actual - expected) < 1e-8, "期待 " + expected + " 実測 " + actual);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void entityFootprintsBothAxesBothSlots(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(ROOT);
        for (Direction soul : Direction.Type.HORIZONTAL) {
            source(world, base, soul, Blocks.MAGMA_BLOCK);
            water(world, base, 3);
            var pos = base.up();
            for (double offset : new double[]{-.61, -.251, -.12, 0, .12, .251, .61}) {
                for (var entity : new Entity[]{ctx.createMockPlayer(GameMode.SURVIVAL), EntityType.PIG.create(world),
                        EntityType.ITEM.create(world), EntityType.BOAT.create(world)}) {
                    entity.setPosition(pos.getX() + .5 + soul.getOffsetX() * offset, pos.getY(),
                            pos.getZ() + .5 + soul.getOffsetZ() * offset);
                    double r = entity.getWidth() / 2;
                    boolean up = offset + r > 0 && offset - r < .5;
                    boolean down = offset - r < 0 && offset + r > -.5;
                    entity.setVelocity(.2, 0, -.1);
                    hit(world, pos, entity);
                    int layers = entity.getBoundingBox().maxY > pos.getY() + 1 ? 2 : 1;
                    if (layers == 2) hit(world, pos.up(), entity);
                    close(ctx, entity.getVelocity().y, layers * ((up ? .06 : 0) - (down ? .03 : 0)));
                    close(ctx, entity.getVelocity().x, .2);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void oppositeContactsFollowVanillaOrder(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(ROOT);
        for (var soul : new Direction[]{Direction.EAST, Direction.NORTH}) {
            source(world, base, soul, Blocks.MAGMA_BLOCK);
            water(world, base, 2);
            for (boolean surface : new boolean[]{false, true}) {
                var pos = base.up(surface ? 2 : 1);
                for (double v : new double[]{-1, -.899, -.299, -.03, 0, .695, 1.795, 2}) {
                    var item = EntityType.ITEM.create(world);
                    item.setPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                    item.setVelocity(0, v, 0);
                    boolean negativeDrags = soul == Direction.EAST;
                    vanilla(item, surface, negativeDrags);
                    vanilla(item, surface, !negativeDrags);
                    double expected = item.getVelocity().y;
                    item.setVelocity(0, v, 0);
                    hit(world, pos, item);
                    close(ctx, item.getVelocity().y, expected);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void particleTracksFitTheActiveHalf(TestContext ctx) {
        var random = net.minecraft.util.math.random.Random.create(1701);
        for (boolean x : new boolean[]{false, true}) {
            for (int n = -1; n <= 1; n++) {
                for (int p = -1; p <= 1; p++) {
                    var field = new ColumnField(x, false, n, p);
                    for (int sample = 0; sample < 256; sample++) {
                        int side = sample & 1;
                        int sign = side == 0 ? n : p;
                        var trace = field.sample(side, random);
                        ctx.assertTrue((trace == null) == (sign == 0), "発生しない側");
                        if (trace == null) continue;
                        double along = x ? trace.x() : trace.z();
                        double end = trace.y() + trace.step() * ColumnField.Trace.LIFETIME;
                        ctx.assertTrue(along > side * .5 + .05 && along < side * .5 + .45
                                && Math.signum(trace.step()) == sign && end > 0 && end < 1, "軌跡と泡の幅");
                    }
                }
            }
        }
        ctx.complete();
    }

    private static void vanilla(Entity e, boolean surface, boolean drag) {
        if (surface) e.onBubbleColumnSurfaceCollision(drag);
        else e.onBubbleColumnCollision(drag);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void adjacentHalfColumnsCountOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        var right = left.east();
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            double step = material == Blocks.SOUL_SAND ? .06 : -.03;
            pair(world, left, Direction.EAST, half(material, Direction.EAST), half(Blocks.DIRT, Direction.WEST));
            pair(world, right, Direction.WEST, half(material, Direction.WEST), half(Blocks.DIRT, Direction.EAST));
            water(world, left, 3);
            water(world, right, 3);
            var pig = EntityType.PIG.create(world);
            pig.setPosition(right.getX(), left.getY() + 1.5, left.getZ() + .5);
            hit(world, left.up(), pig);
            hit(world, left.up(2), pig);
            hit(world, right.up(), pig);
            hit(world, right.up(2), pig);
            close(ctx, pig.getVelocity().y, 2 * step);

            // 同じ配置を通常ブロックに替えると両方のコールバックが効く。
            world.setBlockState(left, material.getDefaultState());
            world.setBlockState(right, material.getDefaultState());
            water(world, left, 3);
            water(world, right, 3);
            pig.setVelocity(0, 0, 0);
            hit(world, left.up(), pig);
            hit(world, right.up(), pig);
            close(ctx, pig.getVelocity().y, 2 * step);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void strongestContactAndNextTick(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        var right = left.east();
        world.setBlockState(left, half(Blocks.SOUL_SAND, Direction.UP));
        world.setBlockState(right, half(Blocks.SOUL_SAND, Direction.WEST));
        water(world, left, 3);
        water(world, right, 3);
        var item = EntityType.ITEM.create(world);
        item.setPosition(right.getX(), left.getY() + 1, right.getZ() + .5);
        hit(world, left.up(), item);
        hit(world, right.up(), item);
        close(ctx, item.getVelocity().y, .06);
        var crossing = EntityType.ITEM.create(world);
        crossing.setPosition(left.getX() + .5, left.getY() + 1, left.getZ() + .5);
        hit(world, left.up(), crossing);
        close(ctx, crossing.getVelocity().y, .03);
        crossing.setPosition(right.getX() + .25, right.getY() + 1, right.getZ() + .5);
        hit(world, right.up(), crossing);
        close(ctx, crossing.getVelocity().y, .06);
        ctx.runAtTick(ctx.getTick() + 1, () -> {
            hit(world, right.up(), item);
            hit(world, left.up(), item);
            close(ctx, item.getVelocity().y, .12);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void strongestSourceOnlyCompetesAtItsOwnHeight(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        var right = left.east();
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            world.setBlockState(left, half(material, Direction.EAST));
            world.setBlockState(right, half(material, Direction.UP));
            world.setBlockState(left.up(2), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            water(world, left, 1);
            water(world, right, 3);
            var player = ctx.createMockPlayer(GameMode.SURVIVAL);
            player.setPosition(right.getX(), left.getY() + 1.1, left.getZ() + .5);
            hit(world, left.up(), player);
            hit(world, right.up(), player);
            hit(world, right.up(2), player);
            // 下段は左の全力（水面）、上段は右の半力（水中）。
            close(ctx, player.getVelocity().y, material == Blocks.SOUL_SAND ? .1 + .03 : -.03 - .015);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void movingIntoStrongerColumnKeepsCapsAcrossHeights(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        var right = left.east();
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            world.setBlockState(left, half(material, Direction.UP));
            world.setBlockState(right, half(material, Direction.WEST));
            water(world, left, 3);
            water(world, right, 3);
            var player = ctx.createMockPlayer(GameMode.SURVIVAL);
            boolean up = material == Blocks.SOUL_SAND;
            player.setVelocity(0, up ? .69 : -.29, 0);
            for (var root : new BlockPos[]{left, right}) {
                player.setPosition(root.getX() + .5, root.getY() + 1, root.getZ() + .5);
                hit(world, root.up(), player);
                hit(world, root.up(2), player);
                close(ctx, player.getVelocity().y, (up ? .7 : -.3) * (root.equals(left) ? .5 : 1));
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void strongestContactPreservesInterveningVanillaCap(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        world.setBlockState(left, half(Blocks.SOUL_SAND, Direction.UP));
        world.setBlockState(left.east(), Blocks.MAGMA_BLOCK.getDefaultState());
        world.setBlockState(left.east(2), half(Blocks.SOUL_SAND, Direction.WEST));
        for (int i = 0; i < 3; i++) water(world, left.east(i), 3);
        var boat = new BoatEntity(world, left.getX() + 1.5, left.getY() + 1, left.getZ() + .5);
        boat.setVelocity(0, .69, 0);
        for (int i = 0; i < 3; i++) hit(world, left.east(i).up(), boat);
        close(ctx, boat.getVelocity().y, .7);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void contiguousThicknessAndCaps(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(ROOT);
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            var bottom = half(material, Direction.DOWN);
            var top = half(material, Direction.UP);
            var stone = half(Blocks.STONE, Direction.DOWN);
            world.setBlockState(root.down(), Blocks.STONE.getDefaultState());
            world.setBlockState(root, bottom);
            checkStrength(ctx, root, material, .5);
            world.setBlockState(root.down(), top);
            checkStrength(ctx, root, material, 1);
            world.setBlockState(root.down(), material.getDefaultState());
            checkStrength(ctx, root, material, 1);
            world.setBlockState(root, top);
            checkStrength(ctx, root, material, .5);
            world.setBlockState(root, bottom.with(SlabBlock.TYPE, SlabType.DOUBLE));
            checkStrength(ctx, root, material, 1);
            pair(world, root, Direction.UP, top, stone);
            checkStrength(ctx, root, material, .5);
            pair(world, root, Direction.UP, top, bottom);
            checkStrength(ctx, root, material, 1);
            pair(world, root, Direction.UP, half(Blocks.STONE, Direction.UP), bottom);
            water(world, root, 2);
            ctx.assertTrue(world.getBlockState(root.up()).isOf(Blocks.WATER), "覆われた発生源");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void thicknessUnderPartOfOneHorizontalSlab(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(ROOT);
        for (Block material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            world.setBlockState(root.down(), half(material, Direction.EAST));
            world.setBlockState(root, half(material, Direction.DOWN));
            water(world, root, 2);
            for (double x : new double[]{.25, .5, .75}) {
                var item = EntityType.ITEM.create(world);
                item.setPosition(root.getX() + x, root.getY() + 1, root.getZ() + .5);
                hit(world, root.up(), item);
                close(ctx, item.getVelocity().y, (material == Blocks.SOUL_SAND ? .06 : -.03) * (x < .5 ? .5 : 1));
            }
        }
        ctx.complete();
    }

    private static void checkStrength(TestContext ctx, BlockPos root, Block material, double strength) {
        var world = ctx.getWorld();
        water(world, root, 2);
        boolean up = material == Blocks.SOUL_SAND;
        for (boolean surface : new boolean[]{false, true}) {
            var pos = root.up(surface ? 2 : 1);
            for (double initial : new double[]{0, up ? 2 : -1}) {
                var item = EntityType.ITEM.create(world);
                item.setPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                item.setVelocity(0, initial, 0);
                hit(world, pos, item);
                double expected = up ? Math.min(strength * (surface ? 1.8 : .7), initial + strength * (surface ? .1 : .06))
                        : Math.max(-strength * (surface ? .9 : .3), initial - strength * .03);
                close(ctx, item.getVelocity().y, expected);
            }
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void singleEmptyHalfAndIdenticalSources(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(ROOT);
        for (Direction side : Direction.Type.HORIZONTAL) {
            for (Block source : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
                world.setBlockState(base, half(source, side));
                water(world, base, 2);
                int sign = source == Blocks.SOUL_SAND ? 1 : -1;
                var field = ColumnField.read(world, base.up(2));
                close(ctx, field.direction(.5 + .25 * side.getOffsetX(), .5 + .25 * side.getOffsetZ()), sign);
                close(ctx, field.direction(.5 - .25 * side.getOffsetX(), .5 - .25 * side.getOffsetZ()), 0);
                var item = EntityType.ITEM.create(world);
                item.setPosition(base.getX() + .5 - .25 * side.getOffsetX(), base.getY() + 1,
                        base.getZ() + .5 - .25 * side.getOffsetZ());
                hit(world, base.up(), item);
                close(ctx, item.getVelocity().y, 0);
                pair(world, base, side, half(source, side), half(source, side.getOpposite()));
                hit(world, base.up(), item);
                close(ctx, item.getVelocity().y, sign > 0 ? .06 : -.03);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void boatSurfaceLaunchAfterSixtyContacts(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(ROOT);
        for (var side : Direction.Type.HORIZONTAL) {
            source(world, root, side, Blocks.MAGMA_BLOCK);
            water(world, root, 1);
            for (double offset : new double[]{-.3, 0, .3}) {
                boolean up = offset > 0 || offset == 0 && side.getDirection() == Direction.AxisDirection.POSITIVE;
                for (boolean rider : new boolean[]{false, true}) {
                    var boat = new BoatEntity(world, root.getX() + .5 + side.getOffsetX() * offset, root.getY() + 1,
                            root.getZ() + .5 + side.getOffsetZ() * offset);
                    if (rider) ctx.createMockPlayer(GameMode.SURVIVAL).startRiding(boat, true);
                    launch(ctx, root, boat);
                    close(ctx, boat.getVelocity().y, up ? (rider ? 2.7 : .6) : -.7);
                    ctx.assertTrue(boat.hasPassengers() == (rider && up), "下降時の降船");
                }
            }
        }
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.MAGMA_BLOCK}) {
            world.setBlockState(root, half(material, Direction.UP));
            water(world, root, 1);
            var boat = new BoatEntity(world, root.getX() + .5, root.getY() + 1, root.getZ() + .5);
            ctx.createMockPlayer(GameMode.SURVIVAL).startRiding(boat, true);
            launch(ctx, root, boat);
            close(ctx, boat.getVelocity().y, material == Blocks.SOUL_SAND ? 1.35 : -.35);
            ctx.assertTrue(boat.hasPassengers() == (material == Blocks.SOUL_SAND), "半分の強さでも降船");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void boatChoosesOneSourceAcrossCells(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        for (var axis : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            var right = left.offset(axis);
            world.setBlockState(left, half(Blocks.SOUL_SAND, Direction.UP));
            for (boolean split : new boolean[]{false, true}) {
                if (split) pair(world, right, axis, half(Blocks.MAGMA_BLOCK, axis), half(Blocks.MAGMA_BLOCK, axis.getOpposite()));
                else world.setBlockState(right, half(Blocks.MAGMA_BLOCK, Direction.UP));
                water(world, left, 1);
                water(world, right, 1);
                var boat = new BoatEntity(world, left.getX() + .5 + .5 * axis.getOffsetX(), left.getY() + 1,
                        left.getZ() + .5 + .5 * axis.getOffsetZ());
                var timer = (BoatBubbleInvoker)boat;
                for (int i = 0; i < 60; i++) {
                    hit(world, left.up(), boat);
                    hit(world, right.up(), boat);
                    timer.stepBubbleTimer();
                }
                // 同幅なら後のセル。二つの縦ハーフなら各々より広い横ハーフが勝つ。
                close(ctx, boat.getVelocity().y, split ? .3 : -.35);
            }
            world.setBlockState(right, Blocks.AIR.getDefaultState());
            world.setBlockState(right.up(), Blocks.AIR.getDefaultState());
        }
        ctx.complete();
    }

    private static void launch(TestContext ctx, BlockPos root, BoatEntity boat) {
        var timer = (BoatBubbleInvoker)boat;
        hit(ctx.getWorld(), root.up(), boat);
        timer.stepBubbleTimer();
        timer.stepBubbleTimer();
        for (int i = 0; i < 60; i++) {
            close(ctx, boat.getVelocity().y, 0);
            hit(ctx.getWorld(), root.up(), boat);
            timer.stepBubbleTimer();
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void predictionFromInitialChunkPayload(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(ROOT);
        for (Direction side : Direction.Type.HORIZONTAL) {
            source(world, root, side, Blocks.MAGMA_BLOCK);
            water(world, root, 3);
            var server = world.getBlockEntity(root);
            var outer = world.getBlockState(root);
            var copy = new DoubleVerticalSlabBlockEntity(root, outer);
            copy.readNbt(server.toInitialChunkDataNbt(world.getRegistryManager()), world.getRegistryManager());
            var packetView = new net.minecraft.world.BlockView() {
                public net.minecraft.block.entity.BlockEntity getBlockEntity(BlockPos p) { return p.equals(root) ? copy : null; }
                public BlockState getBlockState(BlockPos p) { return p.equals(root) ? outer : Blocks.BUBBLE_COLUMN.getDefaultState(); }
                public net.minecraft.fluid.FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
                public int getHeight() { return world.getHeight(); }
                public int getBottomY() { return world.getBottomY(); }
            };
            ctx.assertTrue(ColumnField.read(world, root.up(3)).equals(ColumnField.read(packetView, root.up(3))),
                    "初期チャンクの同期データから同じ場を復元");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics", tickLimit = CHUNK_RELOAD_TICKS)
    public void reloadSourceAndReplacePartner(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(ROOT.west(4096)));
        var root = chunk.getBlockPos(8, 100, 8);
        source(world, root, Direction.SOUTH, Blocks.MAGMA_BLOCK);
        water(world, root, 4);
        var old = world.getBlockEntity(root);
        var probe = new ReplacementProbe(world, root, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(root), "実アンロード待ち")).createAndAddReported(() -> {
            probe.close();
            world.setChunkForced(chunk.x, chunk.z, true);
        }).createAndAdd(() -> {
            var field = ColumnField.read(world, root.up(4));
            ctx.assertTrue(world.getBlockEntity(root) != old && new ColumnField(false, false, -1, 1).equals(field), "再読込した水柱");
        }).createAndAddReported(() -> {
            world.setChunkForced(chunk.x, chunk.z, false);
            source(world, root, Direction.NORTH, Blocks.OAK_PLANKS);
            var changed = ColumnField.read(world, root.up(4));
            ctx.assertTrue(changed.direction(.5, .25) == 1 && changed.direction(.5, .75) == 0, "相方の変更と泡の消失");
            close(ctx, changed.area(root, new Box(root).offset(0, 1, .5), false), 0);
        }).completeIfSuccessful();
    }
}
