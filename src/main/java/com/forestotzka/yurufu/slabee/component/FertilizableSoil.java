package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.WorldView;

public interface FertilizableSoil extends GrassVegetation {
    @Override
    default boolean isFertilizable(WorldView world, BlockPos pos, BlockState state) {
        return !SoilVegetation.targets(world, pos, state).isEmpty();
    }

    @Override
    default void grow(ServerWorld world, Random random, BlockPos pos, BlockState state) {
        var eligible = SoilVegetation.targets(world, pos, state);
        if (eligible.isEmpty()) return;
        var ref = SpreadingSoil.select(world, pos, eligible);
        var material = ref.sourceBlock();
        if (material == Blocks.GRASS_BLOCK) GrassVegetation.super.grow(world, random, pos, state);
        else SoilVegetation.withHit(ref, () -> {
            ((Fertilizable)material).grow(world, random, pos, material.getDefaultState());
            return true;
        });
    }
}
