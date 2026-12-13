package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.minecraft.block.BlockState;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.loot.context.LootContextTypes;
import net.minecraft.registry.RegistryKeys;

import java.util.List;

public final class LeafLoot {
    private LeafLoot() {}

    /** 取り除いた葉ハーフ1枚分。道具・位置・破壊者は元のコンテキストから引き継ぐ。 */
    public static List<ItemStack> getDroppedStacks(BlockState half, LootContextParameterSet.Builder builder) {
        var world = builder.getWorld();
        var tool = builder.get(LootContextParameters.TOOL);
        if (tool.isOf(Items.SHEARS) || EnchantmentHelper.getLevel(
                world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SILK_TOUCH), tool) > 0) {
            return List.of(new ItemStack(half.getBlock()));
        }

        var source = ModBlockMap.toOriginal(half.getBlock());
        var params = builder.add(LootContextParameters.BLOCK_STATE, source.getStateWithProperties(half))
                .build(LootContextTypes.BLOCK);
        var table = world.getServer().getReloadableRegistries().getLootTable(source.getLootTableKey());
        // 樹種の表を使い、乱数列はハーフ自身のものを進める。
        var random = world.getOrCreateRandom(half.getBlock().getLootTableKey().getValue());
        var stacks = table.generateLoot(params, random);
        stacks.removeIf(stack -> !random.nextBoolean());
        return stacks;
    }
}
