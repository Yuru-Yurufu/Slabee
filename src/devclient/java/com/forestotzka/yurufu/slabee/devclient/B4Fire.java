package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.google.gson.JsonObject;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FireBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameRules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Only the active array is lit. All mutable state belongs to the integrated server thread. */
public final class B4Fire {
    private static final int SIDE = 16;
    static final int SOURCES = SIDE * SIDE;
    private static final int STRIDE = 4;

    private static B4Fixtures.Fixture fixture(String name, String note) {
        return new B4Fixtures.Fixture(name, B4Fixtures.Kind.FIRE, SIDE * STRIDE, SIDE * STRIDE, note);
    }

    static final B4Fixtures.Fixture VANILLA = fixture("vanilla", "バニラの白い羊毛");
    static final B4Fixtures.Fixture SINGLE = fixture("single", "白い羊毛の下付きハーフ");
    static final B4Fixtures.Fixture SINGLE_VERTICAL = fixture("single_vertical", "東向きの白い羊毛の縦ハーフ");
    static final B4Fixtures.Fixture HORIZONTAL = fixture("horizontal", "上が赤、下が白の羊毛ダブル");
    static final B4Fixtures.Fixture VERTICAL = fixture("vertical", "東が赤、西が白の羊毛の縦ダブル");
    static final List<B4Fixtures.Fixture> FIXTURES = List.of(VANILLA, SINGLE, SINGLE_VERTICAL, HORIZONTAL, VERTICAL);

    private static final BlockState FLAME = Blocks.FIRE.getDefaultState().with(FireBlock.AGE, 15);
    private static final BlockState WHITE_BOTTOM = ModBlocks.WHITE_WOOL_SLAB.getDefaultState();
    private static final BlockState RED_TOP = ModBlocks.RED_WOOL_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP);
    private static final BlockState WHITE_EAST = ModBlocks.WHITE_WOOL_VERTICAL_SLAB.getDefaultState()
            .with(VerticalSlabBlock.FACING, Direction.EAST);
    private static final BlockState RED_EAST = ModBlocks.RED_WOOL_VERTICAL_SLAB.getDefaultState()
            .with(VerticalSlabBlock.FACING, Direction.EAST);

    private static BlockPos source(int x, int y, int z, int i) {
        return new BlockPos(x + STRIDE * (i % SIDE) + 1, y + 1, z + STRIDE * (i / SIDE) + 1);
    }

    static int build(ServerWorld world, int y, B4Fixtures.Fixture fixture, int x, int z) {
        for (int i = 0; i < SOURCES; i++) {
            BlockPos fire = source(x, y, z, i);
            BlockPos target = fire.east();
            world.setBlockState(fire.down(), Blocks.NETHERRACK.getDefaultState());
            for (Direction side : Direction.values()) {
                if (side != Direction.WEST) world.setBlockState(target.offset(side), Blocks.STONE.getDefaultState());
            }
            placeTarget(world, target, fixture);
        }
        return SOURCES;
    }

    private static void placeTarget(ServerWorld world, BlockPos pos, B4Fixtures.Fixture fixture) {
        if (fixture == HORIZONTAL) {
            SceneBuilder.placeDouble(world, pos, ModBlocks.RED_WOOL_SLAB, ModBlocks.WHITE_WOOL_SLAB);
        } else if (fixture == VERTICAL) {
            SceneBuilder.placeDoubleVertical(world, pos, "x", ModBlocks.RED_WOOL_VERTICAL_SLAB, ModBlocks.WHITE_WOOL_VERTICAL_SLAB);
        } else {
            world.setBlockState(pos, singleTarget(fixture), Block.NOTIFY_ALL);
        }
    }

    private static BlockState singleTarget(B4Fixtures.Fixture fixture) {
        if (fixture == SINGLE) return WHITE_BOTTOM;
        if (fixture == SINGLE_VERTICAL) return WHITE_EAST;
        return Blocks.WHITE_WOOL.getDefaultState();
    }

    private static final class Lane {
        final BlockPos target;
        final BlockState intact;
        final Random random;
        final int seed;
        int visits;

        Lane(ServerWorld world, BlockPos source, int seed) {
            target = source.east();
            intact = world.getBlockState(target);
            this.seed = seed;
            random = Random.create(seed);
        }
    }

    private static B4Fire active;
    private final Map<BlockPos, Lane> lanes = new HashMap<>();
    private B4Fixtures.Fixture fixture;
    private boolean recording;
    private int unvisited;
    volatile boolean ready;
    private int unchanged, singleBurns, positiveBurns, negativeBurns, bothBurns, mismatches;
    private long tickNanos, burnoutNanos;

    void activate(ServerWorld world, B4Fixtures.Fixture next, int y) {
        for (BlockPos source : lanes.keySet()) world.removeBlock(source, false);
        lanes.clear();
        fixture = next;
        ready = false;
        unvisited = SOURCES;
        for (int i = 0; i < SOURCES; i++) {
            BlockPos source = source(B4Fixtures.originX(next), y, B4Fixtures.ORIGIN_Z, i);
            lanes.put(source, new Lane(world, source, i));
            world.setBlockState(source, FLAME, Block.NOTIFY_ALL);
        }
        active = this;
    }

    /** Called around the actual scheduler dispatch, including during warm-up and settling. */
    public static void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random, Operation<Void> tick) {
        B4Fire fire = active;
        Lane lane = fire == null ? null : fire.lanes.get(pos);
        if (lane == null) {
            if (fire != null && fire.recording) fire.mismatches++;
            tick.call(state, world, pos, random);
            return;
        }
        long start = fire.recording ? System.nanoTime() : 0;
        tick.call(state, world, pos, lane.random);
        long elapsed = fire.recording ? System.nanoTime() - start : 0;
        lane.visits++;
        if (!fire.ready && lane.visits == 1) {
            fire.unvisited--;
            fire.ready = fire.unvisited == 0;
        }
        BlockState after = world.getBlockState(lane.target);
        if (fire.recording) {
            fire.tickNanos += elapsed;
            if (after != lane.intact) fire.burnoutNanos += elapsed;
            fire.checkOutcome(lane, after);
        }
        if (after != lane.intact) placeTarget(world, lane.target, fire.fixture);
    }

    private void checkOutcome(Lane lane, BlockState after) {
        if (after == lane.intact) {
            unchanged++;
        } else if (fixture == HORIZONTAL && after == WHITE_BOTTOM) {
            positiveBurns++;
        } else if ((fixture == HORIZONTAL && after == RED_TOP) || (fixture == VERTICAL && after == RED_EAST)) {
            negativeBurns++;
        } else if ((after.isAir() || after.isOf(Blocks.FIRE)) && fixture != VERTICAL) {
            if (fixture == HORIZONTAL) bothBurns++;
            else singleBurns++;
        } else {
            mismatches++;
        }
    }

    private void checkArray(ServerWorld world) {
        if (!world.getGameRules().getBoolean(GameRules.DO_FIRE_TICK)) mismatches++;
        for (var entry : lanes.entrySet()) {
            Lane lane = entry.getValue();
            if (world.getBlockState(entry.getKey()) != FLAME || !intactTarget(world, lane)) mismatches++;
        }
    }

    private boolean intactTarget(ServerWorld world, Lane lane) {
        BlockState state = world.getBlockState(lane.target);
        if (fixture != HORIZONTAL && fixture != VERTICAL) return state == singleTarget(fixture);
        if (!(world.getBlockEntity(lane.target) instanceof AbstractDoubleSlabBlockEntity be)) return false;
        if (fixture == HORIZONTAL) {
            return state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)
                    && be.getPositiveSlabState().isOf(ModBlocks.RED_WOOL_SLAB)
                    && be.getNegativeSlabState().isOf(ModBlocks.WHITE_WOOL_SLAB);
        }
        return state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK) && state.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.X
                && be.getPositiveSlabState().isOf(ModBlocks.RED_WOOL_VERTICAL_SLAB)
                && be.getNegativeSlabState().isOf(ModBlocks.WHITE_WOOL_VERTICAL_SLAB);
    }

    void begin(ServerWorld world) {
        unchanged = singleBurns = positiveBurns = negativeBurns = bothBurns = mismatches = 0;
        tickNanos = burnoutNanos = 0;
        for (Lane lane : lanes.values()) {
            lane.visits = 0;
            lane.random.setSeed(lane.seed);
        }
        checkArray(world);
        recording = true;
    }

    JsonObject finish(ServerWorld world) {
        recording = false;
        checkArray(world);
        var visits = lanes.values().stream().mapToInt(lane -> lane.visits).summaryStatistics();
        JsonObject o = new JsonObject();
        o.addProperty("sources", visits.getCount());
        o.addProperty("scheduledTicks", visits.getSum());
        o.addProperty("minVisits", visits.getMin());
        o.addProperty("maxVisits", visits.getMax());
        o.addProperty("unchanged", unchanged);
        o.addProperty("singleBurns", singleBurns);
        o.addProperty("positiveOnlyBurns", positiveBurns);
        o.addProperty("negativeOnlyBurns", negativeBurns);
        o.addProperty("bothBurns", bothBurns);
        o.addProperty("mismatches", mismatches);
        o.addProperty("scheduledTickNanos", tickNanos);
        o.addProperty("burnoutTickNanos", burnoutNanos);
        return o;
    }
}
