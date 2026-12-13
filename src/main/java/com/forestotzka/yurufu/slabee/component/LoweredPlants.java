package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SaplingBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

/** 草花の座標はバニラのまま、対応する下付きハーフに載るときだけ表示と選択位置を下げる。 */
public final class LoweredPlants {
    private LoweredPlants() {}

    public static boolean floor(BlockState state) {
        return (state.isOf(ModBlocks.GRASS_SLAB) || state.isOf(ModBlocks.MOSS_SLAB)
                || state.isOf(ModBlocks.CRIMSON_NYLIUM_SLAB) || state.isOf(ModBlocks.WARPED_NYLIUM_SLAB))
                && state.get(Properties.SLAB_TYPE) == SlabType.BOTTOM;
    }

    private static boolean rootsOrSprouts(BlockState state) {
        return state.isOf(Blocks.CRIMSON_ROOTS) || state.isOf(Blocks.WARPED_ROOTS) || state.isOf(Blocks.NETHER_SPROUTS);
    }

    public static boolean candidate(BlockState state) {
        return rootsOrSprouts(state) || grassOrFlower(state);
    }

    public static boolean grassOrFlower(BlockState state) {
        return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS) || state.isOf(Blocks.PINK_PETALS)
                || (state.isIn(BlockTags.FLOWERS) && (state.isIn(BlockTags.SMALL_FLOWERS) || state.isIn(BlockTags.TALL_FLOWERS)
                || !Registries.BLOCK.getId(state.getBlock()).getNamespace().equals("minecraft")));
    }

    public static boolean upper(BlockState state) {
        return state.getOrEmpty(Properties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER;
    }

    private static boolean matchesBed(BlockState bed, BlockState plant) {
        if (!floor(bed)) return false;
        if (rootsOrSprouts(plant)) return !bed.isOf(ModBlocks.GRASS_SLAB);
        return (bed.isOf(ModBlocks.GRASS_SLAB) || bed.isOf(ModBlocks.MOSS_SLAB)) && grassOrFlower(plant);
    }

    public static boolean supported(BlockView world, BlockPos pos, BlockState state, BlockState bed) {
        if (!matchesBed(bed, state) || state.getBlock() instanceof SaplingBlock || state.isIn(BlockTags.SAPLINGS)
                || state.getOrEmpty(Properties.HANGING).orElse(false) || !state.getCollisionShape(world, pos).isEmpty()) return false;
        // 下半分を置く時点で、これから生える上半分にも衝突がないことを確かめる。
        return !state.contains(Properties.DOUBLE_BLOCK_HALF) || upper(state)
                || state.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER).getCollisionShape(world, pos.up()).isEmpty();
    }

    public static boolean lowered(BlockView world, BlockPos pos, BlockState state) {
        if (!candidate(state)) return false;
        BlockPos below = pos.down();
        BlockState support = world.getBlockState(below);
        if (upper(state)) {
            if (!support.isOf(state.getBlock()) || upper(support)) return false;
            var bed = world.getBlockState(below.down());
            return supported(world, below, support, bed) && supported(world, pos, state, bed);
        }
        return supported(world, pos, state, support);
    }

    /** このセルにはみ出す可能性があるのは、床の上の株か、背の高い植物の上半分だけ。 */
    public static boolean mayContainPlantAbove(BlockState state) {
        return floor(state) || (state.contains(Properties.DOUBLE_BLOCK_HALF) && !upper(state) && candidate(state));
    }

    /** 床だけが入れ替わったとき、その上で焼き直す植物の高さ。 */
    public static int redrawHeight(BlockView world, BlockPos pos, BlockState before, BlockState after) {
        if (before == after || (!floor(before) && !floor(after))) return 0;
        BlockPos root = pos.up();
        BlockState plant = world.getBlockState(root);
        if (upper(plant) || supported(world, root, plant, before) == supported(world, root, plant, after)) return 0;
        if (plant.contains(Properties.DOUBLE_BLOCK_HALF)) {
            BlockState crown = world.getBlockState(root.up());
            if (crown.isOf(plant.getBlock()) && upper(crown)) return 2;
        }
        return 1;
    }
}
