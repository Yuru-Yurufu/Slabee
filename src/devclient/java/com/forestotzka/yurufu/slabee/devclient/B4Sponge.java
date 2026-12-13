package com.forestotzka.yurufu.slabee.devclient;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.List;

public final class B4Sponge extends B4Work {
    private static final ThreadLocal<B4Sponge> SEARCH = new ThreadLocal<>();
    private BlockPos origin;
    private final LongOpenHashSet reachable = new LongOpenHashSet(), drained = new LongOpenHashSet();

    int period() { return 20; }
    List<String> counters() {
        return List.of("visited", "waterHits", "overlap", "drainCalls", "repeatDrains", "removed", "wet", "absorbNanos");
    }

    // The probe wraps the actual breadth-first traversal used by both vanilla and Slabee.
    public static void visit(BlockPos pos, boolean accepted) {
        B4Sponge s = SEARCH.get();
        if (s == null) return;
        s.add("visited", 1);
        if (accepted && !pos.equals(s.origin)) {
            s.add("waterHits", 1);
            if (!s.reachable.add(pos.asLong())) s.add("overlap", 1);
        }
    }

    public static void drain(BlockPos pos, boolean vanilla) {
        B4Sponge s = SEARCH.get();
        if (s == null || vanilla != (s.fixture == VANILLA)) return;
        s.add("drainCalls", 1);
        if (!s.drained.add(pos.asLong())) s.add("repeatDrains", 1);
    }

    void launch() {
        for (BlockPos p : lanes) {
            place(p, Blocks.SPONGE, Blocks.SPONGE, Direction.UP);
            // Fill without neighbor notifications. Start every search with the same eight sources.
            for (BlockPos q : BlockPos.iterate(p.add(-1, 0, -1), p.add(1, 0, 1)))
                if (!q.equals(p)) world.setBlockState(q, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
            origin = p;
            reachable.clear();
            drained.clear();
            SEARCH.set(this);
            try {
                long start = System.nanoTime();
                world.updateNeighbor(p, Blocks.WATER, p.east());
                add("absorbNanos", System.nanoTime() - start);
            } finally {
                SEARCH.remove();
            }
            for (BlockPos q : BlockPos.iterate(p.add(-1, 0, -1), p.add(1, 0, 1)))
                if (!q.equals(p) && world.getFluidState(q).isEmpty()) add("removed", 1);
            add("wet", units(p, Blocks.WET_SPONGE));
            check(reachable.size() == 8 && drained.equals(reachable));
        }
    }
}
