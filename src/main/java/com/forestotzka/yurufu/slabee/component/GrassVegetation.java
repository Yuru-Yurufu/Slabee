package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.*;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;
import net.minecraft.world.gen.feature.*;

import java.util.HashSet;
import java.util.Set;

/** 草の上の植物は1セルを占めるため、同じ場所に二重に生成しない。 */
public interface GrassVegetation extends Fertilizable {
    static boolean grass(ComponentRef half) {
        return half.sourceBlock() == Blocks.GRASS_BLOCK && SoilSurface.exposed(half);
    }

    static boolean onGrass(BlockView world, BlockPos pos, BlockState floor) {
        return floor.isOf(Blocks.GRASS_BLOCK) || ComponentLookup.resolve(world, pos, floor)
                .map(cell -> cell.components().stream().anyMatch(GrassVegetation::grass)).orElse(false);
    }

    @Override
    default boolean isFertilizable(WorldView world, BlockPos pos, BlockState state) {
        return onGrass(world, pos, state) && world.getBlockState(pos.up()).isAir();
    }

    @Override
    default boolean canGrow(World world, Random random, BlockPos pos, BlockState state) {
        return true;
    }

    @Override
    default FertilizableType getFertilizableType() {
        return FertilizableType.NEIGHBOR_SPREADER;
    }

    @Override
    default void grow(ServerWorld world, Random random, BlockPos pos, BlockState state) {
        var grass = world.getRegistryManager().get(RegistryKeys.PLACED_FEATURE).getEntry(VegetationPlacedFeatures.GRASS_BONEMEAL);
        Set<BlockPos> grown = new HashSet<>();
        // バニラと同じ128回の散歩とバイオームの花抽選を使う。
        attempts: for (int i = 0; i < 128; i++) {
            BlockPos target = pos.up();
            for (int step = 0; step < i / 16; step++) {
                target = target.add(random.nextInt(3) - 1, (random.nextInt(3) - 1) * random.nextInt(3) / 2, random.nextInt(3) - 1);
                if (!world.isChunkLoaded(target) || !onGrass(world, target.down(), world.getBlockState(target.down()))
                        || world.getBlockState(target).isFullCube(world, target)) continue attempts;
            }
            if (grown.contains(target) || !SoilSurface.neighborsLoaded(world, target)) continue;
            BlockState plant = world.getBlockState(target);
            if (plant.isOf(Blocks.SHORT_GRASS) && random.nextInt(10) == 0) {
                ((Fertilizable)plant.getBlock()).grow(world, random, target, plant);
                grown.add(target);
            } else if (plant.isAir()) {
                RegistryEntry<PlacedFeature> feature;
                if (random.nextInt(8) == 0) {
                    var flowers = world.getBiome(target).value().getGenerationSettings().getFlowerFeatures();
                    if (flowers.isEmpty()) continue;
                    feature = ((RandomPatchFeatureConfig)flowers.getFirst().config()).feature();
                } else {
                    if (grass.isEmpty()) continue;
                    feature = grass.get();
                }
                if (feature.value().generateUnregistered(world, world.getChunkManager().getChunkGenerator(), random, target)) grown.add(target);
            }
        }
    }
}
