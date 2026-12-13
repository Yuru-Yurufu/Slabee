package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.LeafLoot;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;

import java.util.List;

public class LeafSlabBlock extends SlabBlock {
    public static final MapCodec<LeafSlabBlock> CODEC = createCodec(LeafSlabBlock::new);

    public LeafSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    public MapCodec<LeafSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        return LeafLoot.getDroppedStacks(state, builder);
    }
}
