package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.google.gson.JsonObject;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.List;

final class A1Columns {
    private A1Columns() {}
    static final List<B4Fixtures.Fixture> FIXTURES = List.of(
            fixture("vanilla"), fixture("single"), fixture("horizontal"), fixture("mixed"));

    private static B4Fixtures.Fixture fixture(String name) {
        return new B4Fixtures.Fixture(name, B4Fixtures.Kind.BUBBLE, 8, 8, "高さ8の水柱64本");
    }

    static int build(ServerWorld world, int y, B4Fixtures.Fixture fixture, int x, int z) {
        for (int dx = -1; dx <= fixture.width(); dx++) {
            for (int dz = -1; dz <= fixture.depth(); dz++) {
                var root = new BlockPos(x + dx, y, z + dz);
                boolean wall = dx < 0 || dz < 0 || dx == fixture.width() || dz == fixture.depth();
                if (!wall) {
                    switch (fixture.name()) {
                        case "vanilla" -> world.setBlockState(root, Blocks.SOUL_SAND.getDefaultState());
                        case "single" -> world.setBlockState(root, ModBlocks.SOUL_SAND_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
                        case "horizontal" -> SceneBuilder.placeDouble(world, root, ModBlocks.SOUL_SAND_SLAB, Blocks.STONE_SLAB);
                        case "mixed" -> SceneBuilder.placeDoubleVertical(world, root, (dx & 1) == 0 ? "x" : "z",
                                ModBlocks.SOUL_SAND_VERTICAL_SLAB, ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB);
                        default -> throw new IllegalArgumentException(fixture.name());
                    }
                }
                for (int h = 1; h <= 8; h++) world.setBlockState(root.up(h),
                        (wall ? Blocks.GLASS : Blocks.WATER).getDefaultState(), Block.FORCE_STATE);
                if (!wall) BubbleColumnBlock.update(world, root.up(), world.getBlockState(root));
            }
        }
        return fixture.count();
    }

    // 両ワールドで未登録の Item を同じ初期条件に置き、実際の衝突コールバックの結果を比べる。
    static JsonObject compare(MinecraftClient client, B4Fixtures.Fixture fixture, int baseY) {
        var pos = new BlockPos(B4Fixtures.originX(fixture) + 2, baseY + 4, B4Fixtures.ORIGIN_Z + 2);
        var server = client.getServer();
        double[] authority = server.submit(() -> sample(server.getOverworld(), pos)).join();
        double[] predicted = sample(client.world, pos);
        double rise = fixture.name().equals("vanilla") ? .06 : .03;
        boolean mixed = fixture.name().equals("mixed");
        double[] expected = mixed ? new double[]{-.03, .03, .06, -.03, .03, .06}
                : new double[]{rise, rise, rise, rise, rise, rise};
        var json = new JsonObject();
        json.addProperty("samples", predicted.length);
        json.addProperty("clientEqualsServer", Arrays.equals(authority, predicted));
        boolean correct = true;
        for (int i = 0; i < expected.length; i++) correct &= Math.abs(predicted[i] - expected[i]) < 1e-8;
        json.addProperty("expectedForces", correct);
        return json;
    }

    private static double[] sample(World world, BlockPos pos) {
        double[] velocities = new double[6];
        for (int i = 0; i < 6; i++) {
            var item = EntityType.ITEM.create(world);
            boolean x = i < 3;
            var at = x ? pos : pos.east();
            double offset = (i % 3 - 1) * .25;
            item.setPosition(at.getX() + .5 + (x ? offset : 0), at.getY(), at.getZ() + .5 + (x ? 0 : offset));
            item.setVelocity(0, 0, 0);
            world.getBlockState(at).onEntityCollision(world, at, item);
            velocities[i] = item.getVelocity().y;
        }
        return velocities;
    }
}
