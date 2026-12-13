package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;

import java.util.List;

public final class LeafLoot {
    private LeafLoot() {}

    /** 取り除いた葉ハーフ1枚分。道具・位置・破壊者は元のコンテキストから引き継ぐ。 */
    public static List<ItemStack> getDroppedStacks(BlockState half, LootContextParameterSet.Builder builder) {
        var world = builder.getWorld();
        var tool = builder.get(LootContextParameters.TOOL);
        if (tool.isOf(Items.SHEARS) || HalfSourceLoot.silk(world, tool)) {
            return List.of(new ItemStack(half.getBlock()));
        }
        return HalfSourceLoot.roll(half, builder, world.getOrCreateRandom(half.getBlock().getLootTableKey().getValue()));
    }
}
