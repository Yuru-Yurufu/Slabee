package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class LeafLootGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final int OAK_TWO_STACKS_SEED = 1811;
    private static final List<Block> SPECIES = List.of(Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.BIRCH_LEAVES,
            Blocks.JUNGLE_LEAVES, Blocks.ACACIA_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES,
            Blocks.CHERRY_LEAVES, Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES);

    private static Random sequence(ServerWorld world, Block block) {
        return world.getOrCreateRandom(block.getLootTableKey().getValue());
    }

    // バニラ側で実際に出たスタックを1つずつ抽選する。次の乱数まで比べると、空振りや二重評価も区別できる。
    private static List<ItemStack> reference(TestContext ctx, Block species, ItemStack tool) {
        var world = ctx.getWorld();
        var raw = Block.getDroppedStacks(species.getDefaultState(), world, ctx.getAbsolutePos(POS), null, null, tool);
        var expected = new ArrayList<ItemStack>();
        var random = sequence(world, species);
        for (ItemStack stack : raw) {
            if (random.nextBoolean()) expected.add(stack);
        }
        return expected;
    }

    private static void expectStacks(TestContext ctx, List<ItemStack> actual, List<ItemStack> expected) {
        ctx.assertTrue(actual.size() == expected.size(), "ドロップが違う: " + actual + " / " + expected);
        for (int i = 0; i < expected.size(); i++) {
            ctx.assertTrue(ItemStack.areEqual(actual.get(i), expected.get(i)), "スタックが違う: " + actual + " / " + expected);
        }
    }

    private static ItemStack fortune(TestContext ctx) {
        var tool = new ItemStack(Items.DIAMOND_HOE);
        tool.addEnchantment(ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.FORTUNE), 3);
        return tool;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_drops")
    public void singlesUseVanillaSpeciesAndTool(TestContext ctx) {
        var world = ctx.getWorld();
        for (var species : SPECIES) {
            for (var slab : List.of(ModBlockMap.toSlab(species), ModBlockMap.toVerticalSlab(species))) {
                for (var tool : List.of(ItemStack.EMPTY, fortune(ctx))) {
                    for (int seed : List.of(4, 18, OAK_TWO_STACKS_SEED)) {
                        var sourceRandom = sequence(world, species);
                        var halfRandom = sequence(world, slab);
                        sourceRandom.setSeed(seed);
                        var expected = reference(ctx, species, tool);
                        long next = sourceRandom.nextLong();
                        halfRandom.setSeed(seed);
                        expectStacks(ctx, Block.getDroppedStacks(slab.getDefaultState(), world, ctx.getAbsolutePos(POS),
                                null, null, tool), expected);
                        ctx.assertTrue(halfRandom.nextLong() == next, "表または抽選の回数が違う: " + slab);
                    }
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_drops")
    public void independentStackRolls(TestContext ctx) {
        var world = ctx.getWorld();
        var source = Blocks.OAK_LEAVES;
        var tool = fortune(ctx);
        var pos = ctx.getAbsolutePos(POS);
        var random = sequence(world, source);
        random.setSeed(OAK_TWO_STACKS_SEED);
        expectStacks(ctx, Block.getDroppedStacks(source.getDefaultState(), world, pos, null, null, tool),
                List.of(new ItemStack(Items.OAK_SAPLING), new ItemStack(Items.STICK, 2)));
        ctx.assertTrue(!random.nextBoolean() && random.nextBoolean(), "苗木を捨て、棒のスタックを残す乱数列");
        long next = random.nextLong();

        var slab = ModBlockMap.toSlab(source);
        var halfRandom = sequence(world, slab);
        halfRandom.setSeed(OAK_TWO_STACKS_SEED);
        expectStacks(ctx, Block.getDroppedStacks(slab.getDefaultState(), world, pos, null, null, tool),
                List.of(new ItemStack(Items.STICK, 2)));
        ctx.assertTrue(halfRandom.nextLong() == next, "樹種の表1回と2スタック分の抽選");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_drops")
    public void doubleEvaluatesOnlyRemovedLeaves(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var tool = fortune(ctx);
        var cause = MutationCause.survivalBreak(ctx.createMockPlayer(GameMode.SURVIVAL), tool);
        for (var side : Direction.values()) {
            var subject = half(Blocks.OAK_LEAVES, side);
            var partner = half(Blocks.BIRCH_LEAVES, side.getOpposite());
            pair(world, pos, side, subject, partner);
            var slot = side.getDirection() == Direction.AxisDirection.POSITIVE ? ComponentLocation.POSITIVE : ComponentLocation.NEGATIVE;
            var target = ComponentLookup.get(world, pos, slot).orElseThrow();
            var otherRandom = sequence(world, partner.getBlock());
            otherRandom.setSeed(12);
            long untouched = otherRandom.nextLong();
            otherRandom.setSeed(12);
            sequence(world, Blocks.OAK_LEAVES).setSeed(OAK_TWO_STACKS_SEED);
            sequence(world, subject.getBlock()).setSeed(OAK_TWO_STACKS_SEED);
            var expected = reference(ctx, Blocks.OAK_LEAVES, tool);
            expectStacks(ctx, ComponentMutations.removeComponent(world, target, cause).drops(), expected);
            ctx.assertTrue(sequence(world, subject.getBlock()).nextLong() == sequence(world, Blocks.OAK_LEAVES).nextLong(),
                    "片側破壊の抽選回数が違う");
            ctx.assertTrue(world.getBlockState(pos).equals(partner) && otherRandom.nextLong() == untouched, "相方の葉が変化した");

            pair(world, pos, side, subject, half(Blocks.OAK_LEAVES, side.getOpposite()));
            sequence(world, subject.getBlock()).setSeed(OAK_TWO_STACKS_SEED);
            sequence(world, Blocks.OAK_LEAVES).setSeed(OAK_TWO_STACKS_SEED);
            var two = new ArrayList<>(reference(ctx, Blocks.OAK_LEAVES, tool));
            two.addAll(reference(ctx, Blocks.OAK_LEAVES, tool));
            expectStacks(ctx, ComponentMutations.removeAll(world, pos, cause).drops(), two);
            ctx.assertTrue(sequence(world, subject.getBlock()).nextLong() == sequence(world, Blocks.OAK_LEAVES).nextLong(),
                    "同種の葉2枚の評価回数が違う");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_drops")
    public void leafDecayCauseUsesEmptyTool(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var leaf = half(Blocks.OAK_LEAVES, Direction.UP);
        var stone = half(Blocks.STONE, Direction.DOWN);
        pair(world, pos, Direction.UP, leaf, stone);
        var cause = MutationCause.leafDecay();
        var target = ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow();
        sequence(world, leaf.getBlock()).setSeed(OAK_TWO_STACKS_SEED);
        sequence(world, Blocks.OAK_LEAVES).setSeed(OAK_TWO_STACKS_SEED);
        var expected = reference(ctx, Blocks.OAK_LEAVES, ItemStack.EMPTY);
        expectStacks(ctx, ComponentMutations.removeComponent(world, target, cause).drops(), expected);
        ctx.assertTrue(sequence(world, leaf.getBlock()).nextLong() == sequence(world, Blocks.OAK_LEAVES).nextLong(),
                "自然消滅の理由でも素手と同じ抽選");
        ctx.assertTrue(world.getBlockState(pos).equals(stone) && !cause.dropsLootFor(stone), "葉以外は対象外");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "leaf_drops")
    public void exactToolDropsAndNoLootCauses(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var silk = new ItemStack(Items.DIAMOND_HOE);
        silk.addEnchantment(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SILK_TOUCH), 1);
        for (var species : SPECIES) {
            for (var slab : List.of(ModBlockMap.toSlab(species), ModBlockMap.toVerticalSlab(species))) {
                var random = sequence(world, slab);
                random.setSeed(8);
                long untouched = random.nextLong();
                random.setSeed(8);
                for (var tool : List.of(silk, new ItemStack(Items.SHEARS))) {
                    expectStacks(ctx, Block.getDroppedStacks(slab.getDefaultState(), world, pos, null, null, tool),
                            List.of(new ItemStack(slab)));
                    expectStacks(ctx, Block.getDroppedStacks(species.getDefaultState(), world, pos, null, null, tool),
                            List.of(new ItemStack(species)));
                }
                ctx.assertTrue(random.nextLong() == untouched, "確定ドロップで乱数を使った");
            }
        }

        var leaf = half(Blocks.OAK_LEAVES, Direction.UP);
        var random = sequence(world, leaf.getBlock());
        for (var cause : List.of(MutationCause.creativeBreak(ctx.createMockPlayer(GameMode.CREATIVE)), MutationCause.combustion())) {
            pair(world, pos, Direction.UP, leaf, half(Blocks.OAK_LEAVES, Direction.DOWN));
            random.setSeed(8);
            long untouched = random.nextLong();
            random.setSeed(8);
            expectStacks(ctx, ComponentMutations.removeAll(world, pos, cause).drops(), List.of());
            ctx.assertTrue(world.isAir(pos) && random.nextLong() == untouched, "無ドロップの破壊で抽選した");
        }
        ctx.complete();
    }
}
