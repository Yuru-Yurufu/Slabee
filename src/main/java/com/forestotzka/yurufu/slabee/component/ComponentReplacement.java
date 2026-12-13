package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

/** 素材の変更、または同じハーフに対する明示的な状態変更。 */
public record ComponentReplacement(ComponentRef ref, BlockState target) {
    public ComponentReplacement(ComponentRef ref, Block material) {
        this(ref, material == ref.block() ? ref.state() : material.getDefaultState());
    }

    /** world を変更せず、現在のスロットに置ける状態を求める。 */
    @Nullable BlockState resolve(BlockView world) {
        Block block = target.getBlock();
        boolean horizontal = ref.shape() == ComponentShape.HORIZONTAL;
        if (ref.sourceBlock() == null || ModBlockMap.toOriginal(block) == null
                || (horizontal && block instanceof VerticalSlabBlock) || (!horizontal && block instanceof SlabBlock)) {
            return null;
        }
        Block half = horizontal ? ModBlockMap.toSlab(block) : ModBlockMap.toVerticalSlab(block);
        // 横ダブルの下側は相方に覆われ、土の道や耕地にできない。
        if (half == null || (ref.location() == ComponentLocation.NEGATIVE
                && (half == ModBlocks.DIRT_PATH_SLAB || half == ModBlocks.FARMLAND_SLAB))) {
            return null;
        }
        BlockState result = ComponentGeometry.normalizeDoubleState(componentState(half), ref.side());
        if (ref.isSingle() && result.contains(Properties.WATERLOGGED)) {
            result = result.with(Properties.WATERLOGGED, ref.state().get(Properties.WATERLOGGED));
        }
        return refreshEnvironment(result, world, ref.pos(), ref.isSingle() || ref.reachesCellFace(Direction.UP));
    }

    public static BlockState refreshEnvironment(BlockState state, BlockView world, BlockPos pos, boolean exposedTop) {
        if (state.contains(Properties.SNOWY)) {
            state = state.with(Properties.SNOWY, exposedTop && world.getBlockState(pos.up()).isIn(BlockTags.SNOW));
        }
        if (state.contains(Properties.DISTANCE_1_7) && !LeafDistance.isHalf(state)) {
            int distance = 7;
            for (Direction direction : Direction.values()) {
                int adjacent = LeavesBlock.getOptionalDistanceFromLog(world.getBlockState(pos.offset(direction))).orElse(7);
                distance = Math.min(distance, adjacent + 1);
            }
            state = state.with(Properties.DISTANCE_1_7, distance);
        }
        return state;
    }

    BlockState componentState(Block half) {
        BlockState initial = withOwnedProperties(target, half.getDefaultState());
        return target.isOf(ref.block()) ? initial : withOwnedProperties(ref.state(), initial);
    }

    private static BlockState withOwnedProperties(BlockState source, BlockState result) {
        for (Property<?> property : source.getProperties()) {
            if (result.contains(property) && PropertyOwnership.of(source.getBlock(), property) == PropertyOwnership.COMPONENT
                    && PropertyOwnership.of(result.getBlock(), property) == PropertyOwnership.COMPONENT) {
                result = copyProperty(result, source, property);
            }
        }
        return result;
    }

    private static <T extends Comparable<T>> BlockState copyProperty(BlockState result, BlockState source, Property<T> property) {
        return result.with(property, source.get(property));
    }
}
