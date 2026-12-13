package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.LeafSlabBlock;
import com.forestotzka.yurufu.slabee.block.LeafVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldAccess;

import java.util.ArrayDeque;
import java.util.HashSet;

public final class LeafDistance {
    private LeafDistance() {}

    public static boolean isHalf(BlockState state) {
        return state.getBlock() instanceof LeafSlabBlock || state.getBlock() instanceof LeafVerticalSlabBlock;
    }

    public static boolean canDecay(BlockState state) {
        return isHalf(state) && !state.get(Properties.PERSISTENT) && state.get(Properties.DISTANCE_1_7) == 7;
    }

    public static void register() {
        // パレットに葉ハーフがあるセクションだけを読み、保存距離を再確認する。
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> chunk.forEachBlockMatchingPredicate(
                LeafDistance::isHalf, (pos, state) -> world.scheduleBlockTick(pos.toImmutable(), state.getBlock(), 1)));
    }

    public static void scheduleDouble(WorldAccess world, BlockPos pos) {
        // 容器の道・泡・サンゴの予約と別のキー。チャンクと一緒に保存される。
        world.scheduleBlockTick(pos, ModBlocks.OAK_LEAF_SLAB, 1);
    }

    /** 読込中に見えなかった土台を、隣の葉だけに知らせる。未ロードのチャンクは開かない。 */
    public static void wakeNeighbors(ServerWorld world, BlockPos pos, BlockState positive, BlockState negative) {
        if (!isHalf(positive) && !isHalf(negative) && !log(positive) && !log(negative)) return;
        for (var dir : DIRECTIONS) {
            var at = pos.offset(dir);
            if (!world.isChunkLoaded(at)) continue;
            var state = world.getBlockState(at);
            if (isHalf(state) || state.getBlock() instanceof LeavesBlock) world.scheduleBlockTick(at, state.getBlock(), 1);
            else if (SlabeeUtils.isDoubleSlab(state) && world.getBlockEntity(at) instanceof AbstractDoubleSlabBlockEntity slabs
                    && (isHalf(slabs.getPositiveSlabState()) || isHalf(slabs.getNegativeSlabState()))) scheduleDouble(world, at);
        }
    }

    // 8等分した領域 (x,y,z) はビット x + 2*y + 4*z。向かい合う面の同じ位置だけをつなぐ。
    private static final int FULL = 255;
    private static final Direction[] DIRECTIONS = Direction.values();

    private static int mask(Direction side) {
        return switch (side) {
            case WEST -> 0x55;
            case EAST -> 0xaa;
            case DOWN -> 0x33;
            case UP -> 0xcc;
            case NORTH -> 0x0f;
            case SOUTH -> 0xf0;
        };
    }

    private static int across(int leaves, Direction dir) {
        int stride = switch (dir.getAxis()) {
            case X -> 1;
            case Y -> 2;
            case Z -> 4;
        };
        int face = leaves & mask(dir);
        return dir.getDirection() == Direction.AxisDirection.POSITIVE ? face >> stride : face << stride;
    }

    private record Cell(int leaves, int logs, int distance) {}
    private static final Cell EMPTY = new Cell(0, 0, 7);
    private static final Cell UNKNOWN = new Cell(0, 0, -1);

    private static boolean partialBlock(BlockState state) {
        return state.getBlock() instanceof SlabBlock || state.getBlock() instanceof VerticalSlabBlock || SlabeeUtils.isDoubleSlab(state);
    }

    private static boolean log(BlockState state) {
        if (state.isIn(BlockTags.LOGS)) return true;
        Block original = ModBlockMap.toOriginal(state.getBlock());
        return original != null && original.getDefaultState().isIn(BlockTags.LOGS);
    }

    private static Cell read(BlockView world, BlockPos pos, BlockState state) {
        if (!partialBlock(state)) {
            int d = LeavesBlock.getOptionalDistanceFromLog(state).orElse(-1);
            if (d < 0) return EMPTY;
            return d == 0 ? new Cell(0, FULL, 7) : new Cell(FULL, 0, d);
        }
        var container = ComponentLookup.resolve(world, pos, state).orElse(null);
        if (container == null) {
            if (SlabeeUtils.isDoubleSlab(state)) return UNKNOWN;
            if (log(state)) return new Cell(0, FULL, 7);
            return isHalf(state) ? new Cell(FULL, 0, state.get(Properties.DISTANCE_1_7)) : EMPTY;
        }
        int leaves = 0;
        int logs = 0;
        int distance = 7;
        for (var half : container.components()) {
            if (log(half.state())) logs |= mask(half.side());
            else if (half.state().contains(Properties.DISTANCE_1_7)) {
                leaves |= mask(half.side());
                distance = Math.min(distance, half.state().get(Properties.DISTANCE_1_7));
            }
        }
        return new Cell(leaves, logs, distance);
    }

    private static Cell read(ServerWorld world, BlockPos pos) {
        return world.isChunkLoaded(pos) ? read(world, pos, world.getBlockState(pos)) : UNKNOWN;
    }

    /** 通常の葉から見た隣のセル。負値ならバニラの計算をそのまま使う。 */
    public static int neighborOfVanilla(WorldAccess world, BlockPos at, BlockState state, Direction towardLeaf, int previous) {
        if (!partialBlock(state)) return -1;
        if (!SlabeeUtils.isDoubleSlab(state) && !isHalf(state) && !log(state)) return -1;
        Cell cell = read(world, at, state);
        if (cell == UNKNOWN) return previous - 1;
        int face = mask(towardLeaf);
        if ((cell.logs & face) != 0) return 0;
        return (cell.leaves & face) != 0 ? cell.distance : 7;
    }

    private static int adjacentDistance(ServerWorld world, BlockPos pos, Cell here) {
        // 同じセルの葉2枚は一組。自分たちの古い距離は使わない。
        if (here.logs != 0) return 1;
        int shortest = 7;
        boolean unknown = false;
        for (var dir : DIRECTIONS) {
            int face = across(here.leaves, dir);
            if (face == 0) continue;
            Cell neighbor = read(world, pos.offset(dir));
            if (neighbor == UNKNOWN) unknown = true;
            if ((neighbor.logs & face) != 0) return 1;
            if ((neighbor.leaves & face) != 0) shortest = Math.min(shortest, neighbor.distance + 1);
        }
        return unknown ? -1 : shortest;
    }

    public static void update(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        Cell cell = read(world, pos, state);
        if (cell.leaves == 0) return;
        int distance = adjacentDistance(world, pos, cell);
        if (distance < 0) {
            world.scheduleBlockTick(pos, isHalf(state) ? state.getBlock() : ModBlocks.OAK_LEAF_SLAB, 10);
            return;
        }
        if (isHalf(state)) {
            if (state.get(Properties.DISTANCE_1_7) != distance) {
                world.setBlockState(pos, state.with(Properties.DISTANCE_1_7, distance), Block.NOTIFY_ALL);
            }
        } else if (world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity be && !be.hasPendingRead()) {
            be.updateLeafDistance(world, distance);
        }
    }

    public static BlockState withDistance(BlockState half, int distance) {
        return isHalf(half) ? half.with(Properties.DISTANCE_1_7, distance) : half;
    }

    // 消滅直前だけ、距離6まで実際につながった葉をたどる。読込中のセルや伝播待ちの幹があれば保留する。
    private record Step(BlockPos pos, int leaves, int distance) {}
    private static boolean mayBeSupported(ServerWorld world, BlockPos pos, Cell start) {
        if (start.logs != 0) return true;
        var queue = new ArrayDeque<Step>();
        var visited = new HashSet<BlockPos>();
        queue.add(new Step(pos, start.leaves, 0));
        visited.add(pos);
        while (!queue.isEmpty()) {
            var step = queue.removeFirst();
            for (var dir : DIRECTIONS) {
                int face = across(step.leaves, dir);
                if (face == 0) continue;
                var at = step.pos.offset(dir);
                if (visited.contains(at)) continue;
                var neighbor = read(world, at);
                if (neighbor == UNKNOWN || (neighbor.logs & face) != 0) return true;
                if ((neighbor.leaves & face) == 0 || step.distance + 1 >= 6) continue;
                if (neighbor.logs != 0) return true;
                visited.add(at);
                queue.addLast(new Step(at, neighbor.leaves, step.distance + 1));
            }
        }
        return false;
    }

    public static void decay(ServerWorld world, BlockPos pos) {
        var state = world.getBlockState(pos);
        var container = ComponentLookup.resolve(world, pos, state).orElse(null);
        if (container == null) {
            // コマンドで作れる type=double / is_double=true は BE を持たない1セル。
            if (canDecay(state) && !mayBeSupported(world, pos, read(world, pos, state)) && world.removeBlock(pos, false)) {
                Block.dropStacks(state, world, pos);
            }
            return;
        }
        var candidates = container.components().stream().filter(ref -> canDecay(ref.state())).toList();
        if (candidates.isEmpty()) return;
        Cell cell = read(world, pos);
        if (mayBeSupported(world, pos, cell)) {
            update(world, pos);
            return;
        }
        if (candidates.size() == 2) ComponentMutations.removeAll(world, pos, MutationCause.leafDecay());
        else ComponentMutations.removeComponent(world, candidates.getFirst(), MutationCause.leafDecay());
    }
}
