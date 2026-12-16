package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;
import java.util.Set;


/** Horizontal pairs whose material and component properties fit in one vanilla state. */
public final class VanillaDoubleSlabs {
    private static final Set<Block> MATERIALS = Set.of(
            Blocks.OAK_SLAB, Blocks.SPRUCE_SLAB, Blocks.BIRCH_SLAB,
            Blocks.JUNGLE_SLAB, Blocks.ACACIA_SLAB, Blocks.DARK_OAK_SLAB,
            Blocks.MANGROVE_SLAB, Blocks.CHERRY_SLAB, Blocks.BAMBOO_SLAB,
            Blocks.BAMBOO_MOSAIC_SLAB, Blocks.CRIMSON_SLAB, Blocks.WARPED_SLAB,
            Blocks.STONE_SLAB, Blocks.COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_SLAB,
            Blocks.SMOOTH_STONE_SLAB, Blocks.STONE_BRICK_SLAB, Blocks.MOSSY_STONE_BRICK_SLAB,
            Blocks.GRANITE_SLAB, Blocks.POLISHED_GRANITE_SLAB, Blocks.DIORITE_SLAB,
            Blocks.POLISHED_DIORITE_SLAB, Blocks.ANDESITE_SLAB, Blocks.POLISHED_ANDESITE_SLAB,
            Blocks.COBBLED_DEEPSLATE_SLAB, Blocks.POLISHED_DEEPSLATE_SLAB, Blocks.DEEPSLATE_BRICK_SLAB,
            Blocks.DEEPSLATE_TILE_SLAB, Blocks.TUFF_SLAB, Blocks.POLISHED_TUFF_SLAB,
            Blocks.TUFF_BRICK_SLAB, Blocks.BRICK_SLAB, Blocks.MUD_BRICK_SLAB,
            Blocks.SANDSTONE_SLAB, Blocks.SMOOTH_SANDSTONE_SLAB, Blocks.CUT_SANDSTONE_SLAB,
            Blocks.RED_SANDSTONE_SLAB, Blocks.SMOOTH_RED_SANDSTONE_SLAB, Blocks.CUT_RED_SANDSTONE_SLAB,
            Blocks.PRISMARINE_SLAB, Blocks.PRISMARINE_BRICK_SLAB, Blocks.DARK_PRISMARINE_SLAB,
            Blocks.NETHER_BRICK_SLAB, Blocks.RED_NETHER_BRICK_SLAB, Blocks.BLACKSTONE_SLAB,
            Blocks.POLISHED_BLACKSTONE_SLAB, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB, Blocks.END_STONE_BRICK_SLAB,
            Blocks.PURPUR_SLAB, Blocks.QUARTZ_SLAB, Blocks.SMOOTH_QUARTZ_SLAB,
            Blocks.PETRIFIED_OAK_SLAB);

    private VanillaDoubleSlabs() {}

    public static boolean contains(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.get(SlabBlock.TYPE) == SlabType.DOUBLE
                && MATERIALS.contains(state.getBlock());
    }

    public static boolean tracksMining(BlockState state, BlockView world, BlockPos pos) {
        return contains(state) || state.isOf(Blocks.MOVING_PISTON) && movingPair(world.getBlockEntity(pos));
    }

    public static boolean movingPair(@Nullable BlockEntity entity) {
        return entity instanceof PistonBlockEntity piston && contains(piston.getPushedBlock());
    }

    public static boolean hasHalves(BlockState state) {
        return state.getBlock() instanceof AbstractDoubleSlabBlock || contains(state);
    }

    public static boolean canCombine(BlockState existing, BlockState added) {
        return existing.isOf(added.getBlock()) && MATERIALS.contains(existing.getBlock())
                && existing.get(SlabBlock.TYPE) != SlabType.DOUBLE && added.get(SlabBlock.TYPE) != SlabType.DOUBLE
                && existing.get(SlabBlock.TYPE) != added.get(SlabBlock.TYPE)
                && existing.with(SlabBlock.TYPE, added.get(SlabBlock.TYPE)).with(SlabBlock.WATERLOGGED, false)
                == added.with(SlabBlock.WATERLOGGED, false);
    }
}
