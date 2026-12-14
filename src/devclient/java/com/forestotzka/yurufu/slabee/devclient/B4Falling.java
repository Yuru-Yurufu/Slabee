package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

import java.util.List;

final class B4Falling extends B4Work {
    private final IntOpenHashSet seen = new IntOpenHashSet();
    private Box shaft;
    private int lastFlight;

    int period() { return 40; }
    List<String> counters() {
        return List.of("released", "carriers", "peakCarriers", "landingTicks", "landed", "drops", "lost", "duplicated");
    }

    void prepare() {
        for (BlockPos p : lanes) set(p.down(), Blocks.STONE);
    }

    void launch() {
        seen.clear();
        lastFlight = 0;
        shaft = new Box(lanes[0].add(-2, -1, -2)).union(new Box(lanes[LANES - 1].add(3, 10, 3)));
        for (int i = 0; i < LANES; i++) {
            BlockPos p = lanes[i];
            set(p, Blocks.AIR);
            set(p.up(7), Blocks.STONE);
            place(p.up(8), material(i), material(i + 1), Direction.EAST);
            int loaded = units(p.up(8), Blocks.SAND) + units(p.up(8), Blocks.RED_SAND);
            add("released", loaded);
            check(loaded == (fixture == DOUBLE ? 2 : 1));
        }
        for (BlockPos p : lanes) set(p.up(7), Blocks.AIR);
    }

    private static Block material(int i) { return i % 2 == 0 ? Blocks.SAND : Blocks.RED_SAND; }

    void observe(int age) {
        var flying = world.getEntitiesByClass(FallingBlockEntity.class, shaft, e -> true);
        maximum("peakCarriers", flying.size());
        for (var e : flying) if (seen.add(e.getId())) add("carriers", 1);
        if (!flying.isEmpty()) lastFlight = age;
        if (age != period()) return;
        add("landingTicks", lastFlight + 1);
        check(flying.isEmpty() && lastFlight > 0 && lastFlight < period());
        var items = world.getEntitiesByClass(ItemEntity.class, shaft, e -> true);
        for (var item : items) add("drops", item.getStack().getCount());
        for (int i = 0; i < LANES; i++) {
            BlockPos p = lanes[i];
            // Partition the complete landing area into disjoint 6x6 lane footprints.
            BlockPos min = p.add(-2, 0, -2), max = p.add(3, 10, 3);
            Box column = new Box(min).union(new Box(max));
            for (Block material : List.of(Blocks.SAND, Blocks.RED_SAND)) {
                int expected = fixture == DOUBLE || material == material(i) ? 1 : 0;
                int landed = units(p, material);
                add("landed", landed);
                check(landed == expected);
                int accounted = landed;
                for (BlockPos q : BlockPos.iterate(min, max)) {
                    if (!q.equals(p) && !world.isAir(q)) accounted += units(q, material);
                }
                for (var e : flying) {
                    if (column.contains(e.getPos()) && ModBlockMap.toOriginal(e.getBlockState().getBlock()) == material)
                        accounted++;
                }
                for (var item : items) {
                    var stack = item.getStack();
                    if (column.contains(item.getPos()) && ModBlockMap.toOriginal(Block.getBlockFromItem(stack.getItem())) == material)
                        accounted += stack.getCount();
                }
                add("lost", Math.max(0, expected - accounted));
                add("duplicated", Math.max(0, accounted - expected));
            }
        }
    }
}
