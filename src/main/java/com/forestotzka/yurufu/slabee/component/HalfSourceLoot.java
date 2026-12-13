package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.condition.LootCondition;
import net.minecraft.loot.context.*;
import net.minecraft.loot.entry.LeafEntry;
import net.minecraft.loot.entry.LootPoolEntryType;
import net.minecraft.loot.function.LootFunction;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;

import java.util.List;
import java.util.function.Consumer;

/** 元素材の表をハーフ1枚につき1回引き、出たスタックごとに半分の確率で残す。 */
public final class HalfSourceLoot extends LeafEntry {
    private static final LootPoolEntryType TYPE = new LootPoolEntryType(
            RecordCodecBuilder.<HalfSourceLoot>mapCodec(i -> addLeafFields(i).apply(i, HalfSourceLoot::new)));

    private HalfSourceLoot(int weight, int quality, List<LootCondition> conditions, List<LootFunction> functions) {
        super(weight, quality, conditions, functions);
    }

    public static void register() {
        Registry.register(Registries.LOOT_POOL_ENTRY_TYPE, Identifier.of(Slabee.MOD_ID, "half_source"), TYPE);
    }

    @Override
    public LootPoolEntryType getType() {
        return TYPE;
    }

    static boolean silk(ServerWorld world, ItemStack tool) {
        return EnchantmentHelper.getLevel(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT)
                .entryOf(Enchantments.SILK_TOUCH), tool) > 0;
    }

    static List<ItemStack> roll(BlockState half, LootContextParameterSet.Builder builder, Random random) {
        var source = ModBlockMap.toOriginal(half.getBlock());
        var params = builder.add(LootContextParameters.BLOCK_STATE, source.getStateWithProperties(half))
                .build(LootContextTypes.BLOCK);
        var table = builder.getWorld().getServer().getReloadableRegistries().getLootTable(source.getLootTableKey());
        var stacks = table.generateLoot(params, random);
        stacks.removeIf(stack -> !random.nextBoolean());
        return stacks;
    }

    public static void sculkExperience(BlockState state, ServerWorld world, BlockPos pos, ItemStack tool, boolean enabled) {
        if (!enabled) return;
        for (int i = 0; i < count(state); i++) {
            if (world.random.nextBoolean()) Blocks.SCULK.getDefaultState().onStacksDropped(world, pos, tool, true);
        }
    }

    private static int count(BlockState state) {
        return state.getOrEmpty(SlabBlock.TYPE).orElse(null) == SlabType.DOUBLE
                || state.getOrEmpty(VerticalSlabBlock.IS_DOUBLE).orElse(false) ? 2 : 1;
    }

    private static <T> void copy(LootContextParameterSet.Builder builder, LootContext context, LootContextParameter<T> key) {
        builder.addOptional(key, context.get(key));
    }

    @Override
    protected void generateLoot(Consumer<ItemStack> output, LootContext context) {
        var half = context.get(LootContextParameters.BLOCK_STATE);
        if (half == null || !ModBlockMap.isMappedSlab(half.getBlock()) && !ModBlockMap.isMappedVerticalSlab(half.getBlock())) return;
        int count = count(half);
        if (silk(context.getWorld(), context.requireParameter(LootContextParameters.TOOL))) {
            output.accept(new ItemStack(half.getBlock(), count));
            return;
        }
        var builder = new LootContextParameterSet.Builder(context.getWorld()).luck(context.getLuck());
        for (var key : LootContextTypes.BLOCK.getAllowed()) copy(builder, context, key);
        for (int i = 0; i < count; i++) roll(half, builder, context.getRandom()).forEach(output);
    }
}
