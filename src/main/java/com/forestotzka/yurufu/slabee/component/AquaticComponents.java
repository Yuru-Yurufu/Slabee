package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.*;
import net.minecraft.block.*;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldEvents;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 設置・置換・隣更新でのみ起動するスポンジとサンゴの処理。 */
public final class AquaticComponents {
    private AquaticComponents() {}

    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Map<Block, Block> DEAD = Map.of(
            Blocks.TUBE_CORAL_BLOCK, Blocks.DEAD_TUBE_CORAL_BLOCK,
            Blocks.BRAIN_CORAL_BLOCK, Blocks.DEAD_BRAIN_CORAL_BLOCK,
            Blocks.BUBBLE_CORAL_BLOCK, Blocks.DEAD_BUBBLE_CORAL_BLOCK,
            Blocks.FIRE_CORAL_BLOCK, Blocks.DEAD_FIRE_CORAL_BLOCK,
            Blocks.HORN_CORAL_BLOCK, Blocks.DEAD_HORN_CORAL_BLOCK);

    public static boolean reactive(Block block) {
        return block instanceof AquaticSlabBlock || block instanceof AquaticVerticalSlabBlock;
    }

    public static void placed(ServerWorld world, BlockPos pos, boolean positive, boolean negative) {
        update(world, pos, positive, negative);
    }

    public static void neighborChanged(ServerWorld world, BlockPos pos) {
        update(world, pos, false, false);
    }

    private record Cell(ServerWorld world, BlockPos pos) {}
    private static final ThreadLocal<Set<Cell>> ACTIVE = ThreadLocal.withInitial(HashSet::new);

    /** 単体化・欠損修復で残るハーフは、新しく置いた素材として扱わない。 */
    public static boolean installRemaining(ServerWorld world, BlockPos pos, BlockState single) {
        if (!reactive(single.getBlock())) return world.setBlockState(pos, single, Block.NOTIFY_ALL);
        var key = new Cell(world, pos);
        var active = ACTIVE.get();
        boolean added = active.add(key);
        try {
            return world.setBlockState(pos, single, Block.NOTIFY_ALL);
        } finally {
            if (added) active.remove(key);
            if (active.isEmpty()) ACTIVE.remove();
        }
    }

    private static void update(ServerWorld world, BlockPos pos, boolean positive, boolean negative) {
        Cell key = new Cell(world, pos.toImmutable());
        var active = ACTIVE.get();
        if (!active.add(key)) return;
        try {
            var cell = ComponentLookup.resolve(world, pos).orElse(null);
            if (cell == null) return;
            boolean hot = world.getDimension().ultrawarm();
            boolean dried = false;
            if (hot && (positive || negative)) {
                dried = dry(world, pos, cell.components().stream().filter(ref -> switch (ref.location()) {
                    case SINGLE, POSITIVE -> positive;
                    case NEGATIVE -> negative;
                }).toList());
                if (dried) {
                    cell = ComponentLookup.resolve(world, pos).orElse(null);
                    if (cell == null) return;
                }
            }
            var absorbed = absorb(world, cell);
            if (hot && !absorbed.isEmpty() && dry(world, pos, absorbed)) dried = true;
            if (dried) {
                world.syncWorldEvent(WorldEvents.WET_SPONGE_DRIES_OUT, pos, 0);
                world.playSound(null, pos, SoundEvents.BLOCK_WET_SPONGE_DRIES, SoundCategory.BLOCKS, 1,
                        (1 + world.random.nextFloat() * 0.2F) * 0.7F);
            }
            scheduleCoral(world, cell);
        } finally {
            active.remove(key);
            if (active.isEmpty()) ACTIVE.remove();
        }
    }

    private static boolean dry(ServerWorld world, BlockPos pos, List<ComponentRef> placed) {
        var wet = placed.stream().filter(ref -> ref.sourceBlock() == Blocks.WET_SPONGE)
                .map(ref -> new ComponentReplacement(ref, Blocks.SPONGE)).toList();
        return !wet.isEmpty() && ComponentMutations.replaceComponents(world, pos, wet, MutationCause.natural()).changed();
    }

    private static List<ComponentRef> absorb(ServerWorld world, ComponentContainer cell) {
        List<ComponentReplacement> wet = new ArrayList<>(2);
        Set<BlockPos> water = new LinkedHashSet<>();
        for (var ref : cell.components()) {
            if (ref.sourceBlock() != Blocks.SPONGE || !ComponentWater.touches(world, ref)) continue;
            var found = reachable(world, ref);
            if (!found.isEmpty()) {
                water.addAll(found);
                wet.add(new ComponentReplacement(ref, Blocks.WET_SPONGE));
            }
        }
        if (wet.isEmpty() || !SoilSurface.neighborsLoaded(world, cell.pos())) return List.of();
        // 自身の水没は濡れスポンジへの置換と同じ書き込みで解消する。
        water.remove(cell.pos());
        // 両側が吸うときは、水草などの隣更新の順もスロット順に依存させない。
        List<BlockPos> drains = new ArrayList<>(water);
        if (wet.size() > 1) {
            drains.sort(Comparator.comparingInt((BlockPos at) -> cell.pos().getManhattanDistance(at)).thenComparing(BlockPos::compareTo));
        }
        var result = ComponentMutations.wetSponges(world, cell.pos(), wet, () -> drains.forEach(at -> drain(world, at)));
        if (result.changed()) {
            world.playSound(null, cell.pos(), SoundEvents.BLOCK_SPONGE_ABSORB, SoundCategory.BLOCKS, 1, 1);
        }
        return result.replaced();
    }

    private static Set<BlockPos> reachable(ServerWorld world, ComponentRef ref) {
        Set<BlockPos> result = new LinkedHashSet<>();
        BlockPos origin = ref.pos();
        if (ComponentWater.holdsWater(ref)) result.add(origin);
        // バニラの幅優先探索は起点を含め65セル、距離6まで。
        BlockPos.iterateRecursively(origin, 6, result.isEmpty() ? 65 : 64, (at, next) -> {
            for (Direction dir : DIRECTIONS) {
                if (!at.equals(origin) || ref.reachesCellFace(dir)) next.accept(at.offset(dir));
            }
        }, at -> {
            if (at.equals(origin)) return true;
            if (!SoilSurface.neighborsLoaded(world, at)) return false;
            BlockState state = world.getBlockState(at);
            return removable(state) && result.add(at.toImmutable());
        });
        return result;
    }

    private static boolean plant(BlockState state) {
        return state.isOf(Blocks.KELP) || state.isOf(Blocks.KELP_PLANT) || state.isOf(Blocks.SEAGRASS) || state.isOf(Blocks.TALL_SEAGRASS);
    }

    private static boolean removable(BlockState state) {
        return state.getFluidState().isIn(FluidTags.WATER) && (state.getBlock() instanceof FluidBlock
                || state.getBlock() instanceof Waterloggable || state.isOf(Blocks.BUBBLE_COLUMN) || plant(state));
    }

    private static void drain(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.getFluidState().isIn(FluidTags.WATER)) return;
        if (state.getBlock() instanceof FluidDrainable drainable && !drainable.tryDrainFluid(null, world, pos, state).isEmpty()) return;
        if (plant(state)) Block.dropStacks(state, world, pos, state.hasBlockEntity() ? world.getBlockEntity(pos) : null);
        else if (!(state.getBlock() instanceof FluidBlock)) return;
        world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
    }

    public static void scheduleCoral(ServerWorld world, BlockPos pos) {
        ComponentLookup.resolve(world, pos).ifPresent(cell -> scheduleCoral(world, cell));
    }

    private static void scheduleCoral(ServerWorld world, ComponentContainer cell) {
        BlockPos pos = cell.pos();
        for (var ref : cell.components()) {
            if (ref.sourceBlock() instanceof CoralBlockBlock && !ComponentWater.touches(world, ref)) {
                Block key = cell.isDouble() ? coralTickKey(cell) : ref.block();
                if (!world.getBlockTickScheduler().isQueued(pos, key)) world.scheduleBlockTick(pos, key, 60 + world.random.nextInt(40));
                return;
            }
        }
    }

    // 道・泡と同じセルに独立して予約する。死んだサンゴ自身は tick を予約しない。
    private static Block coralTickKey(ComponentContainer cell) {
        return cell.axis().isVertical() ? ModBlocks.DEAD_TUBE_CORAL_SLAB : ModBlocks.DEAD_TUBE_CORAL_VERTICAL_SLAB;
    }

    public static void coralTick(ServerWorld world, BlockPos pos) {
        if (!SoilSurface.neighborsLoaded(world, pos)) return;
        var cell = ComponentLookup.resolve(world, pos);
        if (cell.isEmpty()) return;
        List<ComponentReplacement> dead = new ArrayList<>(2);
        for (var ref : cell.get().components()) {
            Block material = ref.sourceBlock() == null ? null : DEAD.get(ref.sourceBlock());
            if (material != null && !ComponentWater.touches(world, ref)) dead.add(new ComponentReplacement(ref, material));
        }
        if (!dead.isEmpty()) ComponentMutations.replaceComponents(world, pos, dead, MutationCause.natural());
    }
}
