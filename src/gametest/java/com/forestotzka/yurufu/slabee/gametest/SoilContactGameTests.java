package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.world.RaycastContext;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class SoilContactGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(1, 12, 1);

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mudStepOutlineSnowAndEntityWidth(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (var side : Direction.values()) {
            var mud = half(Blocks.MUD, side);
            world.setBlockState(pos, mud);
            double top = side == Direction.DOWN ? .375 : .875;
            ctx.assertTrue(mud.getOutlineShape(world, pos).getMax(Direction.Axis.Y) == top
                    && mud.getCollisionShape(world, pos).getMax(Direction.Axis.Y) == top, "泥の選択枠・床 " + side);
            var snow = Blocks.SNOW.getDefaultState();
            ctx.assertTrue(snow.canPlaceAt(world, pos.up()) == side.getAxis().isVertical(), "雪の全面支持 " + side);
            if (side.getAxis().isVertical()) ctx.assertTrue(LoweredBlocks.drop(world, pos.up(), snow) == 1 - top, "泥の上の雪の高さ");
        }
        pair(world, pos, Direction.EAST, half(Blocks.MUD, Direction.EAST), half(Blocks.DIRT_PATH, Direction.WEST));
        var narrow = Box.of(Vec3d.of(pos).add(.65, .91, .5), .15, .02, .15);
        var wide = narrow.expand(.2, 0, .2);
        ctx.assertTrue(!world.getBlockCollisions(null, narrow).iterator().hasNext()
                && world.getBlockCollisions(null, wide).iterator().hasNext(), "幅広い足だけが道の段差に掛かる");
        for (var type : java.util.List.of(EntityType.CHICKEN, EntityType.COW)) {
            var mob = type.create(world);
            mob.setPosition(pos.getX() + .75, pos.getY() + 1.25, pos.getZ() + .5);
            mob.move(MovementType.SELF, new Vec3d(0, -.75, 0));
            double y = type == EntityType.CHICKEN ? .875 : .9375;
            ctx.assertTrue(Math.abs(mob.getY() - pos.getY() - y) < .00001, "足幅ごとの実際の着地 " + type);
        }
        var shape = world.getBlockState(pos).getOutlineShape(world, pos);
        ctx.assertTrue(!shape.getBoundingBoxes().stream().anyMatch(b -> b.contains(.75, .9, .5))
                && shape.getBoundingBoxes().stream().anyMatch(b -> b.contains(.25, .9, .5)), "縦ペアの選択枠");
        pair(world, pos, Direction.DOWN, half(Blocks.MUD, Direction.DOWN), half(Blocks.SOUL_SAND, Direction.UP));
        var seam = Box.of(Vec3d.of(pos).add(.5, .45, .5), .1, .02, .1);
        ctx.assertTrue(world.getBlockCollisions(null, seam).iterator().hasNext(), "覆われた泥の内部には隙間がない");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void snowTouchesExposedMudInPairs(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var snow = Blocks.SNOW.getDefaultState();
        for (var side : java.util.List.of(Direction.EAST, Direction.SOUTH, Direction.UP)) {
            pair(world, pos, side, half(Blocks.MUD, side), half(Blocks.MUD, side.getOpposite()));
            ctx.assertTrue(snow.canPlaceAt(world, pos.up()), "雪を両側の泥が支える");
            world.setBlockState(pos.up(), snow);
            Vec3d start = Vec3d.of(pos).add(-.2, .94, .5);
            BlockHitResult hit = world.raycast(new RaycastContext(start, start.add(.6, 0, 0),
                    RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
            ctx.assertTrue(hit.getBlockPos().equals(pos.up()) && LoweredBlocks.drop(world, pos.up(), snow) == .125,
                    "雪は泥の面で選択できる " + side);
            world.removeBlock(pos.up(), false);
        }
        pair(world, pos, Direction.EAST, half(Blocks.MUD, Direction.EAST), half(Blocks.STONE, Direction.WEST));
        ctx.assertTrue(LoweredBlocks.drop(world, pos.up(), snow) == 0, "石の相方が雪を支える");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void hayFallUsesOneSupportingHalf(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var hay = Blocks.HAY_BLOCK.getDefaultState();
        float soft = damage(ctx, pos, hay, .5, 1);
        float hard = damage(ctx, pos, Blocks.STONE.getDefaultState(), .5, 1);
        ctx.assertTrue(soft > 0 && soft < hard, "バニラ対照の落下量");
        for (Direction side : Direction.values()) {
            var single = half(Blocks.HAY_BLOCK, side);
            ctx.assertTrue(damage(ctx, pos, single, .5, side == Direction.DOWN ? .5 : 1) == soft, "単体の干し草 " + side);
        }
        pair(world, pos, Direction.EAST, half(Blocks.HAY_BLOCK, Direction.EAST), half(Blocks.STONE, Direction.WEST));
        var mixed = world.getBlockState(pos);
        ctx.assertTrue(damage(ctx, pos, mixed, .49, 1) == hard && damage(ctx, pos, mixed, .5, 1) == soft
                && damage(ctx, pos, mixed, .51, 1) == soft, "足が両側に掛かっても軽減は一度");
        ctx.complete();
    }

    private static float damage(TestContext ctx, BlockPos pos, BlockState floor, double x, double height) {
        var world = ctx.getWorld();
        world.setBlockState(pos, floor);
        var cow = EntityType.COW.create(world);
        cow.setPosition(pos.getX() + x, pos.getY() + height, pos.getZ() + .5);
        float before = cow.getHealth();
        floor.getBlock().onLandedUpon(world, floor, pos, cow, 12);
        return before - cow.getHealth();
    }
}
