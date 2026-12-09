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
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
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
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var mob = EntityType.PIG.create(world);
        var item = new ItemEntity(world, 0, 0, 0, new ItemStack(Items.APPLE));
        var boat = new BoatEntity(world, 0, 0, 0);
        for (Direction soul : Direction.Type.HORIZONTAL) {
            source(world, base, soul, Blocks.MAGMA_BLOCK);
            water(world, base, 3);
            var pos = base.up();
            var field = ColumnField.read(world, pos);
            ctx.assertTrue(field.direction(.5 + soul.getOffsetX() * .25, .5 + soul.getOffsetZ() * .25) == 1
                    && field.direction(.5 - soul.getOffsetX() * .25, .5 - soul.getOffsetZ() * .25) == -1, "左右の描画方向");
            for (var entity : new Entity[]{player, mob, item, boat}) {
                for (double offset : new double[]{-.25, 0, .25}) {
                    entity.setPosition(pos.getX() + .5 + soul.getOffsetX() * offset, pos.getY(),
                            pos.getZ() + .5 + soul.getOffsetZ() * offset);
                    double width = entity.getWidth();
                    double near = offset - width / 2, far = offset + width / 2;
                    double scale = Math.min(1, width) / (width * width);
                    double up = Math.max(0, Math.min(.5, far) - Math.max(0, near)) * scale;
                    double down = Math.max(0, Math.min(0, far) - Math.max(-.5, near)) * scale;
                    entity.setVelocity(.2, 0, -.1);
                    hit(world, pos, entity);
                    close(ctx, entity.getVelocity().y, .06 * up - .03 * down);
                    close(ctx, entity.getVelocity().x, .2);
                }
            }
            player.setVelocity(0, 0, 0);
            item.setVelocity(0, 0, 0);
            player.setPosition(pos.getX() + .5 + soul.getOffsetX() * .25, pos.getY(), pos.getZ() + .5 + soul.getOffsetZ() * .25);
            item.setPosition(pos.getX() + .5 - soul.getOffsetX() * .25, pos.getY(), pos.getZ() + .5 - soul.getOffsetZ() * .25);
            hit(world, pos, player);
            hit(world, pos, item);
            ctx.assertTrue(player.getVelocity().y > 0 && item.getVelocity().y < 0, "同じセルの別々の速度");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void cappedVanillaEndpointsBeforeWeighting(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(ROOT);
        var item = EntityType.ITEM.create(world);
        source(world, base, Direction.EAST, Blocks.MAGMA_BLOCK);
        water(world, base, 2);
        for (boolean surface : new boolean[]{false, true}) {
            var pos = base.up(surface ? 2 : 1);
            item.setPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
            for (double v : new double[]{-1, -.899, -.299, 0, .695, 1.795, 2}) {
                item.setVelocity(0, v, 0);
                vanilla(item, surface, false);
                double up = item.getVelocity().y;
                item.setVelocity(0, v, 0);
                vanilla(item, surface, true);
                double down = item.getVelocity().y;
                item.setVelocity(0, v, 0);
                hit(world, pos, item);
                close(ctx, item.getVelocity().y, (up + down) / 2);
            }
        }
        var pos = base.up();
        // 水中で上昇 1/3、下降 2/3。幅 1/4 の Item を境界から 1/24 ずらす。
        item.setPosition(pos.getX() + .5 - 1.0 / 24, pos.getY(), pos.getZ() + .5);
        item.setVelocity(0, 0, 0);
        hit(world, pos, item);
        ctx.assertTrue(item.getVelocity().y == 0, "浮動小数点の残差を打ち消す");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_physics")
    public void particleTracksFitTheActiveHalf(TestContext ctx) {
        var random = net.minecraft.util.math.random.Random.create(1701);
        for (boolean x : new boolean[]{false, true}) {
            for (int n = -1; n <= 1; n++) {
                for (int p = -1; p <= 1; p++) {
                    var field = new ColumnField(x, n, p);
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
    public void adjacentColumnsUseOneInitialVelocity(TestContext ctx) {
        var world = ctx.getWorld();
        var left = ctx.getAbsolutePos(ROOT);
        var right = left.east();
        source(world, left, Direction.EAST, Blocks.MAGMA_BLOCK);
        world.setBlockState(right, Blocks.MAGMA_BLOCK.getDefaultState());
        water(world, left, 3);
        water(world, right, 3);
        var item = EntityType.ITEM.create(world);
        item.setPosition(right.getX(), left.getY() + 1, left.getZ() + .5);
        for (boolean reverse : new boolean[]{false, true}) {
            item.setVelocity(0, .69, 0);
            hit(world, (reverse ? right : left).up(), item);
            hit(world, (reverse ? left : right).up(), item);
            close(ctx, item.getVelocity().y, (.7 + .66) / 2);
        }
        ctx.complete();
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
        source(world, root, Direction.WEST, Blocks.MAGMA_BLOCK);
        water(world, root, 1);
        for (boolean passenger : new boolean[]{false, true}) {
            var boat = new BoatEntity(world, root.getX() + .5, root.getY() + 1, root.getZ() + .5);
            if (passenger) ctx.createMockPlayer(GameMode.SURVIVAL).startRiding(boat, true);
            var timer = (BoatBubbleInvoker)boat;
            // 一度柱から離れた場合、前のカウントを足さない。
            hit(world, root.up(), boat);
            timer.stepBubbleTimer();
            timer.stepBubbleTimer();
            for (int i = 0; i < 60; i++) {
                close(ctx, boat.getVelocity().y, 0);
                hit(world, root.up(), boat);
                timer.stepBubbleTimer();
            }
            double area = boat.getWidth() * boat.getWidth();
            close(ctx, boat.getVelocity().y, ((passenger ? 2.7 : .6) - .7) * .5 / area);
            ctx.assertTrue(boat.hasPassengers() == passenger, "上昇側の乗員");
        }
        for (Block material : new Block[]{Blocks.MAGMA_BLOCK, Blocks.SOUL_SAND}) {
            pair(world, root, Direction.EAST, half(material, Direction.EAST), half(material, Direction.WEST));
            var boat = new BoatEntity(world, root.getX() + .5, root.getY() + 1, root.getZ() + .5);
            EntityType.PIG.create(world).startRiding(boat, true);
            boat.setVelocity(0, 1, 0);
            for (int i = 0; i < 60; i++) {
                hit(world, root.up(), boat);
                ((BoatBubbleInvoker)boat).stepBubbleTimer();
            }
            ctx.assertTrue(boat.hasPassengers() == (material == Blocks.SOUL_SAND), "下降時だけ乗員が降りる");
        }
        ctx.complete();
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
            ctx.assertTrue(world.getBlockEntity(root) != old && new ColumnField(false, -1, 1).equals(field), "再読込した水柱");
        }).createAndAddReported(() -> {
            world.setChunkForced(chunk.x, chunk.z, false);
            source(world, root, Direction.NORTH, Blocks.OAK_PLANKS);
            var changed = ColumnField.read(world, root.up(4));
            ctx.assertTrue(changed.direction(.5, .25) == 1 && changed.direction(.5, .75) == 0, "相方の変更と泡の消失");
            close(ctx, changed.weights(root, new Box(root).offset(0, 1, .5)).up(), 0);
        }).completeIfSuccessful();
    }
}
