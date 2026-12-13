package com.forestotzka.yurufu.slabee.devclient;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.List;

public final class B4Burst extends B4Work {
    private static B4Burst active;
    private final LongOpenHashSet edges = new LongOpenHashSet();

    int period() { return 120; } // Natural dry-coral deadline is 60–99 ticks.
    List<String> counters() {
        return List.of("blockTicks", "fluidTicks", "neighbors", "repeatNeighbors", "queueMax",
                "melted", "flowed", "deadCoral");
    }

    void prepare() {
        for (BlockPos p : lanes) {
            // A two-cell trough beside each dry coral. Glowstone supplies stable block light.
            for (BlockPos q : BlockPos.iterate(p.add(-1, -1, -1), p.add(2, 0, 1))) {
                if (!q.equals(p) && !q.equals(p.east())) set(q, Blocks.GLOWSTONE);
            }
        }
    }

    void launch() {
        active = this;
        edges.clear();
        for (BlockPos p : lanes) {
            place(p.west(2), Blocks.TUBE_CORAL_BLOCK, Blocks.STONE, Direction.UP);
            BlockPos pulse = p.west(2).up();
            set(pulse, Blocks.STONE);
            set(pulse, Blocks.AIR);
            place(p, Blocks.ICE, Blocks.STONE, Direction.UP);
            var ice = world.getBlockState(p);
            if (ice.hasRandomTicks()) ice.randomTick(world, p, world.random);
            if (!world.getFluidState(p).isEmpty() && units(p, Blocks.ICE) == 0) add("melted", 1);
        }
    }

    private boolean contains(BlockPos p) {
        BlockPos first = lanes[0];
        int x = p.getX() - first.getX(), z = p.getZ() - first.getZ();
        return x >= -2 && x <= 44 && z >= -2 && z <= 44 && Math.abs(p.getY() - first.getY()) <= 2;
    }

    public static void tick(ServerWorld w, BlockPos p, boolean fluid) {
        if (active != null && active.world == w && active.contains(p))
            active.add(fluid ? "fluidTicks" : "blockTicks", 1);
    }

    public static void scheduled(Object scheduler, BlockPos p) {
        B4Burst b = active;
        if (b == null || !b.contains(p)) return;
        var blocks = b.world.getBlockTickScheduler();
        var fluids = b.world.getFluidTickScheduler();
        if (scheduler == blocks || scheduler == fluids)
            b.maximum("queueMax", blocks.getTickCount() + fluids.getTickCount());
    }

    public static void neighbor(ServerWorld w, BlockPos p, BlockPos from) {
        B4Burst b = active;
        if (b == null || b.world != w || !b.contains(p)) return;
        b.add("neighbors", 1);
        // Each directed face at each target, within the current tick.
        Direction side = Direction.fromVector(from.getX() - p.getX(), from.getY() - p.getY(), from.getZ() - p.getZ());
        if (side != null && !b.edges.add(p.asLong() * 6 + side.ordinal())) b.add("repeatNeighbors", 1);
    }

    void observe(int age) {
        edges.clear();
        if (age != period()) return;
        for (BlockPos p : lanes) {
            add("deadCoral", units(p.west(2), Blocks.DEAD_TUBE_CORAL_BLOCK));
            if (!world.getFluidState(p.east()).isEmpty()) add("flowed", 1);
            if (fixture == DOUBLE) check(units(p, Blocks.STONE) == 1 && units(p.west(2), Blocks.STONE) == 1);
        }
        active = null;
        for (BlockPos p : lanes) {
            set(p, Blocks.AIR);
            set(p.east(), Blocks.AIR);
        }
    }
}
