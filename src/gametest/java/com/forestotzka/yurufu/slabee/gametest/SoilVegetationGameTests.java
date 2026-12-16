package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.*;
import net.minecraft.test.*;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class SoilVegetationGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(1, 15, 1);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void nyliumCoverAndDecayFollowEachFootprint(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (Block color : List.of(Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM)) {
            for (var side : Direction.values()) {
                var half = half(color, side);
                world.setBlockState(pos, half);
                world.setBlockState(pos.up(), Blocks.GLASS.getDefaultState());
                half.randomTick(world, pos, Random.create(7));
                expectState(ctx, BED, half);
                world.setBlockState(pos.up(), Blocks.STONE.getDefaultState());
                half.randomTick(world, pos, Random.create(7));
                expectState(ctx, BED, side == Direction.DOWN ? half : half(Blocks.NETHERRACK, side));
            }
            world.removeBlock(pos.up(), false);
            for (var cover : List.of(Blocks.GLASS, Blocks.STONE)) {
                var top = half(cover, Direction.UP);
                pair(world, pos, Direction.UP, top, half(color, Direction.DOWN));
                world.getBlockState(pos).randomTick(world, pos, Random.create(7));
                var bed = ComponentLookup.resolve(world, pos).orElseThrow();
                ctx.assertTrue(bed.get(ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() ==
                        (cover == Blocks.GLASS ? color : Blocks.NETHERRACK)
                        && bed.get(ComponentLocation.POSITIVE).orElseThrow().state() == top, "横ペア内の透光と枯死");
            }
            pair(world, pos, Direction.NORTH, half(color, Direction.NORTH), half(Blocks.WARPED_NYLIUM, Direction.SOUTH));
            world.setBlockState(pos.up(), half(Blocks.STONE, Direction.NORTH));
            var outer = world.getBlockState(pos);
            ctx.assertTrue(outer.hasRandomTicks(), "ナイリウム入りDoubleにランダム更新");
            outer.randomTick(world, pos, Random.create(7));
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            ctx.assertTrue(cell.get(ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() == Blocks.NETHERRACK
                    && cell.get(ComponentLocation.POSITIVE).orElseThrow().sourceBlock() == Blocks.WARPED_NYLIUM, "覆われた側だけ枯れる");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void rootedUndersideAndSingleConsumption(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (var side : Direction.values()) {
            var partner = half(Blocks.STONE, side.getOpposite());
            pair(world, pos, side, half(Blocks.ROOTED_DIRT, side), partner);
            var stack = new ItemStack(Items.BONE_MEAL, 3);
            Vec3d hit = new Vec3d(.5, .5, .5).add(Vec3d.of(side.getVector()).multiply(.4));
            placeItemOn(ctx, stack, BED, side, hit);
            boolean roots = side != Direction.UP;
            ctx.assertTrue(world.getBlockState(pos.down()).isOf(Blocks.HANGING_ROOTS) == roots
                    && stack.getCount() == (roots ? 2 : 3), "根を生やす面と消費 " + side);
            placeItemOn(ctx, stack, BED, side, hit);
            ctx.assertTrue(stack.getCount() == (roots ? 2 : 3), "同じ場所に2本生やさない");
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            ctx.assertTrue(cell.components().stream().anyMatch(h -> h.state() == partner), "相方を保持");
            world.removeBlock(pos.down(), false);
            placeItemOn(ctx, stack, BED, side.getOpposite(), new Vec3d(1-hit.x, 1-hit.y, 1-hit.z));
            ctx.assertTrue(world.getBlockState(pos.down()).isAir(), "相方をクリックしても垂れ根は出ない");
        }
        world.setBlockState(pos, half(Blocks.ROOTED_DIRT, Direction.WEST));
        var stack = new ItemStack(Items.BONE_MEAL);
        BoneMealItem.useOnFertilizable(stack, world, pos);
        ctx.assertTrue(world.getBlockState(pos.down()).canPlaceAt(world, pos.down()), "単体の縦下面で根が存続");
        world.removeBlock(pos, false);
        ctx.assertTrue(world.getBlockState(pos.down()).isAir(), "根の支持を外すと脱落");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void selectedNyliumGrowsVanillaVegetation(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(BED);
        for (var color : List.of(Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM)) {
            for (var pos : BlockPos.iterate(floor.add(-3, 0, -3), floor.add(3, 0, 3))) {
                world.setBlockState(pos, half(color, Direction.UP));
                world.removeBlock(pos.up(), false);
            }
            pair(world, floor, Direction.WEST, half(color, Direction.WEST), half(Blocks.STONE, Direction.EAST));
            var stack = new ItemStack(Items.BONE_MEAL, 8);
            placeItemOn(ctx, stack, BED, Direction.EAST, new Vec3d(1, .5, .5));
            ctx.assertTrue(stack.getCount() == 8, "石側を選んだ時は消費しない");
            var selected = ComponentLookup.get(world, floor, ComponentLocation.NEGATIVE).orElseThrow();
            SoilVegetation.withHit(selected, () -> {
                ((Fertilizable)world.getBlockState(floor).getBlock()).grow(world, Random.create(400), floor, world.getBlockState(floor));
                return true;
            });
            Block roots = color == Blocks.CRIMSON_NYLIUM ? Blocks.CRIMSON_ROOTS : Blocks.WARPED_ROOTS;
            ctx.assertTrue(BlockPos.stream(floor.add(-3, 1, -3), floor.add(3, 1, 3)).anyMatch(p -> world.getBlockState(p).isOf(roots)),
                    "選択した色の植生 " + color);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void mossUsesTheSameSeededPatchAsVanilla(TestContext ctx) {
        compareMossPatch(ctx, false);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void mossSplitsVanillaStonePairs(TestContext ctx) {
        compareMossPatch(ctx, true);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void mossPublishesOnlyTheCommittedPair(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var stone = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        world.setBlockState(pos, stone);
        var top = ComponentLookup.resolveHalves(world, pos, stone).orElseThrow().components().getFirst();
        try (var probe = new ReplacementProbe(world, pos, () -> {
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            ctx.assertTrue(cell.components().getFirst().sourceBlock() == Blocks.MOSS_BLOCK
                    && cell.components().getLast().sourceBlock() == Blocks.STONE, "通知時点で上下が揃う");
        })) {
            probe.rejectWrite = true;
            var rejected = ComponentMutations.replaceComponent(world, top, Blocks.MOSS_BLOCK, MutationCause.natural());
            ctx.assertTrue(!rejected.changed() && world.getBlockState(pos) == stone && world.getBlockEntity(pos) == null
                    && probe.listeners == 0 && probe.neighbors == 0, "失敗時は石のまま");
            probe.rejectWrite = false;
            var result = ComponentMutations.replaceComponent(world, top, Blocks.MOSS_BLOCK, MutationCause.natural());
            ctx.assertTrue(result.changed() && probe.listeners == 1 && probe.neighbors == 1, "確定後に一度だけ通知");
            ctx.assertTrue(!ComponentMutations.removeComponent(world, top, MutationCause.natural()).changed(),
                    "変更前の石の参照では苔を取り除けない");
        }
        ctx.complete();
    }

    private void compareMossPatch(TestContext ctx, boolean vanillaPair) {
        var world = ctx.getWorld();
        var full = ctx.getAbsolutePos(BED);
        var slabs = full.up(12);
        for (var center : List.of(full, slabs)) {
            for (var pos : BlockPos.iterate(center.add(-5, 0, -5), center.add(5, 0, 5))) {
                if (center.equals(full)) world.setBlockState(pos, Blocks.STONE.getDefaultState());
                else if (vanillaPair) world.setBlockState(pos, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
                else pair(world, pos, Direction.UP, half(Blocks.STONE, Direction.UP), half(Blocks.STONE, Direction.DOWN));
            }
            if (center.equals(full)) world.setBlockState(center, Blocks.MOSS_BLOCK.getDefaultState());
            else pair(world, center, Direction.EAST, half(Blocks.MOSS_BLOCK, Direction.EAST), half(Blocks.DIRT, Direction.WEST));
            var source = world.getBlockState(center);
            ((Fertilizable)source.getBlock()).grow(world, Random.create(73), center, source);
        }
        int converted = 0;
        for (var pos : BlockPos.iterate(full.add(-5, 0, -5), full.add(5, 0, 5))) {
            var bed = pos.up(12);
            var cell = ComponentLookup.resolveHalves(world, bed, world.getBlockState(bed)).orElseThrow();
            boolean moss = cell.get(ComponentLocation.POSITIVE).orElseThrow().sourceBlock() == Blocks.MOSS_BLOCK;
            ctx.assertTrue(moss == world.getBlockState(pos).isOf(Blocks.MOSS_BLOCK), "同じ乱数の苔の範囲 " + bed);
            ctx.assertTrue(cell.get(ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() == (pos.equals(full) ? Blocks.DIRT : Blocks.STONE),
                    "苔で相方を置換しない");
            if (vanillaPair && !bed.equals(slabs)) ctx.assertTrue(world.getBlockState(bed).hasBlockEntity() == moss,
                    "苔が広がったセルだけに BE を作る");
            if (moss) converted++;
        }
        ctx.assertTrue(converted > 1 && converted < 81, "苔の周囲への伝播と範囲");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void netherrackUsesNeighboringNyliumHalves(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (var color : List.of(Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM)) {
            world.setBlockState(pos.west(), half(color, Direction.DOWN));
            for (var floor : List.of(Blocks.NETHERRACK.getDefaultState(), half(Blocks.NETHERRACK, Direction.DOWN))) {
                world.setBlockState(pos, floor);
                var meal = new ItemStack(Items.BONE_MEAL, 2);
                ctx.assertTrue(BoneMealItem.useOnFertilizable(meal, world, pos) && meal.getCount() == 1, "ネザーラックの骨粉");
                expectState(ctx, BED, floor.isOf(Blocks.NETHERRACK) ? color.getDefaultState() : half(color, Direction.DOWN));
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil_vegetation")
    public void mushroomSoilsDoNotAcquirePartnerFertilization(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(BED);
        for (var soil : List.of(Blocks.MYCELIUM, Blocks.PODZOL)) {
            pair(world, floor, Direction.WEST, half(soil, Direction.WEST), half(Blocks.MOSS_BLOCK, Direction.EAST));
            var meal = new ItemStack(Items.BONE_MEAL, 2);
            placeItemOn(ctx, meal, BED, Direction.WEST, new Vec3d(0, .75, .5));
            ctx.assertTrue(meal.getCount() == 2 && world.isAir(floor.up()), "菌糸・ポドゾルには相方の骨粉が効かない");
        }
        ctx.complete();
    }
}
