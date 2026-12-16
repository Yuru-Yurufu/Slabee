package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FireBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;

import java.util.List;

public final class FireComponents {
    private FireComponents() {}

    public static boolean bottomSlab(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.get(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    public static boolean taggedFace(BlockView world, BlockPos pos, BlockState state, Direction face, TagKey<Block> tag) {
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock || state.getBlock() instanceof SlabBlock
                || state.getBlock() instanceof VerticalSlabBlock)) return false;
        if (VanillaDoubleSlabs.contains(state)) return ModBlockMap.toOriginal(state.getBlock()).getDefaultState().isIn(tag);
        for (var half : Flammability.contacted(world, pos, state, face)) {
            if (half.shape() == ComponentShape.VERTICAL && !half.reachesCellFace(face)) continue;
            var material = half.sourceBlock();
            if ((material == null ? half.state() : material.getDefaultState()).isIn(tag)) return true;
        }
        return false;
    }

    public static boolean soulBase(BlockView world, BlockPos fire, BlockState floor) {
        return taggedFace(world, fire.down(), floor, Direction.UP, BlockTags.SOUL_FIRE_BASE_BLOCKS);
    }

    public static MutationResult burn(ServerWorld world, BlockPos pos, BlockState state, Direction face, int factor, Random random, int age) {
        var cause = MutationCause.combustion();
        if (!VanillaDoubleSlabs.hasHalves(state)) return MutationResult.noChange(cause, state);
        var contacted = Flammability.contacted(world, pos, state, face);
        if (contacted.isEmpty()) return MutationResult.noChange(cause, state);
        var removed = roll(contacted, factor, random);
        if (removed.size() == 1) {
            return ComponentMutations.removeComponent(world, removed.getFirst(), cause);
        } else if (removed.size() == 2) {
            return ComponentMutations.burnBoth(world, pos, removed, afterBurn(world, pos, random, age));
        }
        return MutationResult.noChange(cause, state);
    }

    // 抽選値を正・負スロットに割り当ててから、変更前の各素材と比較する。
    static List<ComponentRef> roll(List<ComponentRef> contacted, int factor, Random random) {
        int positive = random.nextInt(factor);
        int negative = contacted.size() == 2 ? random.nextInt(factor) : positive;
        return contacted.stream().filter(ref -> (ref.location() == ComponentLocation.POSITIVE ? positive : negative)
                < Flammability.rates(ref).getSpreadChance()).toList();
    }

    static BlockState afterBurn(ServerWorld world, BlockPos pos, Random random, int age) {
        if (random.nextInt(age + 10) >= 5 || !world.getFluidState(pos).isEmpty() || rainAfterRemoval(world, pos)) {
            return Blocks.AIR.getDefaultState();
        }
        var fire = AbstractFireBlock.getState(world, pos);
        if (!fire.canPlaceAt(world, pos)) return Blocks.AIR.getDefaultState();
        int nextAge = Math.min(15, age + random.nextInt(5) / 4);
        return fire.isOf(Blocks.FIRE) ? fire.with(FireBlock.AGE, nextAge) : fire;
    }

    // Double 自身は雨よけに数えない。屋根と空は一段上、降水の種類は火の位置で判定する。
    private static boolean rainAfterRemoval(ServerWorld world, BlockPos pos) {
        if (!world.isRaining()) return false;
        var above = pos.up();
        return world.isSkyVisible(above) && world.getTopY(Heightmap.Type.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= above.getY()
                && world.getBiome(pos).value().getPrecipitation(pos) == Biome.Precipitation.RAIN;
    }
}
