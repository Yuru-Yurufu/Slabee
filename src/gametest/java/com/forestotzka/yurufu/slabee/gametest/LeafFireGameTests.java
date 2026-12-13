package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.LeafDistance;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.GameRules;
import net.minecraft.world.event.GameEvent;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.rolls;
import static net.minecraft.state.property.Properties.DISTANCE_1_7;
import static net.minecraft.state.property.Properties.PERSISTENT;

public class LeafFireGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(2, 6, 2);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_fire")
    public void burnLeavesWithoutLootInOneWrite(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var events = SlabeeTestUtil.listen(ctx, POS);
        for (var side : Direction.values()) {
            var face = side.getAxis().isVertical() ? Direction.NORTH : Direction.UP;
            for (boolean persistent : new boolean[]{false, true}) {
                var leaf = half(Blocks.OAK_LEAVES, side).with(PERSISTENT, persistent);
                for (boolean bothLeaves : new boolean[]{false, true}) {
                    var partner = bothLeaves ? half(Blocks.OAK_LEAVES, side.getOpposite()).with(PERSISTENT, !persistent)
                            : half(Blocks.STONE, side.getOpposite());
                    pair(world, pos, side, leaf, partner);
                    var expected = bothLeaves ? Blocks.AIR.getDefaultState() : partner;
                    int removed = bothLeaves ? 2 : 1;
                    events.clear();
                    var loot = world.getOrCreateRandom(leaf.getBlock().getLootTableKey().getValue());
                    loot.setSeed(1811);
                    long untouched = loot.nextLong();
                    loot.setSeed(1811);
                    try (var probe = new ReplacementProbe(world, pos, () -> ctx.assertTrue(
                            world.getBlockState(pos) == expected && world.getBlockEntity(pos) == null, "通知時のセル"))) {
                        var result = FireComponents.burn(world, pos, world.getBlockState(pos), face, 100, rolls(0, 0, 9), 0);
                        ctx.assertTrue(probe.writes == 1 && probe.listeners == 1 && probe.neighbors == 1, "書換えと通知は各1回");
                        ctx.assertTrue(result.removed().size() == removed && result.drops().isEmpty()
                                && events.stream().filter(GameEvent.BLOCK_DESTROY::equals).count() == removed, "枚数ごとの燃焼結果");
                    }
                    ctx.assertTrue(loot.nextLong() == untouched && world.getEntitiesByClass(ItemEntity.class,
                            new Box(pos).expand(1), item -> true).isEmpty(), "燃えた葉のドロップ・抽選は0");
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_fire")
    public void burningTheBridgeLeavesASingleToDecay(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var fire = pos.west();
        var east = half(Blocks.OAK_LEAVES, Direction.EAST).with(PERSISTENT, false);
        var west = half(Blocks.BIRCH_LEAVES, Direction.WEST);
        // 原木に触れるのは西半分だけ。東半分も同じセル内では距離1になる。
        world.setBlockState(pos.down(), half(Blocks.OAK_LOG, Direction.WEST));
        pair(world, pos, Direction.EAST, east, west);
        LeafDistance.update(world, pos);
        var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        ctx.assertTrue(be.getPositiveSlabState() == east.with(DISTANCE_1_7, 1)
                && be.getNegativeSlabState() == west.with(DISTANCE_1_7, 1), "燃える前は両側が支えられる");

        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean previous = rule.get();
        try {
            rule.set(true, world.getServer());
            world.setBlockState(fire.down(), Blocks.NETHERRACK.getDefaultState());
            world.setBlockState(fire, Blocks.FIRE.getDefaultState());
            try (var probe = new ReplacementProbe(world, pos, () -> ctx.assertTrue(
                    world.getBlockState(pos) == east.with(DISTANCE_1_7, 1), "火の通知から燃え残った葉が見える"))) {
                world.getBlockState(fire).scheduledTick(world, fire, new CheckedRandom(0) {
                    @Override public int nextInt(int bound) { return 0; }
                });
                ctx.assertTrue(probe.writes == 1 && probe.listeners == 1 && probe.neighbors == 1, "葉2枚から単体への書換え");
            }
        } finally {
            rule.set(previous, world.getServer());
        }
        var survivor = world.getBlockState(pos);
        ctx.assertTrue(survivor == east.with(DISTANCE_1_7, 1) && world.getBlockEntity(pos) == null
                && world.getBlockTickScheduler().isQueued(pos, survivor.getBlock()), "燃え残った自然葉だけが距離更新を予約");
        survivor.scheduledTick(world, pos, new CheckedRandom(35));
        ctx.assertTrue(world.getBlockState(pos) == east.with(DISTANCE_1_7, 7) && world.getBlockState(pos).hasRandomTicks(),
                "原木への接触を失い消滅対象になる");

        var loot = world.getOrCreateRandom(east.getBlock().getLootTableKey().getValue());
        // この乱数列では、自然消滅したオークの葉1枚から棒2本が出る。
        loot.setSeed(50);
        Block.getDroppedStacks(east, world, pos, null, null, ItemStack.EMPTY);
        long afterOne = loot.nextLong();
        loot.setSeed(50);
        world.getBlockState(pos).randomTick(world, pos, new CheckedRandom(35));
        ctx.assertTrue(world.isAir(pos) && loot.nextLong() == afterOne, "自然消滅は通常の葉1枚分の抽選");
        var drops = world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1), item -> true);
        ctx.assertTrue(drops.size() == 1 && ItemStack.areEqual(drops.getFirst().getStack(), new ItemStack(Items.STICK, 2)),
                "燃焼と自然消滅を合わせて棒2本だけ落ちる");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_fire", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void reloadBeforeAndAfterOneLeafBurns(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.south(2480)));
        var before = chunk.getBlockPos(5, 120, 5);
        var after = before.south(5);
        var natural = half(Blocks.OAK_LEAVES, Direction.EAST).with(PERSISTENT, false);
        var placed = half(Blocks.BIRCH_LEAVES, Direction.WEST);
        for (var pos : new BlockPos[]{before, after}) {
            world.setBlockState(pos.east(), Blocks.OAK_LOG.getDefaultState());
            pair(world, pos, Direction.EAST, natural, placed);
            LeafDistance.update(world, pos);
        }
        FireComponents.burn(world, before, world.getBlockState(before), Direction.WEST, 100, rolls(0), 0);
        var supported = natural.with(DISTANCE_1_7, 1);
        ctx.assertTrue(world.getBlockState(before) == supported, "保存前に永続側だけ燃える");

        var original = world.getBlockEntity(after);
        var probe = new ReplacementProbe(world, after, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(after),
                "燃焼前後のセルを含むチャンクの実アンロード待ち")).createAndAddReported(() -> {
            probe.close();
            world.setChunkForced(chunk.x, chunk.z, true);
        }).createAndAdd(() -> {
            ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "ブロックtick待ち");
            ctx.assertTrue(world.getBlockEntity(after) instanceof AbstractDoubleSlabBlockEntity be && be != original
                    && !be.hasPendingRead() && be.getPositiveSlabState() == supported
                    && be.getNegativeSlabState() == placed.with(DISTANCE_1_7, 1), "再読込した両側の距離と永続性");
        }).createAndAddReported(() -> {
            try {
                world.getBlockState(before).randomTick(world, before, new CheckedRandom(35));
                ctx.assertTrue(world.getBlockState(before) == supported && world.getBlockEntity(before) == null,
                        "燃焼後に保存した自然葉は支えがあれば残る");
                FireComponents.burn(world, after, world.getBlockState(after), Direction.EAST, 100, rolls(0), 0);
                world.getBlockState(after).scheduledTick(world, after, new CheckedRandom(35));
                world.getBlockState(after).randomTick(world, after, new CheckedRandom(35));
                ctx.assertTrue(world.getBlockState(after) == placed.with(DISTANCE_1_7, 7), "支えを焼失しても永続葉は残る");
            } finally {
                for (var pos : new BlockPos[]{before, after}) {
                    world.removeBlock(pos, false);
                    world.removeBlock(pos.east(), false);
                }
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }
}
