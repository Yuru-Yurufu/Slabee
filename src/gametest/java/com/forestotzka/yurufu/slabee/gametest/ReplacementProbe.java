package com.forestotzka.yurufu.slabee.gametest;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** 同期的な操作の間だけ、対象セルで実際に呼ばれた通知を記録する。 */
public final class ReplacementProbe implements AutoCloseable {
    private static ReplacementProbe active;
    private final World world;
    private final BlockPos pos;
    final Runnable checkState;
    public int writes, dirty, listeners, neighbors;
    public boolean rejectWrite;

    ReplacementProbe(World world, BlockPos pos, Runnable checkState) {
        this.world = world;
        this.pos = pos;
        this.checkState = checkState;
        active = this;
    }

    public static ReplacementProbe at(World world, BlockPos pos) {
        return active != null && active.world == world && active.pos.equals(pos) ? active : null;
    }

    public void observeListener() {
        listeners++;
        checkState.run();
    }

    public void observeNeighbor() {
        neighbors++;
        checkState.run();
    }

    @Override
    public void close() {
        active = null;
    }
}
