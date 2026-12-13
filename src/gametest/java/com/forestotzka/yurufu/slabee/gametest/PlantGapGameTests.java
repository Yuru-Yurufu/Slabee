package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.*;
import net.minecraft.world.gen.stateprovider.BlockStateProvider;

import java.util.List;
import java.util.function.Predicate;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class PlantGapGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(2, 12, 2);
    private static final String BATCH = "plant_gaps";
    private static final List<Block> HANGING = List.of(Blocks.HANGING_ROOTS, Blocks.SPORE_BLOSSOM,
            Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT, Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT);

    // Include plants whose support rules are implemented outside PlantBlock (cane, cactus, bamboo, etc.).
    private static boolean upright(Block block) {
        return block instanceof PlantBlock || block instanceof CactusBlock || block instanceof SugarCaneBlock
                || block instanceof BambooBlock || block instanceof BambooShootBlock || block instanceof BigDripleafBlock
                || block instanceof BigDripleafStemBlock || block instanceof ChorusPlantBlock || block instanceof ChorusFlowerBlock
                || block instanceof CoralParentBlock
                || (block instanceof AbstractPlantPartBlock && !HANGING.contains(block));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void everyHorizontalSlabNeedsPlantContact(TestContext ctx) {
        var world = ctx.getWorld();
        var bed = ctx.getAbsolutePos(BED);
        var root = bed.up();
        for (var roof : BlockPos.iterate(bed.add(-5, 4, -5), bed.add(5, 4, 5))) {
            world.setBlockState(roof, Blocks.STONE.getDefaultState());
        }
        var plants = Registries.BLOCK.stream().filter(PlantGapGameTests::upright).map(Block::getDefaultState).toList();
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(world.getBaseLightLevel(root, 0) < 13, "キノコの暗さを待つ"))
                .createAndAddReported(() -> {
                    world.setBlockState(bed.east(), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
                    for (Block block : Registries.BLOCK) {
                        if (!(block instanceof SlabBlock)) continue;
                        var bottom = block.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
                        world.setBlockState(bed, bottom, Block.FORCE_STATE);
                        for (var plant : plants) {
                            if (plant.canPlaceAt(world, root)) {
                                ctx.assertTrue(LoweredBlocks.lowered(world, root, plant), "浮く植物 " + plant + " / " + bottom);
                            }
                        }
                        var lichen = Blocks.GLOW_LICHEN.getDefaultState();
                        ctx.assertFalse(lichen.with(Properties.DOWN, true).canPlaceAt(world, root), "下付き上のヒカリゴケ " + block);
                        world.setBlockState(bed, bottom.with(SlabBlock.TYPE, SlabType.TOP), Block.FORCE_STATE);
                        ctx.assertFalse(lichen.with(Properties.UP, true).canPlaceAt(world, bed.down())
                                || Blocks.VINE.getDefaultState().with(Properties.UP, true).canPlaceAt(world, bed.down()),
                                "上付き下面のツタ・ヒカリゴケ " + block);
                        for (Block plant : HANGING) {
                            ctx.assertFalse(plant.getDefaultState().canPlaceAt(world, bed.down()), "浮く吊り植物 " + plant + " / " + block);
                        }
                        ctx.assertFalse(Blocks.MANGROVE_PROPAGULE.getDefaultState().with(Properties.HANGING, true)
                                .canPlaceAt(world, bed.down()), "浮く芽 " + block);
                    }
                    // A lily pad rests on the water surface of a waterlogged half.
                    world.setBlockState(bed, half(Blocks.STONE, Direction.DOWN).with(Properties.WATERLOGGED, true));
                    ctx.assertTrue(Blocks.LILY_PAD.getDefaultState().canPlaceAt(world, root), "水面のスイレン");
                }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void plantingGenerationAndSupportChangesUseTheSameBed(TestContext ctx) {
        var world = ctx.getWorld();
        var bed = ctx.getAbsolutePos(BED);
        for (Block soil : List.of(Blocks.MOSS_BLOCK, Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM)) {
            var plants = soil == Blocks.MOSS_BLOCK ? List.of(Blocks.AZALEA, Blocks.FLOWERING_AZALEA, Blocks.CRIMSON_FUNGUS, Blocks.WARPED_FUNGUS)
                    : List.of(Blocks.CRIMSON_FUNGUS, Blocks.WARPED_FUNGUS);
            for (Block plant : plants) {
                var config = new SimpleBlockFeatureConfig(BlockStateProvider.of(plant));
                for (BlockState floor : List.of(soil.getDefaultState(), half(soil, Direction.UP), half(soil, Direction.DOWN))) {
                    world.setBlockState(bed, floor);
                    boolean valid = floor == soil.getDefaultState() || floor == half(soil, Direction.UP);
                    var hit = new Vec3d(.5, valid ? 1 : .5, .5);
                    placeItemOn(ctx, plant, BED, Direction.UP, hit);
                    ctx.assertTrue(world.getBlockState(bed.up()).isOf(plant) == valid, "手置き " + plant + " / " + floor);
                    if (valid) world.removeBlock(bed.up(), false);
                    boolean generated = Feature.SIMPLE_BLOCK.generateIfValid(config, world,
                            world.getChunkManager().getChunkGenerator(), Random.create(17), bed.up());
                    ctx.assertTrue(generated == valid && world.getBlockState(bed.up()).isOf(plant) == valid, "骨粉の植生 " + plant);
                    world.setBlockState(bed, half(soil, Direction.DOWN));
                    ctx.assertTrue(world.isAir(bed.up()), "床が下がれば外れる " + plant);
                }
                pair(world, bed, Direction.UP, half(soil, Direction.UP), half(Blocks.STONE, Direction.DOWN));
                placeItemOn(ctx, plant, BED, Direction.UP, new Vec3d(.5, 1, .5));
                ctx.assertTrue(world.getBlockState(bed.up()).isOf(plant), "露出した Double の上面");
                world.removeBlock(bed.up(), false);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void twistingVinesCanReachNeighboringBeds(TestContext ctx) {
        var world = ctx.getWorld();
        var center = ctx.getAbsolutePos(BED);
        for (var bed : BlockPos.iterate(center.add(-2, 0, -2), center.add(2, 0, 2))) {
            world.setBlockState(bed, bed.getX() <= center.getX() ? half(Blocks.WARPED_NYLIUM, Direction.DOWN)
                    : Blocks.NETHERRACK.getDefaultState());
        }
        var config = new TwistingVinesFeatureConfig(2, 1, 3);
        for (int seed = 0; seed < 24; seed++) {
            Feature.TWISTING_VINES.generateIfValid(config, world, world.getChunkManager().getChunkGenerator(),
                    Random.create(seed), center.up());
        }
        Predicate<BlockPos> hasVine = pos -> {
            var state = world.getBlockState(pos);
            return state.isOf(Blocks.TWISTING_VINES) || state.isOf(Blocks.TWISTING_VINES_PLANT);
        };
        ctx.assertTrue(BlockPos.stream(center.add(-2, 1, -2), center.add(0, 1, 2)).noneMatch(hasVine), "下付きにはねじれツタが生えない");
        ctx.assertTrue(BlockPos.stream(center.add(1, 1, -2), center.add(2, 1, 2)).anyMatch(hasVine),
                "下付きを起点にしても、隣のバニラの床には生成できる");
        for (Block soil : List.of(Blocks.NETHERRACK, Blocks.WARPED_NYLIUM, Blocks.WARPED_WART_BLOCK)) {
            world.setBlockState(center, half(soil, Direction.UP));
            placeItemOn(ctx, Blocks.TWISTING_VINES, BED, Direction.UP, new Vec3d(.5, 1, .5));
            ctx.expectBlock(Blocks.TWISTING_VINES, BED.up());
            world.setBlockState(center, half(soil, Direction.DOWN));
            ctx.assertFalse(Blocks.TWISTING_VINES.getDefaultState().canPlaceAt(world, center.up()), "支持を失ったツタ " + soil);
            world.getBlockState(center.up()).scheduledTick(world, center.up(), Random.create(3));
            ctx.assertTrue(world.isAir(center.up()), "ツタはバニラの予定更新で外れる");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void vinesLoseOnlyTheirDetachedCeilingFace(TestContext ctx) {
        var world = ctx.getWorld();
        var ceiling = ctx.getAbsolutePos(BED);
        var pos = ceiling.down();
        var vine = Blocks.VINE.getDefaultState().with(Properties.UP, true);
        world.setBlockState(ceiling, Blocks.STONE.getDefaultState());
        world.setBlockState(pos, vine);
        world.setBlockState(ceiling, half(Blocks.STONE, Direction.UP));
        ctx.assertTrue(world.isAir(pos), "天井だけのツタは、天井との間が空くと外れる");
        world.setBlockState(ceiling, Blocks.STONE.getDefaultState());
        world.setBlockState(pos.north(), Blocks.STONE.getDefaultState());
        world.setBlockState(pos, vine.with(Properties.NORTH, true));
        world.setBlockState(ceiling, half(Blocks.STONE, Direction.UP));
        var remaining = world.getBlockState(pos);
        ctx.assertTrue(remaining.isOf(Blocks.VINE) && remaining.get(Properties.NORTH) && !remaining.get(Properties.UP),
                "横の壁に接するツタは壁にだけ残る");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void darkMushroomSpreadNeedsSolidGround(TestContext ctx) {
        var world = ctx.getWorld();
        var center = ctx.getAbsolutePos(BED).up(64);
        for (var p : BlockPos.iterate(center.add(-8, 3, -8), center.add(8, 3, 8))) {
            world.setBlockState(p, Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
        }
        for (var p : BlockPos.iterate(center.add(-3, 0, -3), center.add(3, 0, 3))) {
            world.setBlockState(p, p.getX() < center.getX() ? half(Blocks.STONE, Direction.DOWN)
                    : Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
        }
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(world.getBaseLightLevel(center.up(), 0) < 13, "暗所待ち"))
                .createAndAddReported(() -> {
                    var mushroom = Blocks.BROWN_MUSHROOM.getDefaultState();
                    world.setBlockState(center.up(), mushroom);
                    var random = Random.create(71);
                    for (int i = 0; i < 2048; i++) mushroom.randomTick(world, center.up(), random);
                    ctx.assertTrue(BlockPos.stream(center.add(-3, 1, -3), center.add(-1, 1, 3))
                            .noneMatch(p -> world.getBlockState(p).isOf(Blocks.BROWN_MUSHROOM)), "普通のキノコは暗くても下付きへ広がらない");
                    ctx.assertTrue(BlockPos.stream(center.add(0, 1, -3), center.add(3, 1, 3))
                            .anyMatch(p -> !p.equals(center.up()) && world.getBlockState(p).isOf(Blocks.BROWN_MUSHROOM)),
                            "同じ暗さのバニラの床には自然に広がる");
                }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void fullSoilsStillAcceptTheirPlants(TestContext ctx) {
        var world = ctx.getWorld();
        var bed = ctx.getAbsolutePos(BED);
        world.setBlockState(bed.east(), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        record Bed(Block block, List<Block> plants) {}
        for (var sample : List.of(new Bed(Blocks.SAND, List.of(Blocks.CACTUS, Blocks.SUGAR_CANE, Blocks.DEAD_BUSH, Blocks.BAMBOO)),
                new Bed(Blocks.DIRT, List.of(Blocks.OAK_SAPLING, Blocks.BAMBOO_SAPLING, Blocks.SWEET_BERRY_BUSH)),
                new Bed(Blocks.SOUL_SAND, List.of(Blocks.NETHER_WART)), new Bed(Blocks.FARMLAND, List.of(Blocks.WHEAT)))) {
            world.setBlockState(bed, sample.block().getDefaultState());
            for (Block plant : sample.plants()) {
                ctx.assertTrue(plant.getDefaultState().canPlaceAt(world, bed.up()), "通常の床で設置 " + sample.block() + "/" + plant);
            }
            world.setBlockState(bed, half(sample.block(), Direction.DOWN));
            for (Block plant : sample.plants()) {
                ctx.assertTrue(plant.getDefaultState().canPlaceAt(world, bed.up()) == (plant == Blocks.WHEAT),
                        "同素材の下付き " + sample.block() + "/" + plant);
            }
        }
        world.setBlockState(bed, Blocks.NETHERRACK.getDefaultState());
        ctx.assertTrue(Blocks.HANGING_ROOTS.getDefaultState().canPlaceAt(world, bed.down())
                && Blocks.WEEPING_VINES.getDefaultState().canPlaceAt(world, bed.down()), "通常の天井で設置");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void dispenserNeedsTouchingRootedUnderside(TestContext ctx) {
        var world = ctx.getWorld();
        var bed = ctx.getAbsolutePos(BED);
        for (Direction side : List.of(Direction.UP, Direction.DOWN)) {
            var source = side == Direction.UP ? bed : bed.up(4);
            world.setBlockState(source, half(Blocks.ROOTED_DIRT, side));
            var dispenser = source.west();
            world.setBlockState(dispenser, Blocks.DISPENSER.getDefaultState().with(DispenserBlock.FACING, Direction.EAST));
            ((DispenserBlockEntity)world.getBlockEntity(dispenser)).setStack(0, new ItemStack(Items.BONE_MEAL, 2));
            world.setBlockState(dispenser.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        ctx.waitAndRun(6, () -> {
            ctx.assertTrue(world.isAir(bed.down()) && ((DispenserBlockEntity)world.getBlockEntity(bed.west())).getStack(0).getCount() == 2,
                    "上付きの下面は空き、骨粉も残る");
            ctx.assertTrue(world.getBlockState(bed.up(3)).isOf(Blocks.HANGING_ROOTS)
                    && ((DispenserBlockEntity)world.getBlockEntity(bed.up(4).west())).getStack(0).getCount() == 1, "接する下面は1回だけ発芽");
            ctx.complete();
        });
    }
}
