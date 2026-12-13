package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.component.type.PotionContentsComponent;
import net.minecraft.item.*;
import net.minecraft.potion.Potions;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.*;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.event.GameEvent;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class SoilConversionGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(1, 15, 1);
    private static final String BATCH = "soil_conversion";

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void bottlesConvertOnlyTheHitAndExchangeOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var events = listen(ctx, BED);
        for (var side : Direction.values()) for (var material : List.of(Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.GRASS_BLOCK)) {
            var partner = half(Blocks.STONE, side.getOpposite());
            pair(world, pos, side, half(material, side), partner);
            var face = side == Direction.DOWN ? Direction.WEST : side;
            var point = Vec3d.ofCenter(pos).add(Vec3d.of(side.getVector()).multiply(.4));
            var hit = new BlockHitResult(point, face, pos, false);
            var stack = PotionContentsComponent.createStack(Items.POTION, Potions.WATER);
            player.setStackInHand(Hand.MAIN_HAND, stack);
            events.clear();
            var result = stack.useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND, hit));
            boolean valid = material.getDefaultState().isIn(BlockTags.CONVERTABLE_TO_MUD);
            ctx.assertTrue(result.isAccepted() == valid && player.getMainHandStack().isOf(valid ? Items.GLASS_BOTTLE : Items.POTION),
                    "瓶・消費・タグ " + side + "/" + material);
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            ctx.assertTrue(cell.selectByHit(hit).sourceBlock() == (valid ? Blocks.MUD : material)
                    && cell.partnerOf(cell.selectByHit(hit)).orElseThrow().state() == partner, "狙った側のみ泥");
            ctx.assertTrue(events.equals(valid ? List.of(GameEvent.FLUID_PLACE) : List.of()), "瓶の通知 " + events);
        }
        var wet = half(Blocks.DIRT, Direction.UP).with(Properties.WATERLOGGED, true);
        for (var potion : List.of(Potions.AWKWARD, Potions.WATER)) {
            for (var face : List.of(Direction.DOWN, Direction.UP)) {
                world.setBlockState(pos, wet);
                var stack = PotionContentsComponent.createStack(Items.POTION, potion);
                player.setStackInHand(Hand.MAIN_HAND, stack);
                stack.useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND, new BlockHitResult(Vec3d.ofCenter(pos), face, pos, false)));
                expectState(ctx, BED, potion == Potions.WATER && face == Direction.UP
                        ? half(Blocks.MUD, Direction.UP).with(Properties.WATERLOGGED, true) : wet);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void dispenserPoursOntoFacingHalf(TestContext ctx) {
        var pos = ctx.getAbsolutePos(BED);
        var world = ctx.getWorld();
        for (boolean eligible : List.of(true, false)) {
            var bed = eligible ? pos : pos.up(3);
            pair(world, bed, Direction.WEST, half(eligible ? Blocks.DIRT : Blocks.STONE, Direction.WEST), half(Blocks.DIRT, Direction.EAST));
            var dispenser = bed.west();
            world.setBlockState(dispenser, Blocks.DISPENSER.getDefaultState().with(DispenserBlock.FACING, Direction.EAST));
            ((DispenserBlockEntity)world.getBlockEntity(dispenser)).setStack(0, PotionContentsComponent.createStack(Items.POTION, Potions.WATER));
            world.setBlockState(dispenser.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        ctx.waitAndRun(6, () -> {
            var inventory = (DispenserBlockEntity)world.getBlockEntity(pos.west());
            ctx.assertTrue(inventory.getStack(0).isOf(Items.GLASS_BOTTLE), "ディスペンサーに空瓶が1本");
            ctx.assertTrue(ComponentLookup.get(world, pos, ComponentLocation.NEGATIVE).orElseThrow().sourceBlock() == Blocks.MUD
                    && ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow().sourceBlock() == Blocks.DIRT, "正面だけ泥");
            ctx.assertTrue(ComponentLookup.get(world, pos.up(3), ComponentLocation.POSITIVE).orElseThrow().sourceBlock() == Blocks.DIRT,
                    "石の裏にある土を変えない");
            ctx.complete();
        });
    }

    private static BlockState stalactite(ServerWorld world, BlockPos source) {
        world.setBlockState(source.down(), Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
        var spike = Blocks.POINTED_DRIPSTONE.getDefaultState().with(Properties.VERTICAL_DIRECTION, Direction.DOWN);
        world.setBlockState(source.down(2), spike, Block.FORCE_STATE);
        return spike;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void dripstoneFollowsTheUndersideAndVanillaRoll(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var spike = stalactite(world, pos);
        var events = listen(ctx, BED);
        for (Direction side : Direction.values()) {
            var other = side.getOpposite();
            pair(world, pos, side, half(Blocks.MUD, side), half(Blocks.STONE, other));
            Vec3d offset = spike.getModelOffset(world, pos.down(2));
            var cell = ComponentLookup.resolve(world, pos).orElseThrow();
            var selected = cell.selectByPoint(Vec3d.ofBottomCenter(pos).add(offset.x, 0, offset.z));
            boolean drains = selected.sourceBlock() == Blocks.MUD;
            events.clear();
            PointedDripstoneBlock.dripTick(spike, world, pos.down(2), .18F);
            ctx.assertTrue(events.isEmpty(), "水の抽選閾値を超えた");
            PointedDripstoneBlock.dripTick(spike, world, pos.down(2), 0F);
            var now = ComponentLookup.resolve(world, pos).orElseThrow();
            ctx.assertTrue(now.get(selected.location()).orElseThrow().sourceBlock() == (drains ? Blocks.CLAY : Blocks.STONE)
                    && now.partnerOf(now.get(selected.location()).orElseThrow()).orElseThrow().state() == cell.partnerOf(selected).orElseThrow().state(),
                    "鍾乳石の真上の下面だけ粘土 " + side);
            ctx.assertTrue(events.equals(drains ? List.of(GameEvent.BLOCK_CHANGE) : List.of()), "泥の変換イベント " + events);
        }
        for (Direction side : List.of(Direction.UP, Direction.DOWN)) {
            var mud = half(Blocks.MUD, side).with(Properties.WATERLOGGED, true);
            world.setBlockState(pos, mud);
            PointedDripstoneBlock.dripTick(spike, world, pos.down(2), 0F);
            expectState(ctx, BED, side == Direction.DOWN ? half(Blocks.CLAY, side).with(Properties.WATERLOGGED, true) : mud);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void dripstoneNeedsConnectedCeilingValidTipAndCoolDimension(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var spike = stalactite(world, pos);
        var mud = half(Blocks.MUD, Direction.DOWN);
        world.setBlockState(pos, mud);
        world.setBlockState(pos.down(), half(Blocks.STONE, Direction.DOWN));
        PointedDripstoneBlock.dripTick(spike, world, pos.down(2), 0F);
        expectState(ctx, BED, mud);
        pair(world, pos.down(), Direction.UP, half(Blocks.MUD, Direction.UP), half(Blocks.STONE, Direction.DOWN));
        PointedDripstoneBlock.dripTick(spike, world, pos.down(2), 0F);
        expectState(ctx, BED, mud);
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        var noTip = spike.with(Properties.THICKNESS, net.minecraft.block.enums.Thickness.BASE);
        world.setBlockState(pos.down(2), noTip, Block.FORCE_STATE);
        PointedDripstoneBlock.dripTick(noTip, world, pos.down(2), 0F);
        expectState(ctx, BED, mud);
        world.setBlockState(pos.down(3), spike, Block.FORCE_STATE);
        PointedDripstoneBlock.dripTick(noTip, world, pos.down(2), 0F);
        expectState(ctx, BED, half(Blocks.CLAY, Direction.DOWN));

        var nether = world.getServer().getWorld(World.NETHER);
        var remote = new BlockPos(pos.getX(), 170, pos.getZ());
        var drySpike = stalactite(nether, remote);
        nether.setBlockState(remote, mud);
        PointedDripstoneBlock.dripTick(drySpike, nether, remote.down(2), 0F);
        ctx.assertTrue(nether.getBlockState(remote) == mud, "超高温では泥の水が滴らない");
        for (int y = 0; y <= 2; y++) nether.removeBlock(remote.down(y), false);
        ctx.complete();
    }
}
