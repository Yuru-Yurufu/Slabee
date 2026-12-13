package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import net.minecraft.world.explosion.Explosion;

import java.util.ArrayList;
import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class MaterialLootGameTests implements FabricGameTest {
    private static final List<Block> THINNED = List.of(Blocks.CLAY, Blocks.MELON, Blocks.GLOWSTONE, Blocks.GRAVEL,
            Blocks.GILDED_BLACKSTONE, Blocks.RED_MUSHROOM_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK);
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static ItemStack tool(TestContext ctx, boolean silk, int fortune) {
        var stack = new ItemStack(Items.DIAMOND_PICKAXE);
        var enchantments = ctx.getWorld().getRegistryManager().get(RegistryKeys.ENCHANTMENT);
        if (silk) stack.addEnchantment(enchantments.entryOf(Enchantments.SILK_TOUCH), 1);
        if (fortune > 0) stack.addEnchantment(enchantments.entryOf(Enchantments.FORTUNE), fortune);
        return stack;
    }

    private static LootContextParameterSet.Builder context(TestContext ctx, ItemStack tool, Float radius) {
        return new LootContextParameterSet.Builder(ctx.getWorld())
                .add(LootContextParameters.ORIGIN, Vec3d.ofCenter(ctx.getAbsolutePos(POS)))
                .add(LootContextParameters.TOOL, tool).addOptional(LootContextParameters.EXPLOSION_RADIUS, radius);
    }

    private static void equal(TestContext ctx, List<ItemStack> actual, List<ItemStack> expected) {
        ctx.assertTrue(actual.size() == expected.size(), actual + " / " + expected);
        for (int i = 0; i < expected.size(); i++)
            ctx.assertTrue(ItemStack.areEqual(actual.get(i), expected.get(i)), actual + " / " + expected);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fortuneAndExplosionUseSourceThenThin(TestContext ctx) {
        for (Block source : THINNED) {
            for (Block half : List.of(ModBlockMap.originalToSlab(source), ModBlockMap.originalToVerticalSlab(source))) {
                for (int level = 0; level <= 3; level++) {
                    for (int seed = 0; seed < 24; seed++) {
                        var builder = context(ctx, level == 0 ? ItemStack.EMPTY : tool(ctx, false, level),
                                seed % 2 == 0 ? 3F : null);
                        var sourceRandom = ctx.getWorld().getOrCreateRandom(source.getLootTableKey().getValue());
                        sourceRandom.setSeed(seed);
                        var expected = new ArrayList<>(source.getDefaultState().getDroppedStacks(builder));
                        expected.removeIf(stack -> !sourceRandom.nextBoolean());
                        var halfRandom = ctx.getWorld().getOrCreateRandom(half.getLootTableKey().getValue());
                        halfRandom.setSeed(seed);
                        equal(ctx, half.getDefaultState().getDroppedStacks(builder), expected);
                        ctx.assertTrue(halfRandom.nextLong() == sourceRandom.nextLong(), "抽選回数 " + half);
                    }
                }
                equal(ctx, half.getDefaultState().getDroppedStacks(context(ctx, tool(ctx, true, 0), null)), List.of(new ItemStack(half)));
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void silkOnlyAndDirtDrops(TestContext ctx) {
        int count = 0;
        for (Block source : Registries.BLOCK) {
            boolean silkOnly = source instanceof StainedGlassBlock || List.of(Blocks.GLASS, Blocks.ICE, Blocks.PACKED_ICE,
                    Blocks.BLUE_ICE, Blocks.MUSHROOM_STEM, Blocks.SCULK).contains(source);
            if (!silkOnly && source != Blocks.DIRT_PATH && source != Blocks.FARMLAND && source != Blocks.TINTED_GLASS) continue;
            count++;
            for (Direction side : List.of(Direction.UP, Direction.EAST)) {
                var half = half(source, side);
                var drop = source == Blocks.DIRT_PATH || source == Blocks.FARMLAND ? half(Blocks.DIRT, side) : half;
                for (boolean silk : List.of(false, true)) {
                    equal(ctx, half.getDroppedStacks(context(ctx, tool(ctx, silk, 0), null)),
                            silk || !silkOnly ? List.of(new ItemStack(drop.getBlock())) : List.of());
                }
            }
        }
        ctx.assertTrue(count == 25, "対象素材数 " + count);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void reinforcedDeepslateHalvesDropNothingLikeVanilla(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (Direction side : Direction.values()) {
            var reinforced = half(Blocks.REINFORCED_DEEPSLATE, side);
            ctx.assertTrue(!reinforced.isToolRequired(), "道具不要 " + side);
            for (boolean silk : List.of(false, true))
                equal(ctx, reinforced.getDroppedStacks(context(ctx, tool(ctx, silk, 0), null)), List.of());

            var partner = half(Blocks.STONE, side.getOpposite());
            pair(world, pos, side, reinforced, partner);
            var target = ComponentLookup.resolve(world, pos).orElseThrow().components().stream()
                    .filter(ref -> ref.side() == side).findFirst().orElseThrow();
            var player = ctx.createMockPlayer(GameMode.SURVIVAL);
            equal(ctx, ComponentMutations.removeComponent(world, target, MutationCause.survivalBreak(player, tool(ctx, true, 0))).drops(),
                    List.of());
            ctx.assertTrue(world.getBlockState(pos) == partner, "相方を保持 " + side);
            world.setBlockState(pos, Blocks.AIR.getDefaultState());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void removalAndExplosionUseEachHalfOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var silk = tool(ctx, true, 0);
        for (Direction side : Direction.values()) {
            var selected = half(Blocks.GLOWSTONE, side);
            var partner = half(Blocks.GLASS, side.getOpposite());
            pair(world, pos, side, selected, partner);
            var target = ComponentLookup.resolve(world, pos).orElseThrow().components().stream()
                    .filter(ref -> ref.side() == side).findFirst().orElseThrow();
            var player = ctx.createMockPlayer(GameMode.SURVIVAL);
            equal(ctx, ComponentMutations.removeComponent(world, target, MutationCause.survivalBreak(player, silk)).drops(),
                    List.of(new ItemStack(selected.getBlock())));
            ctx.assertTrue(world.getBlockState(pos) == partner, "相方を保持 " + side);

            pair(world, pos, side, selected, partner);
            equal(ctx, ComponentMutations.removeAll(world, pos, MutationCause.creativeBreak(player)).drops(), List.of());
            var clay = half(Blocks.CLAY, side);
            var drops = new ArrayList<ItemStack>();
            var explosion = new Explosion(world, null, pos.getX(), pos.getY(), pos.getZ(), 3, false, Explosion.DestructionType.DESTROY_WITH_DECAY);
            var sequence = world.getOrCreateRandom(clay.getBlock().getLootTableKey().getValue());
            for (int seed = 0; seed < 12; seed++) {
                pair(world, pos, side, clay, partner);
                sequence.setSeed(seed);
                var expected = clay.getDroppedStacks(context(ctx, ItemStack.EMPTY, 3F));
                sequence.setSeed(seed);
                world.getBlockState(pos).onExploded(world, pos, explosion, (stack, at) -> drops.add(stack));
                equal(ctx, drops, expected);
                ctx.assertTrue(world.isAir(pos), "爆発後のセル");
                drops.clear();
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "sculk_experience")
    public void sculkExperienceUsesVanillaToolAndHalfChance(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var area = new Box(pos).expand(0.75);
        for (Direction side : List.of(Direction.UP, Direction.EAST)) {
            var state = half(Blocks.SCULK, side);
            boolean zero = false, one = false;
            for (int i = 0; i < 24; i++) {
                long seed = i * 987654321L;
                boolean drops = i % 3 != 0;
                boolean silk = i % 3 == 1;
                world.random.setSeed(seed);
                state.onStacksDropped(world, pos, tool(ctx, silk, 0), drops);
                var orbs = world.getEntitiesByClass(ExperienceOrbEntity.class, area, e -> true);
                int xp = orbs.stream().mapToInt(ExperienceOrbEntity::getExperienceAmount).sum();
                if (!drops || silk) ctx.assertTrue(xp == 0, "シルク・経験値なし");
                else {
                    ctx.assertTrue(xp == (net.minecraft.util.math.random.Random.create(seed).nextBoolean() ? 1 : 0), "1枚の経験値 " + xp);
                    zero |= xp == 0;
                    one |= xp == 1;
                }
                orbs.forEach(ExperienceOrbEntity::discard);
            }
            ctx.assertTrue(zero && one, "経験値 0/1");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void piglinGuardsOnlyTheBrokenGildedHalf(TestContext ctx) {
        var player = PlayerBreakGameTests.survivalPlayer(ctx, tool(ctx, false, 0));
        player.setSneaking(true);
        HalfBreakGameTests.aim(ctx, player, new Vec3d(0.5, 2.6, -0.8), new Vec3d(1.5, 2.0, 1.5));
        var piglin = ctx.spawnEntity(EntityType.PIGLIN, POS.east());
        piglin.getBrain().doExclusively(net.minecraft.entity.ai.brain.Activity.IDLE);
        var pos = ctx.getAbsolutePos(POS);
        for (boolean goldOnTop : List.of(false, true)) {
            pair(ctx.getWorld(), pos, Direction.UP, half(goldOnTop ? Blocks.GILDED_BLACKSTONE : Blocks.STONE, Direction.UP),
                    half(goldOnTop ? Blocks.STONE : Blocks.GILDED_BLACKSTONE, Direction.DOWN));
            player.interactionManager.tryBreakBlock(pos);
            ctx.assertTrue(piglin.getBrain().getOptionalMemory(MemoryModuleType.ANGRY_AT)
                    .filter(player.getUuid()::equals).isPresent() == goldOnTop, "壊した側とピグリンの怒り");
        }
        ctx.complete();
    }
}
