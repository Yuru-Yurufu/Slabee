package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.LeafLoot;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;

import java.util.List;

public class LeafVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<LeafVerticalSlabBlock> CODEC = createCodec(LeafVerticalSlabBlock::new);

    public LeafVerticalSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    public MapCodec<LeafVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        return LeafLoot.getDroppedStacks(state, builder);
    }
}
