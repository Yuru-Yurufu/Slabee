package com.forestotzka.yurufu.slabee.gametest;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;

/** 対象セルで実際に呼ばれた通知を記録する。 */
public final class ReplacementProbe implements AutoCloseable {
    private record Cell(World world, BlockPos pos) {}
    private static final Map<Cell, ReplacementProbe> active = new HashMap<>();
    static {
        ServerWorldEvents.UNLOAD.register((server, world) -> active.keySet().removeIf(cell -> cell.world == world));
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> observeChunk(world, chunk.getPos(), true));
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> observeChunk(world, chunk.getPos(), false));
    }

    private static void observeChunk(World world, ChunkPos chunk, boolean loaded) {
        for (var probe : active.values()) {
            if (probe.cell.world == world && ChunkPos.toLong(probe.cell.pos) == chunk.toLong()) {
                if (loaded) probe.chunkLoads++;
                else probe.chunkUnloads++;
            }
        }
    }

    private final Cell cell;
    final Runnable checkState;
    public int writes, dirty, listeners, neighbors;
    public int tillSounds, flattenSounds, boneMealEffects, absorbSounds, drySounds, dryEffects, soulParticles;
    public int axeSounds, waxEvents, unwaxEvents, scrapeEvents, toolCriteria;
    int chunkLoads, chunkUnloads;
    public boolean rejectWrite;

    ReplacementProbe(World world, BlockPos pos, Runnable checkState) {
        cell = new Cell(world, pos.toImmutable());
        this.checkState = checkState;
        active.put(cell, this);
    }

    public static ReplacementProbe at(World world, BlockPos pos) {
        return active.isEmpty() ? null : active.get(new Cell(world, pos));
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
        active.remove(cell, this);
    }
}
