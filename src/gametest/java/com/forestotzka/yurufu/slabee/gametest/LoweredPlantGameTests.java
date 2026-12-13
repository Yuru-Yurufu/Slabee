package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.BoneMealItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.gen.feature.Feature;
import net.minecraft.world.gen.feature.SimpleBlockFeatureConfig;
import net.minecraft.world.gen.stateprovider.BlockStateProvider;

import java.util.List;

public class LoweredPlantGameTests implements FabricGameTest {
    private static final BlockPos FLOOR = new BlockPos(2, 3, 2);
    private static final BlockState BOTTOM = ModBlocks.GRASS_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.BOTTOM);
    private static final BlockState TOP = BOTTOM.with(Properties.SLAB_TYPE, SlabType.TOP);

    private static BlockPos setup(TestContext ctx, Block plant) {
        ctx.setBlockState(FLOOR, BOTTOM);
        ctx.setBlockState(FLOOR.up(), plant);
        return ctx.getAbsolutePos(FLOOR);
    }

    private static BlockHitResult cast(ServerWorld world, Vec3d from, Vec3d to) {
        return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
    }

    private static Box flowerBox(ServerWorld world, BlockPos pos) {
        return world.getBlockState(pos).getOutlineShape(world, pos).getBoundingBox().offset(pos).offset(0, -0.5, 0);
    }

    private static void hit(TestContext ctx, Vec3d from, Vec3d to, BlockPos owner, Vec3d point) {
        BlockHitResult result = cast(ctx.getWorld(), from, to);
        ctx.assertTrue(result.getType() == HitResult.Type.BLOCK && result.getBlockPos().equals(owner)
                && result.getPos().squaredDistanceTo(point) < 1e-10, "狙った位置 " + owner + " " + point + " 実際 " + result);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void horizontalVerticalAndDiagonalHits(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos floor = setup(ctx, Blocks.POPPY);
        BlockPos plant = floor.up();
        Box box = flowerBox(world, plant);
        Vec3d center = box.getCenter();
        Vec3d low = new Vec3d(center.x, floor.getY() + 0.75, center.z);
        hit(ctx, low.add(0, 0, -1.5), low.add(0, 0, 1.5), plant, new Vec3d(low.x, low.y, box.minZ));
        Vec3d top = new Vec3d(center.x, box.maxY, center.z);
        hit(ctx, top.add(0, 1.5, 0), top.add(0, -1.5, 0), plant, top);
        hit(ctx, top.add(0.3, 1.5, 0), top.add(-0.3, -1.5, 0), plant, top);
        hit(ctx, low.add(0, -1.25, 0), low.add(0, 1, 0), floor, new Vec3d(low.x, floor.getY(), low.z));
        Vec3d corner = Vec3d.of(floor).add(0.02, 0.5, 0.02);
        hit(ctx, corner.add(0, 2, 0), corner.add(0, -0.4, 0), floor, corner);
        Vec3d oldTop = top.add(0, 0.25, 0);
        ctx.assertTrue(cast(world, oldTop.add(0, 0, -1), oldTop.add(0, 0, 1)).getType() == HitResult.Type.MISS, "元の高さには当たらない");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void nearestSlabOrFlowerWins(TestContext ctx) {
        BlockPos floor = setup(ctx, Blocks.DANDELION);
        BlockPos wall = floor.north();
        ctx.getWorld().setBlockState(wall, Blocks.STONE_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.TOP));
        Box box = flowerBox(ctx.getWorld(), floor.up());
        Vec3d near = new Vec3d(box.getCenter().x, floor.getY() + 0.75, floor.getZ() - 1.5);
        Vec3d far = near.add(0, 0, 3);
        hit(ctx, near, far, wall, new Vec3d(near.x, near.y, wall.getZ()));
        hit(ctx, far, near, floor.up(), new Vec3d(near.x, near.y, box.maxZ));
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void plantsPlacementAndVegetationFeature(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        ctx.setBlockState(FLOOR, BOTTOM);
        BlockPos owner = ctx.getAbsolutePos(FLOOR.up());
        for (Block block : List.of(Blocks.SHORT_GRASS, Blocks.POPPY, Blocks.PINK_PETALS, Blocks.TALL_GRASS, Blocks.ROSE_BUSH, Blocks.PITCHER_PLANT)) {
            SlabeeTestUtil.placeItemOn(ctx, block, FLOOR, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
            ctx.expectBlock(block, FLOOR.up());
            ctx.assertTrue(LoweredPlants.lowered(world, owner, world.getBlockState(owner)), "設置位置 " + block);
            world.removeBlock(owner, false);
        }
        for (BlockState state : List.of(Blocks.FLOWERING_AZALEA.getDefaultState(), Blocks.MANGROVE_PROPAGULE.getDefaultState(),
                ForeignFlower.FLOWER.getDefaultState().with(Properties.LIT, true))) {
            ctx.assertFalse(state.canPlaceAt(world, owner), "置けない植物 " + state);
            boolean generated = Feature.SIMPLE_BLOCK.generateIfValid(new SimpleBlockFeatureConfig(BlockStateProvider.of(state)), world,
                    world.getChunkManager().getChunkGenerator(), Random.create(19), owner);
            ctx.assertFalse(generated || LoweredPlants.lowered(world, owner, state), "骨粉の植生生成でも対象外 " + state);
        }
        for (Block banned : List.of(Blocks.FLOWERING_AZALEA, Blocks.MANGROVE_PROPAGULE)) {
            SlabeeTestUtil.placeItemOn(ctx, banned, FLOOR, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
            ctx.expectBlock(Blocks.AIR, FLOOR.up());
        }
        BlockState foreign = ForeignFlower.FLOWER.getDefaultState().with(Properties.LIT, false);
        ctx.assertTrue(foreign.canPlaceAt(world, owner) && LoweredPlants.lowered(world, owner, foreign), "他 MOD の衝突のない花");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void ordinaryAndOtherSlabFloors(TestContext ctx) {
        BlockPos owner = ctx.getAbsolutePos(FLOOR.up());
        for (BlockState state : List.of(Blocks.GRASS_BLOCK.getDefaultState(), TOP, ModBlocks.GRASS_VERTICAL_SLAB.getDefaultState())) {
            ctx.setBlockState(FLOOR, state);
            checkOrdinaryFloor(ctx, owner);
        }
        SlabeeTestUtil.placeDouble(ctx, FLOOR, ModBlocks.GRASS_SLAB, Blocks.OAK_SLAB);
        checkOrdinaryFloor(ctx, owner);
        ComponentRefGameTests.placeVerticalDouble(ctx, FLOOR, ModBlocks.GRASS_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.Z);
        checkOrdinaryFloor(ctx, owner);
        ctx.assertFalse(LoweredPlants.floor(Blocks.STONE_SLAB.getDefaultState()), "石の下付きハーフ");
        ctx.complete();
    }

    private static void checkOrdinaryFloor(TestContext ctx, BlockPos owner) {
        ServerWorld world = ctx.getWorld();
        for (Block block : List.of(Blocks.FLOWERING_AZALEA, Blocks.MANGROVE_PROPAGULE, Blocks.POPPY)) {
            BlockState plant = block.getDefaultState();
            ctx.assertTrue(plant.canPlaceAt(world, owner) && !LoweredPlants.lowered(world, owner, plant), "元の設置条件と高さ " + block);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void boneMealGrowsAcrossSectionBoundary(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos base = ctx.getAbsolutePos(FLOOR);
        BlockPos floor = base.withY((base.getY() & ~15) + 14);
        BlockPos root = floor.up();
        BlockPos crown = root.up();
        try {
            world.setBlockState(floor, BOTTOM);
            world.setBlockState(root, Blocks.SHORT_GRASS.getDefaultState());
            ctx.assertTrue(BoneMealItem.useOnFertilizable(new ItemStack(Items.BONE_MEAL), world, root), "短い草に骨粉");
            for (BlockPos owner : List.of(root, crown)) {
                var state = world.getBlockState(owner);
                ctx.assertTrue(state.isOf(Blocks.TALL_GRASS) && state.get(Properties.DOUBLE_BLOCK_HALF)
                        == (owner.equals(root) ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER), "上下とも通常の保存状態");
                Box box = flowerBox(world, owner);
                Vec3d middle = new Vec3d(box.getCenter().x, owner.getY() - 0.25, box.getCenter().z);
                hit(ctx, middle.add(0, 0, -1.5), middle.add(0, 0, 1.5), owner, new Vec3d(middle.x, middle.y, box.minZ));
            }
            ctx.assertTrue(LoweredPlants.redrawHeight(world, floor, BOTTOM, Blocks.GRASS_BLOCK.getDefaultState()) == 2
                    && LoweredPlants.redrawHeight(world, floor, Blocks.GRASS_BLOCK.getDefaultState(), BOTTOM) == 2
                    && LoweredPlants.redrawHeight(world, floor, BOTTOM, BOTTOM) == 0, "床の切替時だけ上の描画セクションを追加更新");
            world.setBlockState(floor, Blocks.GRASS_BLOCK.getDefaultState());
            ctx.assertFalse(LoweredPlants.lowered(world, crown, world.getBlockState(crown)), "床だけ替えると上半分も戻る");
            world.setBlockState(floor, BOTTOM);
            ctx.assertTrue(LoweredPlants.lowered(world, crown, world.getBlockState(crown)), "境界の上半分も再び下がる");
        } finally {
            for (BlockPos pos : List.of(crown, root, floor)) {
                world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.FORCE_STATE | Block.SKIP_DROPS);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void flowerAndSupportBreakSeparately(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos floor = setup(ctx, Blocks.POPPY);
        BlockPos owner = floor.up();
        Vec3d center = flowerBox(world, owner).getCenter();
        BlockHitResult result = cast(world, center.add(0, 0, -1.5), center.add(0, 0, 1.5));
        ctx.createMockCreativeServerPlayerInWorld().interactionManager.tryBreakBlock(result.getBlockPos());
        ctx.expectBlock(ModBlocks.GRASS_SLAB, FLOOR);
        ctx.expectBlock(Blocks.AIR, FLOOR.up());
        world.setBlockState(owner, Blocks.POPPY.getDefaultState());
        world.breakBlock(floor, false);
        ctx.expectBlock(Blocks.AIR, FLOOR.up());
        int drops = world.getEntitiesByClass(ItemEntity.class, new Box(owner).expand(1), item -> item.getStack().isOf(Items.POPPY))
                .stream().mapToInt(item -> item.getStack().getCount()).sum();
        ctx.assertTrue(drops == 1, "支えを壊すと花が一つ落ちる " + drops);
        ctx.setBlockState(FLOOR, BOTTOM);
        SlabeeTestUtil.placeItemOn(ctx, Blocks.ROSE_BUSH, FLOOR, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
        ctx.expectBlock(Blocks.ROSE_BUSH, FLOOR.up(2));
        world.breakBlock(floor, false);
        ctx.expectBlock(Blocks.AIR, FLOOR.up());
        ctx.expectBlock(Blocks.AIR, FLOOR.up(2));
        int tallDrops = world.getEntitiesByClass(ItemEntity.class, new Box(owner).expand(2), item -> item.getStack().isOf(Items.ROSE_BUSH))
                .stream().mapToInt(item -> item.getStack().getCount()).sum();
        ctx.assertTrue(tallDrops == 1, "背の高い花の上下が外れて一つだけ落ちる " + tallDrops);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mossAndNyliumPlantsUseTheirVisibleOutline(TestContext ctx) {
        var world = ctx.getWorld();
        BlockPos floor = ctx.getAbsolutePos(FLOOR);
        BlockPos owner = floor.up();
        for (Block bed : List.of(ModBlocks.MOSS_SLAB, ModBlocks.CRIMSON_NYLIUM_SLAB, ModBlocks.WARPED_NYLIUM_SLAB)) {
            world.setBlockState(floor, bed.getDefaultState());
            var plants = bed == ModBlocks.MOSS_SLAB
                    ? List.of(Blocks.POPPY, Blocks.PINK_PETALS, Blocks.SHORT_GRASS, Blocks.ROSE_BUSH,
                            Blocks.CRIMSON_ROOTS, Blocks.WARPED_ROOTS, Blocks.NETHER_SPROUTS)
                    : List.of(Blocks.CRIMSON_ROOTS, Blocks.WARPED_ROOTS, Blocks.NETHER_SPROUTS);
            for (Block plant : plants) {
                SlabeeTestUtil.placeItemOn(ctx, plant, FLOOR, Direction.UP, new Vec3d(.5, .5, .5));
                ctx.expectBlock(plant, FLOOR.up());
                var state = world.getBlockState(owner);
                ctx.assertTrue(LoweredBlocks.drop(world, owner, state) == .5 && state.getCollisionShape(world, owner).isEmpty(),
                        "足元まで下がり、歩行を妨げない " + bed + "/" + plant);
                Box box = flowerBox(world, owner);
                Vec3d top = new Vec3d(box.getCenter().x, box.maxY, box.getCenter().z);
                if (state.contains(Properties.DOUBLE_BLOCK_HALF)) {
                    ctx.assertTrue(LoweredPlants.lowered(world, owner.up(), world.getBlockState(owner.up())), "上段も下がる");
                } else {
                    hit(ctx, top.add(0, 1, 0), top.add(0, -.5, 0), owner, top);
                }
                world.removeBlock(owner, false);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void soilPlantExclusionsAndOtherShapes(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR);
        var owner = floor.up();
        for (Block source : List.of(Blocks.MOSS_BLOCK, Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM)) {
            var bottom = SlabeeTestUtil.half(source, Direction.DOWN);
            world.setBlockState(floor, bottom);
            Block existing = source == Blocks.MOSS_BLOCK ? Blocks.FLOWERING_AZALEA : Blocks.WARPED_FUNGUS;
            ctx.assertFalse(existing.getDefaultState().canPlaceAt(world, owner), "下げられない植生は置けない " + existing);
            for (Block excluded : List.of(existing, Blocks.AZALEA, Blocks.OAK_SAPLING, Blocks.CRIMSON_FUNGUS,
                    Blocks.BROWN_MUSHROOM, Blocks.TWISTING_VINES, Blocks.HANGING_ROOTS)) {
                ctx.assertFalse(LoweredPlants.lowered(world, owner, excluded.getDefaultState()), "対象外 " + excluded);
            }
            var plant = (source == Blocks.MOSS_BLOCK ? Blocks.POPPY : Blocks.CRIMSON_ROOTS).getDefaultState();
            if (source != Blocks.MOSS_BLOCK) ctx.assertFalse(Blocks.POPPY.getDefaultState().canPlaceAt(world, owner), "ナイリウムにポピーは植えられない");
            for (BlockState other : List.of(SlabeeTestUtil.half(source, Direction.UP), SlabeeTestUtil.half(source, Direction.WEST),
                    bottom.with(Properties.SLAB_TYPE, SlabType.DOUBLE), source.getDefaultState())) {
                world.setBlockState(floor, other);
                ctx.assertFalse(LoweredPlants.lowered(world, owner, plant), "通常の高さ " + other);
                if (other != bottom.with(Properties.SLAB_TYPE, SlabType.DOUBLE)) {
                    ctx.assertTrue(plant.canPlaceAt(world, owner), "露出した床に通常の高さで置ける " + other);
                }
            }
            for (Direction side : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) {
                SlabeeTestUtil.pair(world, floor, side, SlabeeTestUtil.half(source, side), SlabeeTestUtil.half(Blocks.STONE, side.getOpposite()));
                ctx.assertTrue(plant.canPlaceAt(world, owner) && !LoweredPlants.lowered(world, owner, plant),
                        "混在する Double に通常の高さで置ける " + side);
            }
        }
        world.setBlockState(floor, ModBlocks.MOSS_SLAB.getDefaultState());
        for (boolean solid : List.of(false, true)) {
            var flower = ForeignFlower.FLOWER.getDefaultState().with(Properties.LIT, solid);
            ctx.assertTrue(flower.canPlaceAt(world, owner) == !solid && LoweredPlants.lowered(world, owner, flower) == !solid,
                    "苔の花は実際の状態の衝突で判定");
        }
        world.setBlockState(floor, BOTTOM);
        ctx.assertFalse(Blocks.NETHER_SPROUTS.getDefaultState().canPlaceAt(world, owner), "既存の草ハーフの対象を広げない");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void boneMealAndChangingSoilRefreshPlantHeight(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(FLOOR).withY((ctx.getAbsolutePos(FLOOR).getY() & ~15) + 14);
        var root = floor.up();
        var moss = ModBlocks.MOSS_SLAB.getDefaultState();
        world.setBlockState(floor, moss);
        world.setBlockState(root, Blocks.SHORT_GRASS.getDefaultState());
        ctx.assertTrue(BoneMealItem.useOnFertilizable(new ItemStack(Items.BONE_MEAL), world, root), "苔の短い草に骨粉");
        ctx.assertTrue(world.getBlockState(root.up()).isOf(Blocks.TALL_GRASS)
                && LoweredPlants.lowered(world, root.up(), world.getBlockState(root.up())), "区画をまたぐ上段");
        ctx.assertTrue(LoweredBlocks.redrawHeight(world, floor, moss, ModBlocks.CRIMSON_NYLIUM_SLAB.getDefaultState()) == 2,
                "どちらも下付きだが背の高い草を下げるのは苔だけ");
        world.removeBlock(floor, false);
        ctx.assertTrue(world.isAir(root) && world.isAir(root.up()), "床を壊すと両段とも外れる");
        for (Block block : List.of(ModBlocks.CRIMSON_NYLIUM_SLAB, ModBlocks.WARPED_NYLIUM_SLAB)) {
            var bed = block.getDefaultState();
            world.setBlockState(floor, bed);
            for (int seed = 0; seed < 40; seed++) {
                ((Fertilizable)block).grow(world, Random.create(seed), floor, bed);
                if (LoweredPlants.lowered(world, root, world.getBlockState(root))) break;
                world.removeBlock(root, false);
            }
            ctx.assertTrue(LoweredBlocks.drop(world, root, world.getBlockState(root)) == .5, "骨粉から生えた根または芽 " + block);
            var plant = world.getBlockState(root);
            var full = block == ModBlocks.CRIMSON_NYLIUM_SLAB ? Blocks.CRIMSON_NYLIUM : Blocks.WARPED_NYLIUM;
            world.setBlockState(floor, full.getDefaultState());
            ctx.assertTrue(world.getBlockState(root) == plant && !LoweredPlants.lowered(world, root, plant), "同じ株が通常の高さに戻る");
            world.setBlockState(floor, bed);
            ctx.assertTrue(world.getBlockState(root) == plant && LoweredPlants.lowered(world, root, plant), "同じ株が再び下がる");
            var rock = ModBlocks.NETHERRACK_SLAB.getDefaultState();
            ctx.assertTrue(LoweredBlocks.redrawHeight(world, floor, bed, rock) == 1, "ナイリウムの退化で再描画");
            world.setBlockState(floor, rock);
            ctx.assertTrue(world.isAir(root), "支えがネザーラックに戻ると根・芽が外れる");
        }
        world.removeBlock(floor, false);
        ctx.complete();
    }

    /** 同じ DDA でバニラの各セルのブロックと流体を比較する対照。 */
    private static BlockHitResult vanillaRay(ServerWorld world, RaycastContext ray) {
        Vec3d from = ray.getStart();
        Vec3d to = ray.getEnd();
        return BlockView.raycast(from, to, ray, (context, pos) -> {
            var state = world.getBlockState(pos);
            var block = world.raycastBlock(from, to, pos, context.getBlockShape(state, world, pos), state);
            var fluid = context.getFluidShape(world.getFluidState(pos), world, pos).raycast(from, to, pos);
            if (fluid == null) return block;
            return block != null && from.squaredDistanceTo(block.getPos()) <= from.squaredDistanceTo(fluid.getPos()) ? block : fluid;
        }, context -> {
            Vec3d back = from.subtract(to);
            return BlockHitResult.createMissed(to, Direction.getFacing(back.x, back.y, back.z), BlockPos.ofFloored(to));
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void otherRaycastsMatchVanilla(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos floor = setup(ctx, Blocks.POPPY);
        world.setBlockState(floor.west(), Blocks.WATER.getDefaultState());
        for (BlockState support : List.of(BOTTOM, TOP, Blocks.GRASS_BLOCK.getDefaultState())) {
            world.setBlockState(floor, support);
            for (var type : RaycastContext.ShapeType.values()) {
                for (var fluids : RaycastContext.FluidHandling.values()) {
                    if (support == BOTTOM && type == RaycastContext.ShapeType.OUTLINE && fluids == RaycastContext.FluidHandling.NONE) continue;
                    for (double y : new double[]{0.25, 0.75, 1.25, 2.75}) {
                        Vec3d from = Vec3d.of(floor).add(-1.5, y, 0.5);
                        var ray = new RaycastContext(from, from.add(3, 0, 0), type, fluids, ShapeContext.absent());
                        var expected = vanillaRay(world, ray);
                        var actual = world.raycast(ray);
                        ctx.assertTrue(actual.getType() == expected.getType() && actual.getBlockPos().equals(expected.getBlockPos())
                                && actual.getPos().equals(expected.getPos()) && actual.getSide() == expected.getSide()
                                && actual.isInsideBlock() == expected.isInsideBlock(), "バニラの視線 " + type + "/" + fluids);
                    }
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void witherRoseTouchesAtLoweredHeight(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        BlockPos floor = setup(ctx, Blocks.WITHER_ROSE);
        BlockPos owner = floor.up();
        var bee = ctx.spawnEntity(EntityType.BEE, FLOOR.up());
        bee.setAiDisabled(true);
        bee.setNoGravity(true);
        // 小さな個体を床の空いた半マスに丸ごと入れる。
        bee.setBaby(true);
        for (var bed : List.of(BOTTOM, ModBlocks.MOSS_SLAB.getDefaultState())) {
            world.setBlockState(floor, bed);
            for (double y : new double[]{1.65, 0.55, 1.05}) {
                bee.removeStatusEffect(StatusEffects.WITHER);
                bee.refreshPositionAndAngles(floor.getX() + 0.5, floor.getY() + y, floor.getZ() + 0.5, 0, 0);
                bee.move(MovementType.SELF, new Vec3d(0.005, 0, 0));
                ctx.assertTrue(bee.hasStatusEffect(StatusEffects.WITHER) == (y < 1.5), "ウィザー効果の高さ " + y);
            }
        }
        ctx.assertTrue(world.getBlockState(owner).getCollisionShape(world, owner).isEmpty(), "歩行衝突は空");
        ctx.complete();
    }
}
