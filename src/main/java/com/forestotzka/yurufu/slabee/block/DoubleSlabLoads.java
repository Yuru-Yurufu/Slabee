package com.forestotzka.yurufu.slabee.block;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.server.world.ChunkLevelType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 座標だけを預かり、処理時にロード済みチャンクの現在の BE を引く。 */
public final class DoubleSlabLoads {
    private static final Map<ServerWorld, DoubleSlabLoads> worlds = new HashMap<>();
    private Map<Long, Set<BlockPos>> ready = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Set<BlockPos>> waiting = new LinkedHashMap<>();
    private final Set<Long> awaitingFull = new LinkedHashSet<>();
    private static final int CHUNKS_PER_POLL = 16;

    private DoubleSlabLoads() {}

    public static void register() {
        ServerWorldEvents.LOAD.register((server, world) -> worlds.put(world, new DoubleSlabLoads()));
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof AbstractDoubleSlabBlockEntity slabs) {
                slabs.setInstalled(true);
                enqueue(world, slabs);
            }
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof AbstractDoubleSlabBlockEntity slabs) {
                slabs.setInstalled(false);
                var work = worlds.get(world);
                if (work != null) work.removeWaiting(slabs.getPos());
            }
        });
        ServerChunkEvents.CHUNK_LEVEL_TYPE_CHANGE.register((world, chunk, previous, next) -> {
            var work = worlds.get(world);
            if (work == null) return;
            long key = chunk.getPos().toLong();
            if (next == ChunkLevelType.INACCESSIBLE) {
                work.forget(key);
            } else if (previous == ChunkLevelType.INACCESSIBLE && next == ChunkLevelType.FULL) {
                // FULL への復帰は BE の再設置を伴わないことがある。
                for (var entity : chunk.getBlockEntities().values()) {
                    if (entity instanceof AbstractDoubleSlabBlockEntity slabs) {
                        work.add(slabs.getPos());
                        work.awaitingFull.add(key);
                    }
                }
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
            var work = worlds.get(world);
            if (work != null) work.forget(chunk.getPos().toLong());
        });
        ServerWorldEvents.UNLOAD.register((server, world) -> worlds.remove(world));
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            var work = worlds.get(world);
            if (work != null) work.tick(world);
        });
    }

    static void enqueue(ServerWorld world, AbstractDoubleSlabBlockEntity entity) {
        BlockPos pos = entity.getPos();
        world.getServer().execute(() -> {
            var work = worlds.get(world);
            if (work != null) work.add(pos);
        });
    }

    private void removeWaiting(BlockPos pos) {
        long key = ChunkPos.toLong(pos);
        var positions = waiting.get(key);
        if (positions != null && positions.remove(pos) && positions.isEmpty()) {
            waiting.remove(key);
            if (!ready.containsKey(key)) awaitingFull.remove(key);
        }
    }

    private void add(BlockPos pos) {
        ready.computeIfAbsent(ChunkPos.toLong(pos), unused -> new LinkedHashSet<>()).add(pos);
        removeWaiting(pos);
    }

    private void forget(long key) {
        ready.remove(key);
        waiting.remove(key);
        awaitingFull.remove(key);
    }

    private void tick(ServerWorld world) {
        var manager = world.getChunkManager();
        // 待機中はチャンク単位で順番に確認し、昇格するまで各セルには触れない。
        int checks = Math.min(CHUNKS_PER_POLL, waiting.size());
        for (int i = 0; i < checks; i++) {
            var entry = waiting.pollFirstEntry();
            long key = entry.getKey();
            boolean available = awaitingFull.contains(key)
                    ? manager.getWorldChunk(ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key)) != null
                    : manager.isTickingFutureReady(key);
            if (available) {
                awaitingFull.remove(key);
                ready.computeIfAbsent(key, unused -> new LinkedHashSet<>()).addAll(entry.getValue());
            } else {
                waiting.put(key, entry.getValue());
            }
        }

        if (ready.isEmpty()) return;
        var batch = ready;
        ready = new LinkedHashMap<>();
        batch.forEach((key, positions) -> {
            var chunk = manager.getWorldChunk(ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key));
            if (chunk == null) {
                // アンロード後の保存で展開された BE は待ちリストに戻さない。
                if (awaitingFull.contains(key)) waiting.computeIfAbsent(key, unused -> new LinkedHashSet<>()).addAll(positions);
                return;
            }
            awaitingFull.remove(key);
            boolean ticking = manager.isTickingFutureReady(key);
            for (BlockPos pos : positions) {
                if (chunk.getBlockEntities().get(pos) instanceof AbstractDoubleSlabBlockEntity slabs
                        && !slabs.finishLoading(world, ticking)) {
                    waiting.computeIfAbsent(key, unused -> new LinkedHashSet<>()).add(pos);
                }
            }
        });
    }
}
