package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.ComponentGeometry;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.google.gson.JsonObject;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import net.minecraft.state.property.Properties;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

import java.util.List;

/** Complete waves on the server clock. Warm-up has its own counters and never enters a sample. */
abstract class B4Work {
    static final int LANES = 64;
    private static B4Fixtures.Fixture fixture(String name) {
        return new B4Fixtures.Fixture(name, B4Fixtures.Kind.WORK, 48, 48, "64 lanes, " + name);
    }
    static final B4Fixtures.Fixture VANILLA = fixture("vanilla"), SINGLE = fixture("single"), DOUBLE = fixture("double");
    static final B4Fixtures.Fixture WARMUP = fixture("warmup");
    static final List<B4Fixtures.Fixture> FIXTURES = List.of(VANILLA, SINGLE, DOUBLE);

    final BlockPos[] lanes = new BlockPos[LANES];
    B4Fixtures.Fixture fixture;
    ServerWorld world;
    private boolean running, measure;
    private int ticks, target;
    volatile boolean done;
    B4Probe.Sample sample;
    private final Object2LongOpenHashMap<String> counts = new Object2LongOpenHashMap<>();

    abstract int period();
    abstract void launch();
    void observe(int age) {}
    void prepare() {}
    abstract List<String> counters();

    private void locate(ServerWorld w, B4Fixtures.Fixture f, int baseY) {
        world = w;
        fixture = f == WARMUP ? DOUBLE : f;
        for (int i = 0; i < LANES; i++) lanes[i] = new BlockPos(B4Fixtures.originX(f) + 2 + 6 * (i % 8),
                baseY + 2, B4Fixtures.ORIGIN_Z + 2 + 6 * (i / 8));
    }

    int build(ServerWorld w, B4Fixtures.Fixture f, int y) {
        locate(w, f, y);
        prepare();
        return LANES;
    }

    void start(ServerWorld w, B4Fixtures.Fixture f, int y, int duration, boolean measure) {
        locate(w, f, y);
        counts.clear();
        for (String key : counters()) counts.put(key, 0L);
        counts.put("waves", 0);
        counts.put("mismatches", 0);
        target = Math.max(1, Math.ceilDiv(duration, period())) * period();
        ticks = 0;
        this.measure = measure;
        running = true;
        done = false;
    }

    void startTick(ServerWorld w) {
        if (!running || w != world) return;
        if (ticks == 0) {
            for (BlockPos p : lanes) {
                if (!w.getChunkManager().isTickingFutureReady(ChunkPos.toLong(p))) return;
            }
            if (measure) {
                B4Probe.start();
                B4Probe.onServerTickStart();
            }
        }
        if (ticks++ % period() == 0) {
            add("waves", 1);
            launch();
        }
    }

    void endTick(ServerWorld w) {
        if (running && ticks > 0 && w == world) observe((ticks - 1) % period() + 1);
    }

    void closeWindow() {
        if (!running || ticks != target) return;
        if (measure) sample = B4Probe.stop();
        running = false;
        done = true;
    }

    JsonObject results() {
        JsonObject out = new JsonObject();
        counts.forEach(out::addProperty);
        out.addProperty("ticks", ticks);
        return out;
    }

    long count(String key) { return counts.getLong(key); }
    void add(String key, long n) { counts.addTo(key, n); }
    void maximum(String key, long n) { if (n > count(key)) counts.put(key, n); }
    void check(boolean valid) { if (!valid) add("mismatches", 1); }

    void set(BlockPos pos, Block block) {
        world.setBlockState(pos, block.getDefaultState(), Block.NOTIFY_ALL);
    }

    void place(BlockPos pos, Block material, Block partner, Direction side) {
        if (fixture == VANILLA) {
            set(pos, material);
            return;
        }
        boolean horizontal = side == Direction.UP;
        Block subject = horizontal ? ModBlockMap.toSlab(material) : ModBlockMap.toVerticalSlab(material);
        BlockState first = ComponentGeometry.normalizeDoubleState(subject.getDefaultState(), side);
        if (material == Blocks.OAK_LEAVES) first = first.with(Properties.PERSISTENT, false);
        if (fixture == SINGLE) {
            world.setBlockState(pos, first, Block.NOTIFY_ALL);
            return;
        }
        Block other = horizontal ? ModBlockMap.toSlab(partner) : ModBlockMap.toVerticalSlab(partner);
        BlockState second = ComponentGeometry.normalizeDoubleState(other.getDefaultState(), side.getOpposite());
        BlockState outer = horizontal ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.X);
        BlockState summary = SlabeeUtils.getAbstractState(first, second, outer);
        world.setBlockState(pos, summary, Block.FORCE_STATE);
        ((AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos)).replaceSlabStates(world, first, second, summary);
    }

    int units(BlockPos pos, Block material) {
        BlockState state = world.getBlockState(pos);
        if (state.isOf(material)) return 1;
        return ComponentLookup.resolve(world, pos, state).map(cell -> (int) cell.components().stream()
                .filter(ref -> ref.sourceBlock() == material).count()).orElse(0);
    }
}
