package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.FillBiomeCommand;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;
import net.minecraft.world.LightType;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.biome.BiomeKeys;

import java.util.List;

public class LoweredCoverGameTests implements FabricGameTest {
    private static final String BATCH = "lowered_covers";
    private static final BlockPos FLOOR = new BlockPos(2, 16, 2);
    private static final Vec3d TOP = new Vec3d(.5, .5, .5);

    private static BlockState snow(int layers) {
        return Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, layers);
    }

    private static void topHit(TestContext ctx, BlockPos floor, BlockPos owner, double height) {
        var point = Vec3d.of(floor).add(.5, height, .5);
        var hit = ctx.getWorld().raycast(new RaycastContext(point.add(0, 2, 0), point.add(0, -1, 0),
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
        ctx.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(owner)
                && hit.getPos().squaredDistanceTo(point) < 1e-10, "選択 " + hit.getBlockPos() + " " + hit.getPos() + " expected " + owner + " " + point
                + " floor " + ctx.getWorld().getBlockState(floor) + " cover " + ctx.getWorld().getBlockState(owner));
    }

    private static void stand(TestContext ctx, BlockPos floor, double height) {
        var world = ctx.getWorld();
        var item = EntityType.ITEM.create(world);
        item.setPosition(floor.getX() + .5, floor.getY() + height + 1.5, floor.getZ() + .5);
        item.move(MovementType.SELF, new Vec3d(0, -2, 0));
        ctx.assertTrue(Math.abs(item.getY() - floor.getY() - height) < 1e-6, "足の高さ " + item.getY() + " expected " + (floor.getY() + height));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void handPlacedLayersKeepTheirOwnerAndWalkingHeight(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR);
        ctx.setBlockState(FLOOR, Blocks.STONE_SLAB);
        for (int n = 1; n <= 10; n++) {
            int below = (n - 1) / 8;
            var owner = floor.up(1 + below);
            var target = n == 1 ? FLOOR : FLOOR.up(1 + (n - 2) / 8);
            SlabeeTestUtil.placeItemOn(ctx, Blocks.SNOW, target, Direction.UP, TOP);
            ctx.assertTrue(world.getBlockState(owner) == snow((n - 1) % 8 + 1), "手置きの雪 " + n);
            topHit(ctx, floor, owner, .5 + n / 8.0);
            // A single extra layer is collisionless; the eight layers below support the feet.
            stand(ctx, floor, .5 + (n == 9 ? 7 : n - 1) / 8.0);
        }
        ctx.assertTrue(LoweredBlocks.redrawHeight(world, floor, Blocks.STONE_SLAB.getDefaultState(),
                Blocks.STONE.getDefaultState()) == 2, "床変更で次の保存セルも再描画");
        world.setBlockState(floor, Blocks.STONE.getDefaultState());
        topHit(ctx, floor, floor.up(2), 2.25);
        stand(ctx, floor, 2.125);
        world.removeBlock(floor, false);
        ctx.assertTrue(world.isAir(floor.up()) && world.isAir(floor.up(2)), "床を外すと雪も外れる");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void carpetUsesStonePathAndFarmlandSurfaces(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR);
        for (Block base : List.of(Blocks.STONE_SLAB, ModBlocks.DIRT_PATH_SLAB, ModBlocks.FARMLAND_SLAB, Blocks.STONE)) {
            world.setBlockState(floor, base.getDefaultState());
            var surface = world.getBlockState(floor).getOutlineShape(world, floor).getMax(Direction.Axis.Y);
            for (Block carpet : List.of(Blocks.RED_CARPET, Blocks.BLUE_CARPET, Blocks.MOSS_CARPET)) {
                SlabeeTestUtil.placeItemOn(ctx, carpet, FLOOR, Direction.UP, TOP);
                ctx.expectBlock(carpet, FLOOR.up());
                topHit(ctx, floor, floor.up(), surface + 1 / 16.0);
                stand(ctx, floor, surface + 1 / 16.0);
                world.removeBlock(floor.up(), false);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void smallEntityFindsOnlyTheShiftedCollision(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR);
        var origin = Vec3d.of(floor);
        ctx.setBlockState(FLOOR, Blocks.STONE_SLAB);
        for (int n : List.of(1, 4, 5, 8)) {
            ctx.setBlockState(FLOOR.up(), snow(n));
            double top = .5 + (n - 1) / 8.0;
            var low = new Box(.2, .51, .2, .8, .60, .8).offset(origin);
            var wide = new Box(.2, .51, .2, .8, 1.3, .8).offset(origin);
            var above = new Box(.2, top + .01, .2, .8, top + .4, .8).offset(origin);
            for (Box box : List.of(low, wide, above)) {
                int count = 0;
                for (var ignored : world.getBlockCollisions(null, box)) count++;
                ctx.assertTrue(count == ((box == above || n == 1) ? 0 : 1), "衝突の重複または元の高さの床 " + n + " " + box + " " + count);
            }
        }
        // A tiny mob inside the floor's cell blocks placement of a second snow layer.
        var bee = ctx.spawnEntity(EntityType.BEE, FLOOR.up());
        bee.setBaby(true);
        bee.setPosition(origin.x + .5, origin.y + .5, origin.z + .5);
        ctx.setBlockState(FLOOR.up(), snow(1));
        ctx.assertFalse(world.canPlace(snow(2), floor.up(), ShapeContext.absent()), "実際の雪に重なる設置");
        bee.setPosition(origin.x + .5, origin.y + 1, origin.z + .5);
        ctx.assertTrue(world.canPlace(snow(2), floor.up(), ShapeContext.absent()), "元の高さにいるだけなら設置できる");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void snowSupportTagsAndGrassSurvival(TestContext ctx) {
        var floor = ctx.getAbsolutePos(FLOOR);
        var world = ctx.getWorld();
        for (Block base : List.of(ModBlocks.ICE_SLAB, ModBlocks.PACKED_ICE_SLAB, ModBlocks.FARMLAND_SLAB,
                ModBlocks.DIRT_PATH_SLAB, ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.SOUL_SAND_SLAB, ModBlocks.MUD_SLAB)) {
            world.setBlockState(floor, base.getDefaultState());
            boolean allowed = base == ModBlocks.SOUL_SAND_SLAB || base == ModBlocks.MUD_SLAB;
            ctx.assertTrue(snow(1).canPlaceAt(world, floor.up()) == allowed, "雪の支持 " + base);
        }
        var full = floor.east(2);
        for (int n : List.of(1, 4, 8)) {
            world.setBlockState(full, Blocks.GRASS_BLOCK.getDefaultState());
            world.setBlockState(floor, ModBlocks.GRASS_SLAB.getDefaultState());
            for (BlockPos p : List.of(full, floor)) {
                world.setBlockState(p.up(), snow(n));
                ctx.assertTrue(world.getBlockState(p).get(Properties.SNOWY), "雪化粧 " + n);
                world.getBlockState(p).randomTick(world, p, world.random);
            }
            ctx.assertTrue(world.getBlockState(full).isOf(Blocks.DIRT) == world.getBlockState(floor).isOf(ModBlocks.DIRT_SLAB),
                    "雪の下の草の生存をバニラと照合 " + n);
            world.removeBlock(full.up(), false);
            world.removeBlock(floor.up(), false);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void naturalSnowHonorsRuleAndRaisesFeet(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(FLOOR.up(14));
        var full = pos.east(2);
        var oldBiome = world.getBiome(pos);
        var cold = world.getRegistryManager().get(RegistryKeys.BIOME).entryOf(BiomeKeys.SNOWY_PLAINS);
        var rule = world.getGameRules().get(GameRules.SNOW_ACCUMULATION_HEIGHT);
        int previous = rule.get();
        float rain = world.getRainGradient(1);
        var cow = EntityType.COW.create(world);
        var min = pos.add(-8, -8, -8);
        var max = pos.add(8, 8, 8);
        try {
            FillBiomeCommand.fillBiome(world, min, max, cold);
            world.setRainGradient(1);
            world.setBlockState(pos, Blocks.STONE_SLAB.getDefaultState());
            world.setBlockState(full, Blocks.STONE.getDefaultState());
            cow.setPosition(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
            world.spawnEntity(cow);
            for (int limit : List.of(0, 1, 8)) {
                rule.set(limit, world.getServer());
                for (int i = 0; i < 8; i++) {
                    world.tickIceAndSnow(full);
                    world.tickIceAndSnow(pos);
                }
                var expected = limit == 0 ? Blocks.AIR.getDefaultState() : snow(limit);
                ctx.assertTrue(world.getBlockState(pos.up()) == expected && world.getBlockState(full.up()) == expected,
                        "自然降雪・上限 " + limit + " actual " + world.getBlockState(pos.up()) + "/" + world.getBlockState(full.up()));
            }
            ctx.assertTrue(Math.abs(cow.getY() - pos.getY() - 1.375) < 1e-6, "自然積雪で牛を7/8押し上げる");
        } finally {
            cow.discard();
            rule.set(previous, world.getServer());
            world.setRainGradient(rain);
            FillBiomeCommand.fillBiome(world, min, max, oldBiome);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void sideHitAcrossTheCellBoundaryAndExposedNeighbor(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR);
        var owner = floor.up();
        world.setBlockState(floor, Blocks.STONE_SLAB.getDefaultState());
        world.setBlockState(owner, snow(5));
        for (double y : List.of(.3, .6, 1.05, 1.2)) {
            var point = Vec3d.of(floor).add(0, y, .5);
            var hit = world.raycast(new RaycastContext(point.add(-.5, 0, 0), point.add(.75, 0, 0),
                    RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
            if (y > 1.125) ctx.assertTrue(hit.getType() == HitResult.Type.MISS, "元の高さの雪は選べない");
            else ctx.assertTrue(hit.getBlockPos().equals(y < .5 ? floor : owner)
                    && hit.getPos().squaredDistanceTo(point) < 1e-10, "床側・保存マス側から同じ雪を選択 " + y);
        }
        world.setBlockState(owner, snow(8));
        var adjacent = owner.east();
        world.setBlockState(adjacent, Blocks.STONE.getDefaultState());
        ctx.assertTrue(Block.shouldDrawSide(world.getBlockState(adjacent), world, adjacent, Direction.WEST, owner),
                "8層の隣の石には半マスの露出面がある");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void savedSnowStackRecoversItsSurfaceAcrossSections(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(FLOOR.east(2304)));
        var floor = chunk.getBlockPos(8, 15, 8);
        world.setBlockState(floor, ModBlocks.GRASS_SLAB.getDefaultState());
        world.setBlockState(floor.up(), snow(8));
        world.setBlockState(floor.up(2), snow(4));
        var unload = new ReplacementProbe(world, floor, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(unload.chunkUnloads > 0 && !world.isChunkLoaded(floor), "アンロード待ち"))
                .createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true))
                .createAndAdd(() -> ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "再読込待ち"))
                .createAndAddReported(() -> {
                    try (unload) {
                        ctx.assertTrue(world.getBlockState(floor).get(Properties.SNOWY), "草の雪化粧を復元");
                        topHit(ctx, floor, floor.up(2), 2);
                        stand(ctx, floor, 1.875);
                        world.removeBlock(floor.up(), false);
                        ctx.assertTrue(!world.getBlockState(floor).get(Properties.SNOWY) && world.isAir(floor.up(2)),
                                "隣のセクションの雪を外すと雪化粧と上の雪が消える");
                        world.removeBlock(floor, false);
                    } finally {
                        world.setChunkForced(chunk.x, chunk.z, false);
                    }
                }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void litSnowMeltsAndClearsTheSnowyTop(TestContext ctx) {
        var pos = ctx.getAbsolutePos(FLOOR);
        var world = ctx.getWorld();
        world.setBlockState(pos, ModBlocks.PODZOL_SLAB.getDefaultState());
        world.setBlockState(pos.up(), snow(4));
        world.setBlockState(pos.up().east(), Blocks.GLOWSTONE.getDefaultState());
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(world.getLightLevel(LightType.BLOCK, pos.up()) >= 12, "照明待ち"))
                .createAndAddReported(() -> {
                    world.getBlockState(pos.up()).randomTick(world, pos.up(), world.random);
                    ctx.assertTrue(world.isAir(pos.up()) && !world.getBlockState(pos).get(Properties.SNOWY), "融雪で雪化粧も解除");
                }).completeIfSuccessful();
    }
}
