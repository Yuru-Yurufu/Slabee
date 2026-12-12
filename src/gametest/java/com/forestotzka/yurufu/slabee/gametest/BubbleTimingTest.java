package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.BubbleSource;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import org.slf4j.LoggerFactory;

import jdk.jfr.Event;
import jdk.jfr.Name;
import java.util.Arrays;
import java.util.Locale;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class BubbleTimingTest implements FabricGameTest {
    @Name("slabee.BubbleContacts")
    static final class ContactBatch extends Event {
        public String fixture;
    }

    private static final int SAMPLES = 100;
    private static final int WARMUP = 40;
    private static final String[] TYPES = {"vanilla", "single", "horizontal", "mixed"};

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_timing", tickLimit = 800)
    public void equalHeightColumns(TestContext ctx) {
        var world = ctx.getWorld();
        var server = world.getServer();
        var cells = new BlockPos[TYPES.length][];
        var occupants = new Entity[1000];
        long[][] ticks = new long[TYPES.length][SAMPLES];
        long[][] costs = new long[TYPES.length][SAMPLES];
        for (int k = 0; k < TYPES.length; k++) {
            var root = ctx.getAbsolutePos(new BlockPos(2 + k * 4, 2, 2));
            cells[k] = fixture(world, root, k);
        }
        for (int n = 0; n < occupants.length; n++) {
            occupants[n] = switch (n % 4) {
                case 0 -> ctx.createMockPlayer(GameMode.SURVIVAL);
                case 1 -> EntityType.PIG.create(world);
                case 2 -> EntityType.ITEM.create(world);
                default -> EntityType.BOAT.create(world);
            };
        }
        int rounds = WARMUP + SAMPLES;
        // 各 tick に一種類だけ 1,000 回。次の tick で前回のサーバー全体の時間を読む。
        for (int i = 0; i <= rounds * TYPES.length; i++) {
            int step = i;
            ctx.runAtTick(ctx.getTick() + 1 + i, () -> {
                if (step > 0) {
                    int previous = step - 1;
                    int sample = previous / TYPES.length - WARMUP;
                    if (sample >= 0) {
                        long[] ring = server.getTickTimes();
                        ticks[previous % TYPES.length][sample] = ring[(server.getTicks() - 1) % ring.length];
                    }
                }
                if (step == rounds * TYPES.length) {
                    SlabeeTestUtil.expectHalves(ctx, (AbstractDoubleSlabBlockEntity)world.getBlockEntity(cells[2][0].down()),
                            ModBlocks.SOUL_SAND_SLAB, Blocks.STONE_SLAB);
                    SlabeeTestUtil.expectHalves(ctx, (AbstractDoubleSlabBlockEntity)world.getBlockEntity(cells[3][0].down()),
                            ModBlocks.SOUL_SAND_VERTICAL_SLAB, ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB);
                    for (int k = 0; k < TYPES.length; k++) {
                        LoggerFactory.getLogger("slabee-gametest").info("Bubble timing {} MSPT {} contact_ms_per_1000 {}",
                                TYPES[k], summary(ticks[k]), summary(costs[k]));
                    }
                    ctx.complete();
                    return;
                }
                int k = step % TYPES.length;
                var states = cells[k];
                ctx.assertTrue(world.getBlockState(states[3]).isOf(Blocks.BUBBLE_COLUMN), "測定中の水柱 " + TYPES[k]);
                for (int n = 0; n < occupants.length; n++) {
                    var pos = states[n % 4];
                    occupants[n].setPosition(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                }
                ContactBatch event = new ContactBatch();
                event.fixture = TYPES[k];
                event.begin();
                long start = System.nanoTime();
                for (int n = 0; n < occupants.length; n++) {
                    int j = n & 3;
                    var pos = states[j];
                    Entity e = occupants[n];
                    e.setVelocity(0, .01, 0);
                    world.getBlockState(pos).onEntityCollision(world, pos, e);
                }
                long elapsed = System.nanoTime() - start;
                event.commit();
                int sample = step / TYPES.length - WARMUP;
                if (sample >= 0) costs[k][sample] = elapsed;
            });
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_display_cost")
    public void particleDirectionLookup(TestContext ctx) {
        var world = ctx.getWorld();
        var root = ctx.getAbsolutePos(new BlockPos(2, 2, 2));
        pair(world, root, Direction.EAST, half(Blocks.SOUL_SAND, Direction.EAST), half(Blocks.MAGMA_BLOCK, Direction.WEST));
        for (int h = 1; h <= 64; h++) world.setBlockState(root.up(h), Blocks.BUBBLE_COLUMN.getDefaultState(), Block.FORCE_STATE);
        try {
            for (int height : new int[]{8, 64}) {
                var cell = root.up(height);
                long[] samples = new long[SAMPLES];
                for (int batch = -WARMUP; batch < SAMPLES; batch++) {
                    int up = 0;
                    long start = System.nanoTime();
                    for (int i = 0; i < 1000; i++) {
                        var field = BubbleSource.read(world, cell);
                        if (field.strengthAt((i & 1) == 0 ? .25 : .75, .5) > 0) up++;
                    }
                    long elapsed = System.nanoTime() - start;
                    ctx.assertTrue(up == 500, "左右の粒子の向き");
                    if (batch >= 0) samples[batch] = elapsed;
                }
                LoggerFactory.getLogger("slabee-gametest").info("Bubble particle lookup height={} ms_per_1000 {}", height, summary(samples));
            }
        } finally {
            for (int h = 64; h >= 0; h--) world.setBlockState(root.up(h), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        }
        ctx.complete();
    }

    private static BlockPos[] fixture(ServerWorld world, BlockPos root, int kind) {
        switch (kind) {
            case 0 -> world.setBlockState(root, Blocks.SOUL_SAND.getDefaultState());
            case 1 -> world.setBlockState(root, half(Blocks.SOUL_SAND, Direction.UP));
            case 2 -> pair(world, root, Direction.UP, half(Blocks.SOUL_SAND, Direction.UP), half(Blocks.STONE, Direction.DOWN));
            case 3 -> pair(world, root, Direction.EAST, half(Blocks.SOUL_SAND, Direction.EAST), half(Blocks.MAGMA_BLOCK, Direction.WEST));
            default -> throw new IllegalArgumentException();
        }
        for (int h = 1; h <= 8; h++) {
            var p = root.up(h);
            for (Direction d : Direction.Type.HORIZONTAL) world.setBlockState(p.offset(d), Blocks.GLASS.getDefaultState(), Block.FORCE_STATE);
            world.setBlockState(p, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        }
        BubbleColumnBlock.update(world, root.up(), world.getBlockState(root));
        return new BlockPos[]{root.up(), root.up(3), root.up(5), root.up(7)};
    }

    private static String summary(long[] ns) {
        Arrays.sort(ns);
        return String.format(Locale.ROOT, "%.4f/%.4f/%.4f/%.4f", Arrays.stream(ns).average().orElseThrow() / 1e6,
                ns[49] / 1e6, ns[94] / 1e6, ns[98] / 1e6);
    }
}
