package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class ConcretePowderGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void white(TestContext ctx) { checkColor(ctx, Blocks.WHITE_CONCRETE_POWDER, Blocks.WHITE_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void orange(TestContext ctx) { checkColor(ctx, Blocks.ORANGE_CONCRETE_POWDER, Blocks.ORANGE_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void magenta(TestContext ctx) { checkColor(ctx, Blocks.MAGENTA_CONCRETE_POWDER, Blocks.MAGENTA_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void lightBlue(TestContext ctx) { checkColor(ctx, Blocks.LIGHT_BLUE_CONCRETE_POWDER, Blocks.LIGHT_BLUE_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void yellow(TestContext ctx) { checkColor(ctx, Blocks.YELLOW_CONCRETE_POWDER, Blocks.YELLOW_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void lime(TestContext ctx) { checkColor(ctx, Blocks.LIME_CONCRETE_POWDER, Blocks.LIME_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void pink(TestContext ctx) { checkColor(ctx, Blocks.PINK_CONCRETE_POWDER, Blocks.PINK_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void gray(TestContext ctx) { checkColor(ctx, Blocks.GRAY_CONCRETE_POWDER, Blocks.GRAY_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void lightGray(TestContext ctx) { checkColor(ctx, Blocks.LIGHT_GRAY_CONCRETE_POWDER, Blocks.LIGHT_GRAY_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void cyan(TestContext ctx) { checkColor(ctx, Blocks.CYAN_CONCRETE_POWDER, Blocks.CYAN_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void purple(TestContext ctx) { checkColor(ctx, Blocks.PURPLE_CONCRETE_POWDER, Blocks.PURPLE_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void blue(TestContext ctx) { checkColor(ctx, Blocks.BLUE_CONCRETE_POWDER, Blocks.BLUE_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void brown(TestContext ctx) { checkColor(ctx, Blocks.BROWN_CONCRETE_POWDER, Blocks.BROWN_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void green(TestContext ctx) { checkColor(ctx, Blocks.GREEN_CONCRETE_POWDER, Blocks.GREEN_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void red(TestContext ctx) { checkColor(ctx, Blocks.RED_CONCRETE_POWDER, Blocks.RED_CONCRETE); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_colors", tickLimit = 800)
    public void black(TestContext ctx) { checkColor(ctx, Blocks.BLACK_CONCRETE_POWDER, Blocks.BLACK_CONCRETE); }

    private static void checkColor(TestContext ctx, Block powder, Block concrete) {
        var pos = ctx.getAbsolutePos(new BlockPos(1, 10, 1));
        var world = ctx.getWorld();
        var sourceWater = Blocks.WATER.getDefaultState();
        var flowing = Fluids.FLOWING_WATER.getFlowing(4, false).getBlockState();
        for (var side : Direction.values()) {
            for (var face : Direction.values()) {
                for (var water : List.of(sourceWater, flowing)) {
                    for (boolean mixed : List.of(false, true)) {
                        var wood = half(Blocks.BIRCH_PLANKS, side.getOpposite());
                        var dry = half(powder, side);
                        if (mixed) pair(world, pos, side, dry, wood);
                        else world.setBlockState(pos, dry);
                        var neighbor = pos.offset(face);
                        world.setBlockState(neighbor, water);
                        var expected = face != Direction.DOWN && face != side.getOpposite() ? half(concrete, side) : dry;
                        expectSlot(ctx, pos, side, expected, mixed ? wood : null);
                        world.setBlockState(neighbor, Blocks.AIR.getDefaultState());
                        world.setBlockState(pos, Blocks.AIR.getDefaultState());
                    }
                }
            }

            var dry = half(powder, side);
            world.setBlockState(pos, dry);
            ctx.assertTrue(((Waterloggable)dry.getBlock()).tryFillWithFluid(world, pos, dry, Fluids.WATER.getStill(false)), "bucket fill " + dry);
            expectSlot(ctx, pos, side, half(concrete, side).with(Properties.WATERLOGGED, true), null);
            world.setBlockState(pos, Blocks.AIR.getDefaultState());
        }

        var landing = pos.down(7);
        world.setBlockState(landing.down(), Blocks.STONE.getDefaultState());
        for (var dir : Direction.Type.HORIZONTAL) world.setBlockState(landing.offset(dir), Blocks.GLASS.getDefaultState());
        long next = ctx.getTick() + 1;
        for (var side : Direction.values()) for (boolean mixed : List.of(false, true)) for (boolean wet : List.of(false, true)) {
            var dry = half(powder, side);
            var wood = half(Blocks.BIRCH_PLANKS, side.getOpposite());
            var finalSide = side.getAxis().isVertical() ? Direction.DOWN : side;
            boolean held = mixed && side == Direction.UP;
            ctx.runAtTick(next, () -> {
                world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
                world.setBlockState(landing, wet ? sourceWater : Blocks.AIR.getDefaultState());
                world.setBlockState(pos, mixed ? wood : dry);
                if (mixed) SlabeeTestUtil.placeItemOn(ctx, dry.getBlock(), new BlockPos(1, 10, 1), side, new Vec3d(.5, .5, .5));
            });
            ctx.runAtTick(next + 4, () -> world.breakBlock(pos.down(), false));
            ctx.runAtTick(next + 9, () -> {
                var entities = world.getEntitiesByClass(FallingBlockEntity.class, new Box(pos).union(new Box(landing)), Entity::isAlive);
                ctx.assertTrue(held ? entities.isEmpty() : entities.size() == 1 && entities.getFirst().getBlockState() == dry, "in flight " + dry);
            });
            ctx.runAtTick(next + 29, () -> {
                if (held) {
                    expectSlot(ctx, pos, side, dry, wood);
                    ctx.assertTrue(world.getBlockState(landing) == (wet ? sourceWater : Blocks.AIR.getDefaultState()), "supported upper powder moved");
                } else {
                    var expected = half(wet ? concrete : powder, finalSide).with(Properties.WATERLOGGED, wet);
                    expectSlot(ctx, landing, finalSide, expected, null);
                    ctx.assertTrue(world.getBlockState(pos) == (mixed ? wood : Blocks.AIR.getDefaultState()), "source partner " + dry);
                }
                var bounds = new Box(pos).union(new Box(landing)).expand(.5);
                ctx.assertTrue(world.getEntitiesByClass(FallingBlockEntity.class, bounds, Entity::isAlive).isEmpty()
                        && world.getEntitiesByClass(ItemEntity.class, bounds, Entity::isAlive).isEmpty(), "extra carrier or drop for " + dry);
                world.setBlockState(pos, Blocks.AIR.getDefaultState());
                world.setBlockState(landing, Blocks.AIR.getDefaultState());
            });
            next += 31;
        }
        ctx.runAtTick(next, ctx::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void sealedNeighborFacesAndBelowOnlyMatchFullPowder(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(new BlockPos(1, 12, 1));
        var dry = half(Blocks.BLUE_CONCRETE_POWDER, Direction.UP);
        var concrete = half(Blocks.BLUE_CONCRETE, Direction.UP);
        for (var face : Direction.values()) {
            var neighbor = pos.offset(face);
            for (boolean sealed : List.of(false, true)) {
                var water = (sealed ? half(Blocks.OAK_PLANKS, face.getOpposite()).with(Properties.WATERLOGGED, true)
                        : Blocks.OAK_FENCE.getDefaultState().with(Properties.WATERLOGGED, true));
                for (boolean full : List.of(false, true)) {
                    var initial = full ? Blocks.BLUE_CONCRETE_POWDER.getDefaultState() : dry;
                    world.setBlockState(pos, initial);
                    world.setBlockState(neighbor, water);
                    var hardened = full ? Blocks.BLUE_CONCRETE.getDefaultState() : concrete;
                    var expected = sealed || face == Direction.DOWN ? initial : hardened;
                    ctx.assertTrue(world.getBlockState(pos) == expected, "neighbor " + face + " sealed=" + sealed + " expected " + expected);
                    world.setBlockState(neighbor, Blocks.AIR.getDefaultState());
                    world.setBlockState(pos, Blocks.AIR.getDefaultState());
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void twoPowderColorsHardenAtTheTouchedFaces(TestContext ctx) {
        var pos = ctx.getAbsolutePos(new BlockPos(1, 12, 1));
        var world = ctx.getWorld();
        for (var side : Direction.values()) {
            var red = half(Blocks.RED_CONCRETE_POWDER, side);
            var other = side.getOpposite();
            var blue = half(Blocks.BLUE_CONCRETE_POWDER, other);
            pair(world, pos, side, red, blue);
            if (side != Direction.DOWN) {
                world.setBlockState(pos.offset(side), Blocks.WATER.getDefaultState());
                expectSlot(ctx, pos, side, half(Blocks.RED_CONCRETE, side), blue);
                world.setBlockState(pos.offset(side), Blocks.AIR.getDefaultState());
            }
            var shared = side.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.EAST;
            world.setBlockState(pos.offset(shared), Blocks.WATER.getDefaultState());
            expectSlot(ctx, pos, side, half(Blocks.RED_CONCRETE, side), half(Blocks.BLUE_CONCRETE, other));
            world.setBlockState(pos.offset(shared), Blocks.AIR.getDefaultState());
            world.setBlockState(pos, Blocks.AIR.getDefaultState());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void itemPlacementSeesWaterBeforeItIsDisplaced(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = new BlockPos(1, 9, 1);
        var pos = ctx.getAbsolutePos(floor.up());
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        for (var water : List.of(Blocks.WATER.getDefaultState(), Fluids.FLOWING_WATER.getFlowing(3, false).getBlockState())) {
            for (boolean full : List.of(false, true)) {
                world.setBlockState(pos, water);
                var powder = full ? Blocks.LIME_CONCRETE_POWDER : half(Blocks.LIME_CONCRETE_POWDER, Direction.DOWN).getBlock();
                SlabeeTestUtil.placeItemOn(ctx, powder, floor, Direction.UP, new Vec3d(.5, 1, .5));
                var expected = full ? Blocks.LIME_CONCRETE.getDefaultState() : half(Blocks.LIME_CONCRETE, Direction.DOWN)
                        .with(Properties.WATERLOGGED, water.getFluidState().isStill());
                ctx.assertTrue(world.getBlockState(pos) == expected, "wet placement expected " + expected + " got " + world.getBlockState(pos));
            }
        }
        for (var side : List.of(Direction.UP, Direction.WEST)) {
            var wood = half(Blocks.OAK_PLANKS, side.getOpposite());
            world.setBlockState(pos, wood.with(Properties.WATERLOGGED, true));
            SlabeeTestUtil.placeItemOn(ctx, half(Blocks.LIME_CONCRETE_POWDER, side).getBlock(), floor.up(), side, new Vec3d(.5, .5, .5));
            expectSlot(ctx, pos, side, half(Blocks.LIME_CONCRETE, side), wood);
        }
        ctx.complete();
    }

    private static void expectSlot(TestContext ctx, BlockPos pos, Direction side, BlockState state, BlockState partner) {
        var cell = ComponentLookup.resolve(ctx.getWorld(), pos).orElseThrow(() -> new AssertionError("missing " + state + " at " + pos));
        ctx.assertTrue(cell.isDouble() == (partner != null), "wrong number of halves at " + pos);
        for (var ref : cell.components()) {
            var expected = ref.side() == side ? state : partner;
            ctx.assertTrue(ref.state() == expected, "slot " + ref.side() + " expected " + expected + " got " + ref.state());
        }
    }
}
