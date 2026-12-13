package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import net.minecraft.world.WorldView;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Keep the clicked half for the duration of vanilla's fertilization call (including nested calls). */
public final class SoilVegetation {
    private static final ThreadLocal<ComponentRef> HIT = new ThreadLocal<>();
    private SoilVegetation() {}

    public static boolean withHit(ComponentRef half, BooleanSupplier action) {
        var previous = HIT.get();
        HIT.set(half);
        try {
            return action.getAsBoolean();
        } finally {
            if (previous == null) HIT.remove();
            else HIT.set(previous);
        }
    }

    static List<ComponentRef> targets(WorldView world, BlockPos pos, BlockState state) {
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return List.of();
        var hit = HIT.get();
        if (hit != null && hit.pos().equals(pos)) return cell.get().components().contains(hit) && ready(world, hit) ? List.of(hit) : List.of();
        return cell.get().components().stream().filter(ref -> ready(world, ref)).toList();
    }

    public static boolean soil(Block b) {
        return nylium(b) || b == Blocks.MOSS_BLOCK || b == Blocks.ROOTED_DIRT || b == Blocks.NETHERRACK;
    }

    public static boolean nylium(Block b) { return b == Blocks.CRIMSON_NYLIUM || b == Blocks.WARPED_NYLIUM; }

    private static boolean ready(WorldView world, ComponentRef half) {
        Block source = half.sourceBlock();
        var pos = half.pos();
        if (source == Blocks.GRASS_BLOCK) return SoilSurface.exposed(half) && world.isAir(pos.up());
        if (!soil(source)) return false;
        boolean exposed = source == Blocks.ROOTED_DIRT ? half.reachesCellFace(Direction.DOWN) : SoilSurface.exposed(half);
        return exposed && ((Fertilizable)source).isFertilizable(world, pos, source.getDefaultState());
    }

    public static boolean exposed(BlockView world, BlockPos pos, BlockState state, Predicate<Block> material) {
        return ComponentLookup.resolve(world, pos, state).stream().flatMap(cell -> cell.components().stream())
                .anyMatch(ref -> SoilSurface.exposed(ref) && material.test(ref.sourceBlock()));
    }

    public static ComponentRef selectedAt(BlockPos pos) {
        var ref = HIT.get();
        return ref != null && ref.pos().equals(pos) ? ref : null;
    }

    public static boolean vineSoil(Block b) { return b == Blocks.NETHERRACK || b == Blocks.WARPED_NYLIUM || b == Blocks.WARPED_WART_BLOCK; }
    public static boolean patchPlant(BlockState plant) {
        return plant.isOf(Blocks.SHORT_GRASS) || plant.isOf(Blocks.TALL_GRASS) || plant.isOf(Blocks.AZALEA)
                || plant.isOf(Blocks.FLOWERING_AZALEA) || plant.isOf(Blocks.CRIMSON_ROOTS) || plant.isOf(Blocks.WARPED_ROOTS)
                || plant.isOf(Blocks.NETHER_SPROUTS) || plant.isOf(Blocks.CRIMSON_FUNGUS) || plant.isOf(Blocks.WARPED_FUNGUS);
    }
}
