package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.GameMode;
import net.minecraft.world.LightType;
import net.minecraft.world.tick.ChunkTickScheduler;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.ComponentRefGameTests.placeVerticalDouble;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class ComponentReplacementGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final MutationCause NATURAL = MutationCause.natural();

    private static ComponentContainer cell(TestContext ctx) {
        return ComponentLookup.resolve(ctx.getWorld(), ctx.getAbsolutePos(POS)).orElseThrow();
    }

    private static AbstractDoubleSlabBlockEntity entity(TestContext ctx) {
        return (AbstractDoubleSlabBlockEntity)ctx.getBlockEntity(POS);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void materialTransitionsInEverySlot(TestContext ctx) {
        record Pair(Block from, Block to) {}
        for (Pair pair : List.of(new Pair(Blocks.GRASS_BLOCK, Blocks.DIRT), new Pair(Blocks.SPONGE, Blocks.WET_SPONGE),
                new Pair(Blocks.CUT_COPPER, Blocks.EXPOSED_CUT_COPPER), new Pair(Blocks.BRAIN_CORAL_BLOCK, Blocks.DEAD_BRAIN_CORAL_BLOCK),
                new Pair(Blocks.BLUE_CONCRETE_POWDER, Blocks.BLUE_CONCRETE), new Pair(Blocks.OAK_LOG, Blocks.STRIPPED_OAK_LOG))) {
            for (Direction.Axis axis : Direction.Axis.values()) {
                for (ComponentLocation slot : List.of(ComponentLocation.POSITIVE, ComponentLocation.NEGATIVE)) {
                    Block first = slot == ComponentLocation.POSITIVE ? pair.from() : Blocks.STONE;
                    Block second = slot == ComponentLocation.NEGATIVE ? pair.from() : Blocks.STONE;
                    if (axis == Direction.Axis.Y) {
                        placeDouble(ctx, POS, ModBlockMap.toSlab(first), ModBlockMap.toSlab(second));
                    } else {
                        placeVerticalDouble(ctx, POS, ModBlockMap.toVerticalSlab(first), ModBlockMap.toVerticalSlab(second),
                                axis == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
                    }
                    var before = cell(ctx);
                    var ref = before.get(slot).orElseThrow();
                    var result = ComponentMutations.replaceComponent(ctx.getWorld(), ref, pair.to(), NATURAL);
                    var after = cell(ctx);
                    var replaced = after.get(slot).orElseThrow();
                    ctx.assertTrue(result.outcome() == MutationResult.Outcome.REPLACED && result.replaced().equals(List.of(replaced))
                            && replaced.sourceBlock() == pair.to() && replaced.side() == ref.side() && after.axis() == axis,
                            "置き換え先・向き " + pair + " " + ref);
                    ctx.assertTrue(after.get(slot.partner()).equals(before.get(slot.partner())), "相方が変わった " + ref);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dryAndWaterloggedSingles(TestContext ctx) {
        ItemStack tool = new ItemStack(Items.DIAMOND_AXE);
        var cause = MutationCause.itemUse(ctx.createMockPlayer(GameMode.SURVIVAL), tool);
        for (Direction side : Direction.values()) {
            for (boolean wet : List.of(false, true)) {
                boolean horizontal = side.getAxis().isVertical();
                BlockState initial = horizontal
                        ? ModBlocks.DIRT_SLAB.getDefaultState().with(SlabBlock.TYPE, side == Direction.UP ? SlabType.TOP : SlabType.BOTTOM)
                        : ModBlocks.DIRT_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, side);
                ctx.setBlockState(POS, initial.with(Properties.WATERLOGGED, wet));
                BlockState target = horizontal
                        ? ModBlocks.WET_SPONGE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE)
                        : ModBlocks.WET_SPONGE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.IS_DOUBLE, true);
                var events = listen(ctx, POS);
                var result = ComponentMutations.replaceComponent(ctx.getWorld(), cell(ctx).single(), target.with(Properties.WATERLOGGED, !wet), cause);
                ctx.assertTrue(result.cause() == cause && tool.getDamage() == 0 && events.equals(List.of(GameEvent.BLOCK_CHANGE)), "単体の効果");
                var after = cell(ctx).single();
                ctx.assertTrue(result.replaced().equals(List.of(after)) && after.side() == side && after.sourceBlock() == Blocks.WET_SPONGE
                        && after.state().get(Properties.WATERLOGGED) == wet, "単体 " + after);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void batchPublishesOnceAndSyncsRenderStates(TestContext ctx) {
        placeVerticalDouble(ctx, POS, ModBlocks.SPONGE_VERTICAL_SLAB, ModBlocks.MYCELIUM_VERTICAL_SLAB, VerticalSlabAxis.Z);
        ctx.setBlockState(POS.up(), Blocks.SNOW_BLOCK);
        // 外側が同じ、明るくなる、暗くなる場合のすべてで通知時の中身を検査する。
        checkBatch(ctx, Blocks.WET_SPONGE, Blocks.GRASS_BLOCK, 0, 0, 2);
        checkBatch(ctx, Blocks.GLOWSTONE, Blocks.GRASS_BLOCK, 15, 1, 1);
        checkBatch(ctx, Blocks.SPONGE, Blocks.DIRT, 0, 1, 2);
        ctx.complete();
    }

    private static void checkBatch(TestContext ctx, Block first, Block second, int light, int writes, int changes) {
        var before = cell(ctx);
        var events = listen(ctx, POS);
        var pos = before.pos();
        var be = entity(ctx);
        Runnable observe = () -> {
            var outer = ctx.getBlockState(POS);
            ctx.assertTrue(outer.getLuminance() == light && be.getBlockState() == outer && be.getCachedState() == outer,
                    "通知時の外側 " + outer);
            expectHalves(ctx, be, ModBlockMap.toVerticalSlab(first), ModBlockMap.toVerticalSlab(second));
        };
        try (var probe = new ReplacementProbe(ctx.getWorld(), pos, observe)) {
            var result = ComponentMutations.replaceComponents(ctx.getWorld(), pos, List.of(
                    new ComponentReplacement(before.components().getLast(), second),
                    new ComponentReplacement(before.components().getFirst(), first)), NATURAL);
            ctx.assertTrue(result.replaced().size() == changes && result.replaced().getFirst().location() == ComponentLocation.POSITIVE
                    && result.drops().isEmpty() && result.removed().isEmpty(), "結果 " + result);
            ctx.assertTrue(probe.writes == writes && probe.dirty == 1 && probe.listeners == 1 && probe.neighbors == 1,
                    "書込・dirty・同期・隣通知 " + List.of(probe.writes, probe.dirty, probe.listeners, probe.neighbors));
        }
        ctx.assertTrue(events.size() == changes && events.stream().allMatch(GameEvent.BLOCK_CHANGE::equals), "イベント " + events);
        if (second == Blocks.GRASS_BLOCK) ctx.assertTrue(be.getNegativeSlabState().get(Properties.SNOWY), "雪が反映されていない");
        var disk = be.createComponentlessNbt(ctx.getWorld().getRegistryManager());
        ctx.assertTrue(!disk.contains("positive_render_state") && !disk.contains("negative_render_state"), "通信専用の状態が保存された");
        NbtCompound packet = ((BlockEntityUpdateS2CPacket)be.toUpdatePacket()).getNbt();
        for (var nbt : List.of(packet, be.toInitialChunkDataNbt(ctx.getWorld().getRegistryManager()))) {
            var mirror = new DoubleVerticalSlabBlockEntity(pos, ctx.getBlockState(POS));
            mirror.read(nbt, ctx.getWorld().getRegistryManager());
            ctx.assertTrue(mirror.getRenderData().equals(be.getRenderData()), "受信側の描画データ " + mirror.getRenderData());
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void refreshEnvironmentPreservesPartner(TestContext ctx) {
        // 隣更新を送らず、置換自体の再計算を検証する。
        placeDouble(ctx, POS, ModBlocks.GRASS_SLAB, Blocks.STONE_SLAB);
        ctx.getWorld().setBlockState(ctx.getAbsolutePos(POS.up()), Blocks.SNOW_BLOCK.getDefaultState(), Block.FORCE_STATE);
        var top = cell(ctx).components().getFirst();
        var updated = ComponentMutations.replaceComponent(ctx.getWorld(), top, top.state(), NATURAL);
        var snowyTop = entity(ctx).getPositiveSlabState();
        ctx.assertTrue(updated.changed() && snowyTop.get(Properties.SNOWY), "同じブロックの状態更新");
        ctx.getWorld().setBlockState(ctx.getAbsolutePos(POS.up()), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        ComponentMutations.replaceComponent(ctx.getWorld(), cell(ctx).components().getLast(), Blocks.GRASS_BLOCK, NATURAL);
        ctx.assertTrue(entity(ctx).getPositiveSlabState() == snowyTop, "操作対象外の相方を再計算した");
        ctx.setBlockState(POS.up(), Blocks.SNOW_BLOCK);
        var bottom = cell(ctx).components().getLast();
        var covered = ComponentMutations.replaceComponent(ctx.getWorld(), bottom, bottom.state().with(Properties.SNOWY, true), NATURAL);
        ctx.assertTrue(!covered.changed() && !entity(ctx).getNegativeSlabState().get(Properties.SNOWY), "内側の雪");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void invalidBatchHasNoEffects(TestContext ctx) {
        placeDouble(ctx, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        var stale = cell(ctx).components().getLast();
        placeDouble(ctx, POS, Blocks.STONE_SLAB, Blocks.BIRCH_SLAB);
        ctx.setBlockState(POS.east(), Blocks.OAK_SLAB);
        var other = ComponentLookup.resolve(ctx.getWorld(), ctx.getAbsolutePos(POS.east())).orElseThrow().single();
        var before = cell(ctx);
        var first = new ComponentReplacement(before.components().getFirst(), Blocks.DIRT);
        var last = before.components().getLast();
        var events = listen(ctx, POS);
        var be = entity(ctx);
        var nbt = be.createComponentlessNbt(ctx.getWorld().getRegistryManager());
        var outer = ctx.getBlockState(POS);
        try (var probe = new ReplacementProbe(ctx.getWorld(), before.pos(), () -> {})) {
            for (var invalid : List.of(first, new ComponentReplacement(other, Blocks.DIRT), new ComponentReplacement(stale, Blocks.DIRT),
                    new ComponentReplacement(last, Blocks.DIRT_PATH), new ComponentReplacement(last, ModBlocks.STONE_VERTICAL_SLAB),
                    new ComponentReplacement(last, Blocks.CHEST))) {
                var result = ComponentMutations.replaceComponents(ctx.getWorld(), before.pos(), List.of(first, invalid), NATURAL);
                ctx.assertTrue(!result.changed() && result.finalState() == outer && before.equals(cell(ctx)), "無効なバッチ " + invalid);
            }
            var same = ComponentMutations.replaceComponent(ctx.getWorld(), last, last.block(), NATURAL);
            ctx.assertTrue(!same.changed() && probe.writes == 0, "検証中の書き込み");
            probe.rejectWrite = true;
            var rejected = ComponentMutations.replaceComponents(ctx.getWorld(), before.pos(),
                    List.of(first, new ComponentReplacement(last, Blocks.GLOWSTONE)), NATURAL);
            ctx.assertTrue(!rejected.changed() && probe.writes == 1, "書き込み失敗時の結果 " + rejected);
            ctx.assertTrue(probe.dirty == 0 && probe.listeners == 0 && probe.neighbors == 0 && events.isEmpty(), "失敗時の通知");
        }
        ctx.assertTrue(ctx.getBlockState(POS) == outer && be == entity(ctx) && be.getBlockState() == outer && before.equals(cell(ctx))
                && nbt.equals(be.createComponentlessNbt(ctx.getWorld().getRegistryManager())), "失敗後に内容が変わった");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void pathRechecksCoverAndMaterial(TestContext ctx) {
        placeDouble(ctx, POS, ModBlocks.DIRT_PATH_SLAB, Blocks.STONE_SLAB);
        ctx.setBlockState(POS.up(), Blocks.STONE);
        ctx.setBlockState(POS.up(), Blocks.AIR);
        BlockPos vertical = POS.east(2);
        placeVerticalDouble(ctx, vertical, ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.DIRT_PATH_VERTICAL_SLAB, VerticalSlabAxis.X);
        ctx.setBlockState(vertical.up(), Blocks.STONE);
        ctx.setBlockState(vertical.up(), ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.WEST));
        BlockPos single = POS.south(2);
        ctx.setBlockState(single, ModBlocks.DIRT_PATH_SLAB);
        ctx.setBlockState(single.up(), Blocks.STONE);
        ctx.setBlockState(single.up(), Blocks.AIR);
        BlockPos replaced = vertical.south(2);
        placeDouble(ctx, replaced, ModBlocks.DIRT_PATH_SLAB, Blocks.OAK_SLAB);
        ctx.setBlockState(replaced.up(), Blocks.STONE);
        var path = ComponentLookup.get(ctx.getWorld(), ctx.getAbsolutePos(replaced), ComponentLocation.POSITIVE).orElseThrow();
        ComponentMutations.replaceComponent(ctx.getWorld(), path, Blocks.SPONGE, NATURAL);
        ctx.waitAndRun(3, () -> {
            expectHalves(ctx, entity(ctx), ModBlocks.DIRT_PATH_SLAB, Blocks.STONE_SLAB);
            expectHalves(ctx, (AbstractDoubleSlabBlockEntity)ctx.getBlockEntity(vertical), ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB);
            expectHalves(ctx, (AbstractDoubleSlabBlockEntity)ctx.getBlockEntity(replaced), ModBlocks.SPONGE_SLAB, Blocks.OAK_SLAB);
            ctx.expectBlock(ModBlocks.DIRT_PATH_SLAB, single);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blockedHorizontalPathAndWetSingles(TestContext ctx) {
        placeDouble(ctx, POS, ModBlocks.DIRT_PATH_SLAB, Blocks.OAK_SLAB);
        ctx.setBlockState(POS.up(), Blocks.STONE);
        BlockPos horizontal = POS.east(2);
        BlockPos vertical = POS.south(2);
        ctx.setBlockState(horizontal, ModBlocks.DIRT_PATH_SLAB.getDefaultState()
                .with(Properties.SLAB_TYPE, SlabType.TOP).with(Properties.WATERLOGGED, true));
        ctx.setBlockState(vertical, ModBlocks.DIRT_PATH_VERTICAL_SLAB.getDefaultState()
                .with(VerticalSlabBlock.FACING, Direction.NORTH).with(Properties.WATERLOGGED, true));
        ctx.setBlockState(horizontal.up(), Blocks.STONE);
        ctx.setBlockState(vertical.up(), Blocks.STONE);
        var events = listen(ctx, POS);
        ctx.waitAndRun(3, () -> {
            expectHalves(ctx, entity(ctx), ModBlocks.DIRT_SLAB, Blocks.OAK_SLAB);
            expectState(ctx, horizontal, ModBlocks.DIRT_SLAB.getDefaultState()
                    .with(Properties.SLAB_TYPE, SlabType.TOP).with(Properties.WATERLOGGED, true));
            expectState(ctx, vertical, ModBlocks.DIRT_VERTICAL_SLAB.getDefaultState()
                    .with(VerticalSlabBlock.FACING, Direction.NORTH).with(Properties.WATERLOGGED, true));
            ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE)), "横の道の復帰 " + events);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void replacementRelightsNeighbors(TestContext ctx) {
        placeDouble(ctx, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        var world = ctx.getWorld();
        var neighbor = ctx.getAbsolutePos(POS.up());
        ComponentMutations.replaceComponent(world, cell(ctx).components().getFirst(), Blocks.GLOWSTONE, NATURAL);
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, neighbor) == 14, "光源の追加");
        }).createAndAddReported(() -> {
            ComponentMutations.replaceComponent(world, cell(ctx).components().getFirst(), Blocks.OAK_PLANKS, NATURAL);
        }).createAndAdd(() -> {
            ctx.assertTrue(world.getLightLevel(LightType.BLOCK, neighbor) < 14, "光源の除去");
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void blockedPathsRunFromSavedTick(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        // テスト場の強制ロード範囲の外に、ブロック tick がまだ動かないセルを用意する。
        BlockPos remote = POS.east(512);
        BlockPos pos = ctx.getAbsolutePos(remote);
        ChunkPos chunk = new ChunkPos(pos);
        placeVerticalDouble(ctx, remote, ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.DIRT_PATH_VERTICAL_SLAB, VerticalSlabAxis.Z);
        ctx.setBlockState(remote.up(), Blocks.STONE);
        var original = world.getBlockEntity(pos);
        var ticks = (ChunkTickScheduler<Block>)world.getWorldChunk(pos).getBlockTickScheduler();
        var pending = ticks.getQueueAsStream().filter(t -> t.pos().equals(pos)).toList();
        ctx.assertTrue(pending.size() == 1 && pending.getFirst().type() == ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK
                && pending.getFirst().triggerTick() == world.getTime() + 1, "翌 tick の予定 " + pending);

        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(!world.getChunkManager().isChunkLoaded(chunk.x, chunk.z)
                    && !world.getBlockTickScheduler().isQueued(pos, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK), "アンロード待ち");
        }).createAndAddReported(() -> {
            var restored = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
            ctx.assertTrue(restored != null && restored != original, "保存した BE が復元されなかった");
            expectHalves(ctx, restored, ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.DIRT_PATH_VERTICAL_SLAB);
            ctx.assertTrue(world.getBlockTickScheduler().isQueued(pos, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK), "復元された予定がない");
            var events = listen(ctx, remote);
            world.setChunkForced(chunk.x, chunk.z, true);
            ctx.createTimedTaskRunner().createAndAdd(() -> {
                ctx.assertTrue(restored.getPositiveSlabState().isOf(ModBlocks.DIRT_VERTICAL_SLAB),
                        "再読み込みしたダブルの予定が実行されていない: " + pos);
            }).createAndAddReported(() -> {
                try {
                    expectHalves(ctx, restored, ModBlocks.DIRT_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB);
                    ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE, GameEvent.BLOCK_CHANGE)), "道の復帰 " + events);
                } finally {
                    ctx.setBlockState(remote.up(), Blocks.AIR);
                    ctx.setBlockState(remote, Blocks.AIR);
                    world.setChunkForced(chunk.x, chunk.z, false);
                }
                ctx.complete();
            });
        });
    }
}
