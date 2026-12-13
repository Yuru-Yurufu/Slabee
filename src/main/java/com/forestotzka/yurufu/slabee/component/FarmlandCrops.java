package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

public final class FarmlandCrops {
    private FarmlandCrops() {}

    public static boolean crop(BlockState state) {
        Block block = state.getBlock();
        return block instanceof CropBlock || block instanceof StemBlock || block instanceof AttachedStemBlock
                || block instanceof PitcherCropBlock || block == Blocks.TORCHFLOWER;
    }

    public static boolean supportsCrop(BlockState floor) {
        if (floor.isOf(ModBlocks.FARMLAND_SLAB)) return true;
        if (floor.isOf(ModBlocks.FARMLAND_VERTICAL_SLAB)) return floor.get(VerticalSlabBlock.IS_DOUBLE);
        if (!(floor.getBlock() instanceof AbstractDoubleSlabBlock)) return false;
        return floor.get(AbstractDoubleSlabBlock.POSITIVE_SLAB) == DoubleSlabVariant.FARMLAND
                && (floor.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)
                || floor.get(AbstractDoubleSlabBlock.NEGATIVE_SLAB) == DoubleSlabVariant.FARMLAND);
    }

    static boolean bottomBed(BlockState state) {
        return state.isOf(ModBlocks.FARMLAND_SLAB) && state.get(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    public static boolean lowered(BlockView world, BlockPos pos, BlockState state) {
        if (!crop(state)) return false;
        BlockPos below = pos.down();
        if (LoweredPlants.upper(state)) {
            BlockState root = world.getBlockState(below);
            if (!root.isOf(state.getBlock()) || LoweredPlants.upper(root)) return false;
            below = below.down();
        }
        return bottomBed(world.getBlockState(below));
    }

    /** Vanilla adds this cell at full weight under the crop and at quarter weight around it. */
    public static float moisture(BlockView world, BlockPos pos, BlockState floor) {
        if (FarmlandComponents.farmland(floor)) {
            float weight = soilMoisture(floor);
            return floor.isOf(ModBlocks.FARMLAND_VERTICAL_SLAB) && !floor.get(VerticalSlabBlock.IS_DOUBLE)
                    ? weight / 2 : weight;
        }
        if (!(floor.getBlock() instanceof AbstractDoubleSlabBlock)) return 0;
        boolean horizontal = floor.isOf(ModBlocks.DOUBLE_SLAB_BLOCK);
        if (floor.get(AbstractDoubleSlabBlock.POSITIVE_SLAB) != DoubleSlabVariant.FARMLAND
                && (horizontal || floor.get(AbstractDoubleSlabBlock.NEGATIVE_SLAB) != DoubleSlabVariant.FARMLAND)) return 0;
        if (!(world.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData halves)) return 0;
        return horizontal ? soilMoisture(halves.positive())
                : (soilMoisture(halves.positive()) + soilMoisture(halves.negative())) / 2;
    }

    private static float soilMoisture(BlockState half) {
        if (half == null || !FarmlandComponents.farmland(half)) return 0;
        return half.get(FarmlandBlock.MOISTURE) > 0 ? 3 : 1;
    }

    public static boolean supportsFruit(BlockView world, BlockPos pos, BlockState floor) {
        if (FireComponents.bottomSlab(floor)) return false;
        if (floor.getBlock() instanceof AbstractDoubleSlabBlock) {
            if (!(world.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData halves)) return false;
            return fruitSoil(halves.positive()) && (floor.isOf(ModBlocks.DOUBLE_SLAB_BLOCK) || fruitSoil(halves.negative()));
        }
        if (floor.getBlock() instanceof VerticalSlabBlock && !floor.get(VerticalSlabBlock.IS_DOUBLE)) return false;
        return fruitSoil(floor);
    }

    private static boolean fruitSoil(BlockState state) {
        if (state == null) return false;
        Block source = ModBlockMap.toOriginal(state.getBlock());
        return source == Blocks.FARMLAND || (source != null && source.getDefaultState().isIn(BlockTags.DIRT));
    }
}
