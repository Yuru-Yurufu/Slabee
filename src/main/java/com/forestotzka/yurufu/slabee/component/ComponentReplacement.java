package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.registry.tag.BlockTags;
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
        // 横ダブルの下側は相方に覆われ、土の道にできない。
        if (half == null || (half == ModBlocks.DIRT_PATH_SLAB && ref.location() == ComponentLocation.NEGATIVE)) {
            return null;
        }
        BlockState result = ComponentGeometry.normalizeDoubleState(componentState(half), ref.side());
        if (ref.isSingle() && result.contains(Properties.WATERLOGGED)) {
            result = result.with(Properties.WATERLOGGED, ref.state().get(Properties.WATERLOGGED));
        }
        if (result.contains(Properties.SNOWY)) {
            boolean exposed = ref.isSingle() || ref.reachesCellFace(Direction.UP);
            result = result.with(Properties.SNOWY, exposed && world.getBlockState(ref.pos().up()).isIn(BlockTags.SNOW));
        }
        return result;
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
