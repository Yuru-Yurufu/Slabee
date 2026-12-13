package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class FarmlandCropGameTests implements FabricGameTest {
    private static final BlockPos BED = new BlockPos(1, 15, 1);
    private static final String BATCH = "farmland_crops";

    private static BlockState soil(Direction side, int moisture) {
        return half(Blocks.FARMLAND, side).with(Properties.MOISTURE, moisture);
    }

    private static void use(TestContext ctx, Item item, BlockPos relative) {
        placeItemOn(ctx, new ItemStack(item), relative, Direction.UP, new Vec3d(.5, .5, .5));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void seedsRequireAnExposedPlantableSurface(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        for (var side : Direction.values()) {
            boolean vertical = side.getAxis().isHorizontal();
            var farm = soil(side, 0);
            var other = side.getOpposite();
            for (int i = 0; i < 3; i++) {
                world.removeBlock(pos.up(), false);
                if (i == 0) world.setBlockState(pos, farm);
                else pair(world, pos, side, farm, i == 1 ? half(Blocks.STONE, other) : soil(other, 7));
                boolean allowed = vertical ? i == 2 : i != 1 || side == Direction.UP;
                use(ctx, Items.WHEAT_SEEDS, BED);
                var crop = world.getBlockState(pos.up());
                ctx.assertTrue(crop.isOf(Blocks.WHEAT) == allowed, "種の設置 " + side + "/" + i);
                if (allowed) ctx.assertTrue(LoweredBlocks.drop(world, pos.up(), crop)
                        == (i == 0 && side == Direction.DOWN ? .5 : 0), "株の高さ " + side + "/" + i);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void basicCropsGrowKeepDrySoilAndDropHarvest(TestContext ctx) {
        record Seed(Item item, Block crop, Item harvest) {}
        var world = ctx.getWorld();
        var seeds = List.of(new Seed(Items.WHEAT_SEEDS, Blocks.WHEAT, Items.WHEAT),
                new Seed(Items.CARROT, Blocks.CARROTS, Items.CARROT), new Seed(Items.POTATO, Blocks.POTATOES, Items.POTATO),
                new Seed(Items.BEETROOT_SEEDS, Blocks.BEETROOTS, Items.BEETROOT));
        for (int i = 0; i < seeds.size(); i++) {
            var seed = seeds.get(i);
            var bed = BED.up(3 * i);
            var soil = soil(Direction.DOWN, 0);
            var pos = ctx.getAbsolutePos(bed);
            world.setBlockState(pos, soil);
            use(ctx, seed.item(), bed);
            ctx.expectBlock(seed.crop(), bed.up());
            soil.randomTick(world, pos, world.random);
            expectState(ctx, bed, soil);
            var crop = (CropBlock)seed.crop();
            for (int j = 0; j < 32 && !crop.isMature(world.getBlockState(pos.up())); j++) use(ctx, Items.BONE_MEAL, bed.up());
            ctx.assertTrue(crop.isMature(world.getBlockState(pos.up())), "骨粉で成熟 " + seed.item());
            world.breakBlock(pos.up(), true);
            ctx.assertTrue(!world.getEntitiesByClass(ItemEntity.class, new Box(pos.up()), e -> e.getStack().isOf(seed.harvest())).isEmpty(),
                    "収穫 " + seed.harvest());
            soil.randomTick(world, pos, world.random);
            expectState(ctx, bed, half(Blocks.DIRT, Direction.DOWN));
        }
        ctx.complete();
    }

    // Expose the actual vanilla calculation, including its diagonal/same-crop penalty.
    private abstract static class Growth extends CropBlock {
        private Growth(Settings settings) { super(settings); }
        static float value(BlockView world, BlockPos plant) { return getAvailableMoisture(Blocks.WHEAT, world, plant); }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void growthCountsExposedAreasAndMixedNeighbors(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var plant = pos.up();
        world.setBlockState(pos, Blocks.FARMLAND.getDefaultState().with(Properties.MOISTURE, 1));
        world.setBlockState(plant, Blocks.WHEAT.getDefaultState());
        ctx.assertTrue(Growth.value(world, plant) == 4, "普通の湿った畑");
        world.setBlockState(pos.north(), soil(Direction.WEST, 7)); // 1.5 / 4
        pair(world, pos.east(), Direction.SOUTH, soil(Direction.SOUTH, 1), soil(Direction.NORTH, 0)); // 2 / 4
        pair(world, pos.south(), Direction.UP, half(Blocks.STONE, Direction.UP), soil(Direction.DOWN, 7)); // buried
        world.setBlockState(pos.west(), soil(Direction.DOWN, 0)); // 1 / 4
        ctx.assertTrue(Growth.value(world, plant) == 5.125F, "周囲の湿り気を露出面積で按分");
        pair(world, pos, Direction.UP, soil(Direction.UP, 7), half(Blocks.STONE, Direction.DOWN));
        ctx.assertTrue(Growth.value(world, plant) == 5.125F, "横 Double の上面");
        pair(world, pos, Direction.EAST, soil(Direction.EAST, 0), soil(Direction.WEST, 7));
        ctx.assertTrue(Growth.value(world, plant) == 4.125F, "直下の縦2枚は1マス分");
        world.setBlockState(plant.north().east(), Blocks.WHEAT.getDefaultState(), Block.FORCE_STATE);
        ctx.assertTrue(Growth.value(world, plant) == 4.125F / 2, "斜めの同種作物の密植補正");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void sameRandomTicksAsFullBeds(TestContext ctx) {
        var world = ctx.getWorld();
        var full = ctx.getAbsolutePos(BED);
        var slab = full.east(3);
        var wheat = Blocks.WHEAT.getDefaultState();
        for (int wet : List.of(0, 1, 7)) {
            world.setBlockState(full, Blocks.FARMLAND.getDefaultState().with(Properties.MOISTURE, wet));
            world.setBlockState(slab, soil(Direction.DOWN, wet));
            int grew = 0;
            for (int seed = 0; seed < 48; seed++) {
                world.setBlockState(full.up(), wheat, Block.FORCE_STATE);
                world.setBlockState(slab.up(), wheat, Block.FORCE_STATE);
                wheat.randomTick(world, full.up(), Random.create(seed));
                wheat.randomTick(world, slab.up(), Random.create(seed));
                if (world.getBlockState(slab.up()) != wheat) grew++;
                ctx.assertTrue(world.getBlockState(full.up()) == world.getBlockState(slab.up()), "同じ乱数 " + wet + "/" + seed);
            }
            ctx.assertTrue(grew > 0 && grew < 48, "成長する乱数としない乱数を比較 " + wet);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH, tickLimit = 300)
    public void cropUsesLightAtStoredPosition(TestContext ctx) {
        var world = ctx.getWorld();
        var origin = ctx.getAbsolutePos(BED);
        for (int light = 7; light <= 9; light++) {
            var root = origin.up((light - 7) * 5 + 1);
            for (BlockPos wall : BlockPos.iterate(root.add(-1, -2, -1), root.add(1, 1, 1))) {
                world.setBlockState(wall, Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
            }
            world.setBlockState(root.down(), soil(Direction.DOWN, 7));
            world.setBlockState(root, Blocks.AIR.getDefaultState());
            world.setBlockState(root.east(), Blocks.LIGHT.getDefaultState().with(Properties.LEVEL_15, light + 1));
            // Seal behind the invisible light source.
            for (Direction face : Direction.values()) {
                if (face != Direction.WEST) world.setBlockState(root.east().offset(face), Blocks.STONE.getDefaultState());
            }
        }
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            for (int light = 7; light <= 9; light++) {
                var root = origin.up((light - 7) * 5 + 1);
                ctx.assertTrue(world.getBaseLightLevel(root, 0) == light, "照明待ち " + light);
            }
        }).createAndAddReported(() -> {
            for (int light = 7; light <= 9; light++) {
                var root = origin.up((light - 7) * 5 + 1);
                var wheat = Blocks.WHEAT.getDefaultState();
                ctx.assertTrue(wheat.canPlaceAt(world, root) == (light >= 8), "生存に必要な光 " + light);
                world.setBlockState(root, wheat, Block.FORCE_STATE);
                var random = Random.create(1234);
                for (int i = 0; i < 96 && world.getBlockState(root) == wheat; i++) wheat.randomTick(world, root, random);
                ctx.assertTrue((world.getBlockState(root) != wheat) == (light >= 9), "自然成長に必要な光 " + light);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void dispenserGrowsCropAtOwnerPosition(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        world.setBlockState(pos, soil(Direction.DOWN, 0));
        use(ctx, Items.WHEAT_SEEDS, BED);
        var dispenser = pos.up().west();
        world.setBlockState(dispenser, Blocks.DISPENSER.getDefaultState().with(DispenserBlock.FACING, Direction.EAST));
        var inventory = (DispenserBlockEntity)world.getBlockEntity(dispenser);
        inventory.setStack(0, new ItemStack(Items.BONE_MEAL, 2));
        world.setBlockState(dispenser.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        ctx.waitAndRun(7, () -> {
            ctx.assertTrue(inventory.getStack(0).getCount() == 1 && world.getBlockState(pos.up()).get(Properties.AGE_7) > 0,
                    "下げた株にディスペンサーから骨粉");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void ancientCropsKeepHeightThroughMaturity(TestContext ctx) {
        var world = ctx.getWorld();
        var floor = ctx.getAbsolutePos(BED);
        var root = floor.up();
        world.setBlockState(floor, soil(Direction.DOWN, 0));
        use(ctx, Items.TORCHFLOWER_SEEDS, BED);
        for (int i = 0; i < 8 && !world.getBlockState(root).isOf(Blocks.TORCHFLOWER); i++) use(ctx, Items.BONE_MEAL, BED.up());
        ctx.expectBlock(Blocks.TORCHFLOWER, BED.up());
        ctx.assertTrue(world.getBlockState(root).canPlaceAt(world, root) && LoweredBlocks.lowered(world, root, world.getBlockState(root)), "成熟した花の支持と高さ");
        world.removeBlock(root, false);
        use(ctx, Items.PITCHER_POD, BED);
        var point = Vec3d.of(floor).add(.5, .6, .5);
        var probe = Box.of(point, .1, .05, .1);
        ctx.assertTrue(world.getBlockCollisions(null, probe).iterator().hasNext()
                && !world.getBlockCollisions(null, probe.offset(0, .5, 0)).iterator().hasNext(), "芽の衝突は床のセルにだけある");
        for (int i = 0; i < 3; i++) use(ctx, Items.BONE_MEAL, BED.up());
        ctx.expectBlock(Blocks.PITCHER_CROP, BED.up(2));
        use(ctx, Items.BONE_MEAL, BED.up(2));
        for (int i = 0; i <= 1; i++) {
            var owner = root.up(i);
            var part = world.getBlockState(owner);
            ctx.assertTrue(part.get(Properties.AGE_4) == 4 && LoweredBlocks.drop(world, owner, part) == .5, "上下段が同じ高さで成熟");
            var ray = point.add(0, i, 0);
            var hit = world.raycast(new RaycastContext(ray.add(-.7, 0, 0), ray, RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
            ctx.assertTrue(hit.getBlockPos().equals(owner), "下からはみ出した部分の射線 " + i);
        }
        world.setBlockState(floor, half(Blocks.DIRT, Direction.DOWN));
        ctx.assertTrue(world.getBlockState(root).isAir() && world.getBlockState(root.up()).isAir(), "土に戻ると上下とも壊れる");
        // Vanilla decides whether the protruding 1/16 of an ordinary pitcher is visited in the iterator margin.
        world.setBlockState(floor, Blocks.FARMLAND.getDefaultState());
        var vanillaBud = Blocks.PITCHER_CROP.getDefaultState();
        world.setBlockState(root, vanillaBud);
        var margin = Box.of(Vec3d.of(floor).add(.5, .97, .5), .05, .01, .05);
        ctx.assertTrue(world.getBlockCollisions(null, margin).iterator().hasNext() == vanillaBud.exceedsCube(),
                "バニラ耕地の芽は元の衝突判定");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void losingOneVerticalHalfBreaksTheCentralPlant(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        pair(world, pos, Direction.SOUTH, soil(Direction.SOUTH, 0), soil(Direction.NORTH, 0));
        use(ctx, Items.WHEAT_SEEDS, BED);
        world.getBlockState(pos).randomTick(world, pos, world.random);
        ctx.expectBlock(Blocks.WHEAT, BED.up());
        var half = ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow();
        ComponentMutations.replaceComponent(world, half, Blocks.DIRT, MutationCause.natural());
        ctx.assertTrue(world.getBlockState(pos.up()).isAir(), "外側は同じDoubleでも耕地1枚では株が壊れる");
        ctx.assertTrue(ComponentLookup.get(world, pos, ComponentLocation.NEGATIVE).orElseThrow().state() == soil(Direction.NORTH, 0),
                "相方の耕地を保存");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void pistonMovesTheBedAndDropsItsCrop(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(BED);
        var wet = soil(Direction.DOWN, 7);
        world.setBlockState(pos, wet);
        var paired = pos.up(4);
        pair(world, paired, Direction.EAST, soil(Direction.EAST, 1), soil(Direction.WEST, 7));
        for (var bed : List.of(pos, paired)) {
            world.setBlockState(bed.up(), Blocks.WHEAT.getDefaultState().with(Properties.AGE_7, 7));
            world.setBlockState(bed.west(), Blocks.PISTON.getDefaultState().with(Properties.FACING, Direction.EAST));
            world.setBlockState(bed.west(2), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        ctx.waitAndRun(5, () -> {
            ctx.assertTrue(world.getBlockState(pos.east()) == wet && world.isAir(pos.up()), "ピストンで耕地だけが動く");
            ctx.assertTrue(!world.getEntitiesByClass(ItemEntity.class, new Box(pos.up()).expand(1),
                    e -> e.getStack().isOf(Items.WHEAT)).isEmpty(), "元の株が収穫物を落とす");
            ctx.assertTrue(world.getBlockState(paired.up()).isOf(Blocks.WHEAT) && world.isAir(paired.east()),
                    "動かない縦Doubleでは株も残る");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = BATCH)
    public void stemsAttachToFullHeightFruitAndDetach(TestContext ctx) {
        var world = ctx.getWorld();
        record Gourd(Block stem, Block attached, Block fruit) {}
        var gourds = List.of(new Gourd(Blocks.MELON_STEM, Blocks.ATTACHED_MELON_STEM, Blocks.MELON),
                new Gourd(Blocks.PUMPKIN_STEM, Blocks.ATTACHED_PUMPKIN_STEM, Blocks.PUMPKIN));
        var floor = ctx.getAbsolutePos(BED);
        var root = floor.up();
        for (var gourd : gourds) {
            world.setBlockState(floor, soil(Direction.DOWN, 7));
            world.setBlockState(floor.west(), half(Blocks.DIRT, Direction.DOWN));
            world.setBlockState(floor.east(), soil(Direction.DOWN, 7));
            var stem = gourd.stem().getDefaultState().with(Properties.AGE_7, 7);
            world.setBlockState(root, stem);
            var random = Random.create(521);
            for (int i = 0; i < 128; i++) stem.randomTick(world, root, random);
            ctx.assertTrue(world.getBlockState(root) == stem && world.isAir(root.west()) && world.isAir(root.east()),
                    "下付きの土や畑との間に隙間を残して結実しない");
            world.setBlockState(floor.east(), soil(Direction.EAST, 7));
            if (gourd.fruit() == Blocks.MELON) {
                world.setBlockState(floor.west(), half(Blocks.DIRT, Direction.UP));
            } else {
                pair(world, floor.west(), Direction.NORTH, soil(Direction.NORTH, 1), soil(Direction.SOUTH, 7));
                pair(world, floor.east(), Direction.NORTH, soil(Direction.NORTH, 7), half(Blocks.STONE, Direction.SOUTH));
            }
            for (int i = 0; i < 1024 && world.getBlockState(root) == stem; i++) stem.randomTick(world, root, random);
            ctx.assertTrue(world.getBlockState(root.west()).isOf(gourd.fruit()) && world.getBlockState(root.east()).isAir(),
                    "全面が土・畑のときだけ結実");
            var attached = world.getBlockState(root);
            ctx.assertTrue(attached.isOf(gourd.attached()) && attached.canPlaceAt(world, root) && LoweredBlocks.lowered(world, root, attached),
                    "つながった茎の支持と高さ");
            ctx.assertTrue(!LoweredBlocks.lowered(world, root.west(), world.getBlockState(root.west())), "実は通常の高さ");
            world.removeBlock(root.west(), false);
            ctx.assertTrue(world.getBlockState(root) == stem, "実を外すと成熟した茎に戻る");
        }
        ctx.complete();
    }
}
