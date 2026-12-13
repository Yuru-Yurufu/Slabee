package com.forestotzka.yurufu.slabee.devclient;

import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.List;

final class B4Random extends B4Work {
    int period() { return 20; }
    List<String> counters() {
        return List.of("grassCalls", "copperCalls", "leafCalls", "spread", "oxidized", "decayed", "callbackNanos");
    }

    void launch() {
        Random rng = Random.create(B4Perf.SEED + count("waves"));
        for (int i = 0; i < LANES; i++) {
            BlockPos p = lanes[i];
            Block material = switch (i % 3) {
                case 0 -> Blocks.GRASS_BLOCK;
                case 1 -> Blocks.CUT_COPPER;
                default -> Blocks.OAK_LEAVES;
            };
            place(p, material, Blocks.STONE, Direction.UP);
            if (material == Blocks.GRASS_BLOCK) {
                for (BlockPos q : BlockPos.iterate(p.add(-1, 0, -1), p.add(1, 0, 1)))
                    if (!q.equals(p)) place(q.toImmutable(), Blocks.DIRT, Blocks.STONE, Direction.UP);
            }
            String counter = i % 3 == 0 ? "grassCalls" : i % 3 == 1 ? "copperCalls" : "leafCalls";
            // Fixed input budget. Re-read after each callback, including a same-container replacement.
            for (int attempt = 0; attempt < 16 && units(p, material) == 1; attempt++) {
                var state = world.getBlockState(p);
                if (!state.hasRandomTicks()) break;
                long start = System.nanoTime();
                state.randomTick(world, p, rng);
                add("callbackNanos", System.nanoTime() - start);
                add(counter, 1);
            }
            if (i % 3 == 0) {
                for (BlockPos q : BlockPos.iterate(p.add(-1, 0, -1), p.add(1, 0, 1)))
                    if (!q.equals(p) && units(q, Blocks.GRASS_BLOCK) == 1) add("spread", 1);
            } else if (i % 3 == 1) {
                add("oxidized", units(p, Blocks.EXPOSED_CUT_COPPER));
            } else {
                boolean removed = fixture == DOUBLE ? units(p, Blocks.STONE) == 1 && units(p, material) == 0
                        : world.getBlockState(p).isAir();
                if (removed) add("decayed", 1);
            }
            if (fixture == DOUBLE) check(units(p, Blocks.STONE) == 1);
        }
    }
}
