package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;

public final class SpreadingSoil {
    private SpreadingSoil() {}

    /** 生存は両側を判定し、伝播の抽選はセル全体でバニラと同じ4回にする。 */
    public static void tick(ServerWorld world, BlockPos pos, Random random) {
        var cell = ComponentLookup.resolve(world, pos);
        if (cell.isEmpty()) return;
        List<ComponentReplacement> dead = new ArrayList<>(2);
        List<Block> sources = new ArrayList<>(2);
        for (var ref : cell.get().components()) {
            Block source = ref.sourceBlock();
            if (SoilVegetation.nylium(source)) {
                if (!SoilSurface.exposed(ref) || !SoilSurface.lightPasses(world, pos, ref.state(), source.getDefaultState())) {
                    dead.add(new ComponentReplacement(ref, Blocks.NETHERRACK));
                }
                continue;
            }
            if (source != Blocks.GRASS_BLOCK && source != Blocks.MYCELIUM) continue;
            if (SoilSurface.exposed(ref) && SoilSurface.survives(world, pos, ref.state(), source.getDefaultState())) {
                if (!sources.contains(source)) sources.add(source);
            } else {
                dead.add(new ComponentReplacement(ref, Blocks.DIRT));
            }
        }
        if (!dead.isEmpty()) ComponentMutations.replaceComponents(world, pos, dead, MutationCause.natural());
        if (sources.isEmpty() || world.getLightLevel(pos.up()) < 9) return;
        Block source = select(world, pos, sources);
        for (int i = 0; i < 4; i++) {
            BlockPos target = pos.add(random.nextInt(3) - 1, random.nextInt(5) - 3, random.nextInt(3) - 1);
            if (!world.isChunkLoaded(target)) continue;
            BlockState state = world.getBlockState(target);
            if (state.isOf(Blocks.DIRT)) {
                if (SoilSurface.neighborsLoaded(world, target) && !world.getFluidState(target.up()).isIn(FluidTags.WATER)
                        && SoilSurface.survives(world, target, state, source.getDefaultState())) {
                    world.setBlockState(target, source.getDefaultState().with(Properties.SNOWY, world.getBlockState(target.up()).isOf(Blocks.SNOW)));
                }
            } else {
                spreadToHalf(world, target, state, source);
            }
        }
    }

    // 両側が候補でも、バニラの次の座標抽選に使う乱数を進めない。
    public static <T> T select(ServerWorld world, BlockPos pos, List<T> candidates) {
        if (candidates.size() == 1) return candidates.getFirst();
        var random = Random.create(world.getSeed() ^ world.getTime()).nextSplitter().split(pos);
        return candidates.get(random.nextInt(candidates.size()));
    }

    public static void spreadToHalf(ServerWorld world, BlockPos pos, BlockState state, Block source) {
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty() || world.getFluidState(pos.up()).isIn(FluidTags.WATER)) return;
        var targets = cell.get().components().stream().filter(ref -> ref.sourceBlock() == Blocks.DIRT && SoilSurface.exposed(ref)
                && SoilSurface.survives(world, pos, ref.state(), source.getDefaultState())).toList();
        if (!targets.isEmpty() && SoilSurface.neighborsLoaded(world, pos)) {
            var ref = select(world, pos, targets);
            ComponentMutations.replaceComponent(world, ref, source, MutationCause.natural());
        }
    }
}
