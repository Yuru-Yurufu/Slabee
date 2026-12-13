package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.entity.DispenserBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.item.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.GameMode;
import net.minecraft.world.event.GameEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class SoilGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 5, 1);
    // 4回のうち東隣をちょうど1回引く。
    private static final long SEED = 35;

    private record Half(Direction side, boolean paired) {
        boolean horizontal() { return side.getAxis().isVertical(); }
        boolean exposed() { return !paired || side != Direction.DOWN; }
        ComponentLocation slot() {
            if (!paired) return ComponentLocation.SINGLE;
            return side.getDirection() == Direction.AxisDirection.POSITIVE ? ComponentLocation.POSITIVE : ComponentLocation.NEGATIVE;
        }

        ComponentRef put(ServerWorld world, BlockPos pos, Block material) {
            var half = horizontal() ? ModBlockMap.toSlab(material) : ModBlockMap.toVerticalSlab(material);
            var target = ComponentGeometry.normalizeDoubleState(half.getDefaultState(), side);
            if (paired) {
                BlockState outer = horizontal() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                        : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                        side.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
                var partner = (horizontal() ? ForeignSlabs.HORIZONTAL : ForeignSlabs.VERTICAL).getDefaultState();
                var positive = slot() == ComponentLocation.POSITIVE ? target : partner;
                var negative = slot() == ComponentLocation.NEGATIVE ? target : partner;
                world.setBlockState(pos, SlabeeUtils.getAbstractState(positive, negative, outer), Block.FORCE_STATE);
                ((AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos)).setSlabs(positive, negative);
            } else {
                world.setBlockState(pos, target, Block.FORCE_STATE);
            }
            return get(world, pos);
        }

        ComponentRef get(ServerWorld world, BlockPos pos) {
            return ComponentLookup.get(world, pos, slot()).orElseThrow();
        }

        BlockState partner(ServerWorld world, BlockPos pos) {
            return paired ? ComponentLookup.get(world, pos, slot().partner()).orElseThrow().state() : null;
        }

        Vec3d hit(BlockPos pos) {
            return Vec3d.ofCenter(pos).add(Vec3d.of(side.getVector()).multiply(0.4));
        }
    }

    private static List<Half> halves() {
        var result = new ArrayList<Half>();
        for (Direction side : Direction.values()) for (boolean paired : List.of(false, true)) result.add(new Half(side, paired));
        return result;
    }

    private static void tick(ServerWorld world, BlockPos pos) {
        world.getBlockState(pos).randomTick(world, pos, Random.create(SEED));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void survivalBySurfaceAndMaterial(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        SlabeeTestUtil.placeDouble(ctx, POS, Blocks.STONE_SLAB, Blocks.STONE_SLAB);
        ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "石だけの横ダブル");
        for (var axis : VerticalSlabAxis.values()) {
            ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, axis);
            ctx.assertFalse(world.getBlockState(pos).hasRandomTicks(), "石だけの縦ダブル " + axis);
        }
        for (var half : halves()) for (Block material : List.of(Blocks.GRASS_BLOCK, Blocks.MYCELIUM, Blocks.PODZOL)) {
            for (Block cover : List.of(Blocks.AIR, Blocks.SNOW, Blocks.STONE, Blocks.WATER)) {
                world.setBlockState(pos.up(), cover.getDefaultState(), Block.FORCE_STATE);
                var before = half.put(world, pos, material);
                if (!half.paired) world.setBlockState(pos, before.state().with(Properties.WATERLOGGED, true), Block.FORCE_STATE);
                var partner = half.partner(world, pos);
                boolean spreads = material != Blocks.PODZOL;
                ctx.assertTrue(world.getBlockState(pos).hasRandomTicks() == spreads, "tick対象 " + material + half);
                if (spreads) tick(world, pos);
                boolean gapAbove = !half.paired && half.side == Direction.DOWN;
                boolean dies = spreads && (!half.exposed() || cover == Blocks.STONE && !gapAbove || cover == Blocks.WATER);
                var after = half.get(world, pos);
                ctx.assertTrue(after.sourceBlock() == (dies ? Blocks.DIRT : material) && after.side() == half.side
                        && after.state().get(Properties.WATERLOGGED) == !half.paired && partner == half.partner(world, pos),
                        "生存・水・相方 " + material + half + cover + after);
                ctx.assertTrue(world.getBlockState(pos).hasRandomTicks() == (spreads && !dies), "土に戻った後の tick");
            }
        }
        for (Direction dir : Direction.Type.HORIZONTAL) {
            for (Direction cover : Direction.Type.HORIZONTAL) {
                var half = new Half(dir, true);
                world.setBlockState(pos.up(), ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, cover), Block.FORCE_STATE);
                half.put(world, pos, Blocks.GRASS_BLOCK);
                tick(world, pos);
                ctx.assertTrue(half.get(world, pos).sourceBlock() == (dir == cover ? Blocks.DIRT : Blocks.GRASS_BLOCK), "投影 " + dir + cover);
            }
        }
        var east = new Half(Direction.EAST, true);
        for (var glass : List.of(ModBlocks.GLASS_VERTICAL_SLAB, ModBlocks.TINTED_GLASS_VERTICAL_SLAB)) {
            world.setBlockState(pos.up(), glass.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST), Block.FORCE_STATE);
            east.put(world, pos, Blocks.MYCELIUM);
            tick(world, pos);
            ctx.assertTrue(east.get(world, pos).sourceBlock() == (glass == ModBlocks.GLASS_VERTICAL_SLAB ? Blocks.MYCELIUM : Blocks.DIRT),
                    "ガラスと遮光ガラスの透過 " + glass);
        }
        ComponentRefGameTests.placeVerticalDouble(ctx, POS.up(), ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.GLASS_VERTICAL_SLAB, VerticalSlabAxis.X);
        ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.GRASS_VERTICAL_SLAB, ModBlocks.MYCELIUM_VERTICAL_SLAB, VerticalSlabAxis.X);
        tick(world, pos);
        ctx.assertTrue(east.get(world, pos).sourceBlock() == Blocks.DIRT
                && new Half(Direction.WEST, true).get(world, pos).sourceBlock() == Blocks.MYCELIUM, "ダブルの遮光を左右別々に判定");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void seededSpreadAllSourceAndTargetSlots(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var dest = pos.east();
        var layouts = halves();
        var expected = Random.create(SEED);
        for (int i = 0; i < 4; i++) { expected.nextInt(3); expected.nextInt(5); expected.nextInt(3); }
        long next = expected.nextLong();
        // null は通常ブロック。通常同士のときも抽選後の乱数まで比較する。
        layouts.add(null);
        for (var material : List.of(Blocks.GRASS_BLOCK, Blocks.MYCELIUM)) for (var source : layouts) for (var target : layouts) {
            if (source == null) world.setBlockState(pos, material.getDefaultState(), Block.FORCE_STATE);
            else source.put(world, pos, material);
            if (target == null) world.setBlockState(dest, Blocks.DIRT.getDefaultState(), Block.FORCE_STATE);
            else target.put(world, dest, Blocks.DIRT);
            var partner = target == null ? null : target.partner(world, dest);
            var random = Random.create(SEED);
            world.getBlockState(pos).randomTick(world, pos, random);
            boolean alive = source == null || source.exposed();
            Block want = alive && (target == null || target.exposed()) ? material : Blocks.DIRT;
            Block actual = target == null ? world.getBlockState(dest).getBlock() : target.get(world, dest).sourceBlock();
            ctx.assertTrue(want == actual && (target == null || target.partner(world, dest) == partner),
                    "伝播 " + source + " → " + target + " " + actual);
            if (alive) ctx.assertTrue(random.nextLong() == next, "伝播の抽選回数 " + source + target);
        }
        ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.GRASS_VERTICAL_SLAB, ModBlocks.GRASS_VERTICAL_SLAB, VerticalSlabAxis.Z);
        ComponentRefGameTests.placeVerticalDouble(ctx, POS.east(), ModBlocks.DIRT_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB, VerticalSlabAxis.X);
        tick(world, pos);
        var candidates = ComponentLookup.resolve(world, dest).orElseThrow().components();
        ctx.assertTrue(candidates.stream().filter(r -> r.sourceBlock() == Blocks.GRASS_BLOCK).count() == 1, "1回の命中で1ハーフ");
        for (boolean fullSource : List.of(false, true)) {
            if (fullSource) world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), Block.FORCE_STATE);
            else ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.GRASS_VERTICAL_SLAB, ModBlocks.MYCELIUM_VERTICAL_SLAB, VerticalSlabAxis.Z);
            ComponentRefGameTests.placeVerticalDouble(ctx, POS.east(), ModBlocks.DIRT_VERTICAL_SLAB, ModBlocks.DIRT_VERTICAL_SLAB, VerticalSlabAxis.X);
            var random = Random.create(SEED);
            world.getBlockState(pos).randomTick(world, pos, random);
            ctx.assertTrue(random.nextLong() == next, "両側が候補でも通常ブロックと同じ座標抽選 " + fullSource);
        }
        for (Block cover : List.of(Blocks.WATER, Blocks.STONE)) {
            var target = new Half(Direction.EAST, true);
            target.put(world, dest, Blocks.DIRT);
            world.setBlockState(dest.up(), cover.getDefaultState(), Block.FORCE_STATE);
            tick(world, pos);
            ctx.assertTrue(target.get(world, dest).sourceBlock() == Blocks.DIRT, "伝播先が塞がれている " + cover);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void snowContactAndWholeLayerSupport(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (var half : halves()) for (Block material : List.of(Blocks.GRASS_BLOCK, Blocks.MYCELIUM, Blocks.PODZOL)) {
            half.put(world, pos, material);
            for (int layers : List.of(-1, 1, 5, 8, 0)) {
                BlockState snow = switch (layers) {
                    case -1 -> Blocks.SNOW_BLOCK.getDefaultState();
                    case 0 -> Blocks.AIR.getDefaultState();
                    default -> Blocks.SNOW.getDefaultState().with(Properties.LAYERS, layers);
                };
                if (layers > 0 && !snow.canPlaceAt(world, pos.up())) continue;
                world.setBlockState(pos.up(), snow, Block.NOTIFY_ALL);
                ctx.assertTrue(half.get(world, pos).state().get(Properties.SNOWY) == (layers != 0 && half.exposed()), "雪 " + half + material + layers);
                try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                    var state = world.getBlockState(pos);
                    state.getStateForNeighborUpdate(Direction.UP, snow, world, pos, pos.up());
                    ctx.assertTrue(probe.writes + probe.dirty + probe.listeners + probe.neighbors == 0, "同値の雪で通知した");
                }
                if (half.paired) ComponentPersistenceGameTests.checkNetworkAt(ctx, pos);
            }
        }
        for (var axis : VerticalSlabAxis.values()) {
            ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.PODZOL_VERTICAL_SLAB, ModBlocks.MYCELIUM_VERTICAL_SLAB, axis);
            for (boolean snow : List.of(true, false)) {
                try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                    world.setBlockState(pos.up(), (snow ? Blocks.SNOW : Blocks.AIR).getDefaultState());
                    var halves = ComponentLookup.resolve(world, pos).orElseThrow().components();
                    ctx.assertTrue(halves.stream().allMatch(r -> r.state().get(Properties.SNOWY) == snow)
                            && probe.listeners == 1 && probe.neighbors == 0, "両側の雪を一度に同期 " + axis);
                }
            }
        }
        for (var half : halves()) for (Block material : List.of(Blocks.DIRT_PATH, Blocks.MUD, Blocks.SOUL_SAND, Blocks.STONE)) {
            if (half.paired && !half.exposed() && material == Blocks.DIRT_PATH) continue;
            half.put(world, pos, material);
            boolean supported = (half.paired || half.side == Direction.UP) && (material != Blocks.DIRT_PATH || !half.exposed());
            ctx.assertTrue(Blocks.SNOW.getDefaultState().canPlaceAt(world, pos.up()) == supported, "雪の支持 " + half + material);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void lowLightPreventsSpread(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(8));
        for (BlockPos at : BlockPos.iterate(pos.add(-2, -1, -2), pos.add(2, 2, 2))) {
            if (at.getY() == pos.getY() - 1 || at.getY() == pos.getY() + 2
                    || Math.abs(at.getX() - pos.getX()) == 2 || Math.abs(at.getZ() - pos.getZ()) == 2) {
                world.setBlockState(at, Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
            }
        }
        var half = new Half(Direction.NORTH, true);
        half.put(world, pos, Blocks.GRASS_BLOCK);
        var target = new Half(Direction.UP, false);
        target.put(world, pos.east(), Blocks.DIRT);
        ctx.createTimedTaskRunner().createAndAdd(() -> ctx.assertTrue(world.getLightLevel(pos.up()) < 9, "遮光待ち"))
                .createAndAddReported(() -> {
                    var random = Random.create(SEED);
                    world.getBlockState(pos).randomTick(world, pos, random);
                    ctx.assertTrue(half.get(world, pos).sourceBlock() == Blocks.GRASS_BLOCK
                            && target.get(world, pos.east()).sourceBlock() == Blocks.DIRT
                            && random.nextLong() == Random.create(SEED).nextLong(), "暗い場所では生存だけを判定");
                }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void sampledPositionsLeaveUnloadedChunkAlone(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.north(1536)));
        var pos = chunk.getBlockPos(15, ctx.getAbsolutePos(POS).getY() + 8, 8);
        world.getWorldChunk(pos);
        try (var east = new ReplacementProbe(world, pos.east(), () -> {})) {
            ctx.assertFalse(world.isChunkLoaded(pos.east()), "東隣が未ロード");
            for (Block source : List.of(ModBlocks.GRASS_SLAB, Blocks.GRASS_BLOCK, ModBlocks.MYCELIUM_VERTICAL_SLAB, Blocks.MYCELIUM)) {
                world.setBlockState(pos, source.getDefaultState(), Block.FORCE_STATE);
                tick(world, pos);
                ctx.assertTrue(east.chunkLoads == 0 && !world.isChunkLoaded(pos.east()), "伝播で東隣をロードした " + source);
            }
            world.setBlockState(pos, ModBlocks.DIRT_SLAB.getDefaultState(), Block.FORCE_STATE);
            for (var source : List.of(ModBlocks.GRASS_SLAB, Blocks.GRASS_BLOCK)) {
                world.setBlockState(pos.west(), source.getDefaultState(), Block.FORCE_STATE);
                tick(world, pos.west());
                ctx.assertTrue(world.getBlockState(pos).isOf(ModBlocks.DIRT_SLAB) && east.chunkLoads == 0
                        && !world.isChunkLoaded(pos.east()), "境界での置換が隣をロードした");
            }
            world.setBlockState(pos.west(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            var grass = ModBlocks.GRASS_SLAB.getDefaultState();
            world.setBlockState(pos, grass, Block.FORCE_STATE);
            ((Fertilizable)grass.getBlock()).grow(world, Random.create(SEED), pos, grass);
            ctx.assertTrue(east.chunkLoads == 0 && !world.isChunkLoaded(pos.east()), "骨粉で東隣をロードした");
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void naturalChangesSurviveChunkReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.south(1024)));
        var pos = chunk.getBlockPos(8, ctx.getAbsolutePos(POS).getY() + 8, 8);
        var target = new Half(Direction.WEST, true);
        var buried = new Half(Direction.DOWN, true);
        var dest = pos.east();
        var other = pos.south();
        target.put(world, dest, Blocks.DIRT);
        var otherHalf = target.partner(world, dest);
        world.setBlockState(pos, Blocks.GRASS_BLOCK.getDefaultState(), Block.FORCE_STATE);
        tick(world, pos);
        ctx.assertTrue(target.get(world, dest).sourceBlock() == Blocks.GRASS_BLOCK, "保存前に伝播");
        world.setBlockState(dest.up(), Blocks.SNOW.getDefaultState());
        buried.put(world, other, Blocks.MYCELIUM);
        tick(world, other);
        ctx.assertTrue(buried.get(world, other).sourceBlock() == Blocks.DIRT, "保存前に土に戻る");
        // Stage 6 の保存セルには伝播用の外側プロパティ値がない。
        world.setBlockState(dest, world.getBlockState(dest).with(AbstractDoubleSlabBlock.NEGATIVE_SLAB,
                DoubleSlabVariant.NORMAL), Block.FORCE_STATE);
        var original = world.getBlockEntity(dest);
        var unload = new ReplacementProbe(world, dest, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(unload.chunkUnloads > 0 && !world.isChunkLoaded(dest), "アンロード待ち");
        }).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() -> {
            ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong())
                    && target.get(world, dest).state().get(Properties.SNOWY), "雪を再計算するまで待つ");
        }).createAndAddReported(() -> {
            try (unload) {
                ctx.assertTrue(original != world.getBlockEntity(dest) && target.get(world, dest).sourceBlock() == Blocks.GRASS_BLOCK
                        && target.get(world, dest).side() == Direction.WEST && target.partner(world, dest) == otherHalf
                        && buried.get(world, other).sourceBlock() == Blocks.DIRT
                        && buried.partner(world, other).isOf(ForeignSlabs.HORIZONTAL), "再読込後の形・素材・相方");
                ctx.assertTrue(world.getBlockState(dest).hasRandomTicks() && unload.neighbors == 0, "旧形式の草に隣通知なしで tick を登録");
                ComponentPersistenceGameTests.checkNetworkAt(ctx, dest);
                for (var at : List.of(dest.up(), dest, other, pos)) world.setBlockState(at, Blocks.AIR.getDefaultState());
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void seededVegetationDestinations(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(8));
        var half = new Half(Direction.SOUTH, true);
        for (BlockPos floor : BlockPos.iterate(pos.add(-2, 0, -2), pos.add(2, 0, 2))) {
            half.put(world, floor.toImmutable(), Blocks.GRASS_BLOCK);
        }
        Map<BlockPos, BlockState> first = null;
        for (int pass = 0; pass < 2; pass++) {
            var state = world.getBlockState(pos);
            ((Fertilizable)state.getBlock()).grow(world, Random.create(SEED), pos, state);
            Map<BlockPos, BlockState> plants = new LinkedHashMap<>();
            for (BlockPos at : BlockPos.iterate(pos.add(-2, 1, -2), pos.add(2, 2, 2))) {
                var plant = world.getBlockState(at);
                if (!plant.isAir()) plants.put(at.toImmutable(), plant);
            }
            ctx.assertTrue(plants.containsKey(pos.up()) && plants.size() > 1, "周囲にも植生ができる");
            if (first != null) ctx.assertTrue(plants.equals(first), "同じ乱数で同じ場所に同じ植物");
            for (var at : plants.keySet()) world.setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            first = plants;
        }
        ctx.complete();
    }

    private static double surfaceHeight(VoxelShape shape, double x, double z) {
        return shape.getBoundingBoxes().stream().filter(b -> x >= b.minX && x < b.maxX && z >= b.minZ && z < b.maxZ)
                .mapToDouble(b -> b.maxY).max().orElseThrow();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void pathAndSoulSandKeepTheirSurfaceHeights(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var events = listen(ctx, POS);
        for (Direction dir : Direction.Type.HORIZONTAL) {
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            boolean positive = dir.getDirection() == Direction.AxisDirection.POSITIVE;
            Block path = ModBlocks.DIRT_PATH_VERTICAL_SLAB;
            Block sand = ModBlocks.SOUL_SAND_VERTICAL_SLAB;
            ComponentRefGameTests.placeVerticalDouble(ctx, POS, positive ? path : sand, positive ? sand : path,
                    dir.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
            BlockState state = world.getBlockState(pos);
            var shape = state.getCollisionShape(world, pos);
            double x = 0.5 + dir.getOffsetX() * 0.25;
            double z = 0.5 + dir.getOffsetZ() * 0.25;
            ctx.assertTrue(surfaceHeight(shape, x, z) == 15 / 16.0
                    && surfaceHeight(shape, 1 - x, 1 - z) == 14 / 16.0, "道と魂の砂の高さ " + dir);
            for (var cover : List.of(Blocks.OAK_FENCE_GATE.getDefaultState(), Blocks.STONE_SLAB.getDefaultState()
                    .with(Properties.SLAB_TYPE, SlabType.TOP))) {
                world.setBlockState(pos.up(), cover, Block.NOTIFY_ALL);
                state.scheduledTick(world, pos, Random.create(SEED));
                ctx.assertTrue(new Half(dir, true).get(world, pos).block() == path, "ゲートと上付きハーフの下で道が残る " + dir);
            }
            var cover = ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, dir);
            world.setBlockState(pos.up(), cover, Block.NOTIFY_ALL);
            events.clear();
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                state.scheduledTick(world, pos, Random.create(SEED));
                var raised = world.getBlockState(pos).getCollisionShape(world, pos);
                ctx.assertTrue(surfaceHeight(raised, x, z) == 1
                        && surfaceHeight(raised, 1 - x, 1 - z) == 14 / 16.0, "道側だけ土の高さに戻る " + dir);
                ctx.assertTrue(events.equals(List.of(GameEvent.BLOCK_CHANGE)) && probe.flattenSounds == 0, "道が戻る効果");
            }
        }
        ctx.complete();
    }

    private static ActionResult use(PlayerEntity player, ItemStack stack, BlockPos pos, Vec3d point, Direction face) {
        player.setStackInHand(Hand.MAIN_HAND, stack);
        return stack.useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND, new BlockHitResult(point, face, pos, false)));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "farmland")
    public void hoeChangesOnlyTheHitHalf(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var hoe = new ItemStack(Items.DIAMOND_HOE);
        var events = listen(ctx, POS);
        for (var half : halves()) {
            for (Block source : List.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.DIRT_PATH, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.MYCELIUM)) {
                // A path below another horizontal half already normalizes to dirt when stacked.
                if (!half.exposed() && source == Blocks.DIRT_PATH) continue;
                half.put(world, pos, source);
                BlockState partner = half.partner(world, pos);
                int damage = hoe.getDamage();
                boolean eligible = half.exposed() && source != Blocks.PODZOL && source != Blocks.MYCELIUM;
                events.clear();
                try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                    var result = use(player, hoe, pos, half.hit(pos), Direction.NORTH);
                    ctx.assertTrue(result.isAccepted() == eligible && hoe.getDamage() - damage == (eligible ? 1 : 0)
                            && probe.tillSounds == (eligible ? 1 : 0)
                            && events.equals(eligible ? List.of(GameEvent.BLOCK_CHANGE) : List.of()), "hoe feedback " + half + source);
                }
                Block expected = eligible ? (source == Blocks.COARSE_DIRT ? Blocks.DIRT : Blocks.FARMLAND) : source;
                var changed = half.get(world, pos);
                ctx.assertTrue(changed.sourceBlock() == expected && changed.side() == half.side
                        && half.partner(world, pos) == partner, "hoe changed wrong half " + half + source);
                if (expected == Blocks.FARMLAND) {
                    double height = half.side == Direction.DOWN ? 7 / 16.0 : 15 / 16.0;
                    ctx.assertTrue(changed.state().get(FarmlandBlock.MOISTURE) == 0
                            && changed.state().getCollisionShape(world, pos).getMax(Direction.Axis.Y) == height, "tilled surface " + half);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "farmland")
    public void hoeChecksCoverAndRootedDirtException(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var hoe = new ItemStack(Items.DIAMOND_HOE);
        for (Direction side : Direction.Type.HORIZONTAL) {
            var half = new Half(side, true);
            half.put(world, pos, Blocks.DIRT);
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState());
            ctx.assertFalse(use(player, hoe, pos, half.hit(pos), Direction.DOWN).isAccepted(), "underside");
            var cover = ModBlocks.STONE_VERTICAL_SLAB.getDefaultState();
            world.setBlockState(pos.up(), cover.with(VerticalSlabBlock.FACING, side));
            ctx.assertFalse(use(player, hoe, pos, half.hit(pos), Direction.UP).isAccepted(), "blocked on selected side");
            world.setBlockState(pos.up(), cover.with(VerticalSlabBlock.FACING, side.getOpposite()));
            ctx.assertTrue(use(player, hoe, pos, half.hit(pos), Direction.UP).isAccepted(), "open on selected side");
        }
        world.setBlockState(pos.up(), Blocks.STONE.getDefaultState());
        for (var half : halves()) {
            half.put(world, pos, Blocks.ROOTED_DIRT);
            int damage = hoe.getDamage();
            var partner = half.partner(world, pos);
            ctx.assertTrue(use(player, hoe, pos, half.hit(pos), Direction.DOWN).isAccepted()
                    && half.get(world, pos).sourceBlock() == Blocks.DIRT && half.partner(world, pos) == partner
                    && hoe.getDamage() == damage + 1, "rooted dirt " + half);
            var roots = world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(2), e -> e.getStack().isOf(Items.HANGING_ROOTS));
            ctx.assertTrue(roots.size() == 1 && roots.getFirst().getStack().getCount() == 1, "one hanging root " + half);
            roots.getFirst().discard();
        }
        world.setBlockState(pos.up(), Blocks.AIR.getDefaultState());
        world.setBlockState(pos, ModBlocks.COARSE_DIRT_SLAB.getDefaultState().with(Properties.WATERLOGGED, true));
        for (Block expected : List.of(ModBlocks.DIRT_SLAB, ModBlocks.FARMLAND_SLAB)) {
            use(player, hoe, pos, Vec3d.ofCenter(pos), Direction.UP);
            ctx.assertTrue(world.getBlockState(pos).isOf(expected) && world.getBlockState(pos).get(Properties.WATERLOGGED), "two uses preserve water");
        }
        world.setBlockState(pos, Blocks.DIRT.getDefaultState());
        ctx.assertTrue(use(player, hoe, pos, Vec3d.ofCenter(pos), Direction.UP).isAccepted()
                && world.getBlockState(pos).isOf(Blocks.FARMLAND), "vanilla full block");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "farmland")
    public void farmlandBreaksIntoMatchingDirt(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var silk = new ItemStack(Items.DIAMOND_SHOVEL);
        silk.addEnchantment(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SILK_TOUCH), 1);
        for (var tool : List.of(ItemStack.EMPTY, silk)) {
            var cause = MutationCause.survivalBreak(player, tool);
            for (var half : halves()) {
                if (!half.exposed()) continue;
                var ref = half.put(world, pos, Blocks.FARMLAND);
                var partner = half.partner(world, pos);
                var result = ComponentMutations.removeComponent(world, ref, cause);
                var dirt = half.horizontal() ? ModBlocks.DIRT_SLAB : ModBlocks.DIRT_VERTICAL_SLAB;
                ctx.assertTrue(result.drops().size() == 1 && result.drops().getFirst().isOf(dirt.asItem())
                        && result.drops().getFirst().getCount() == 1, "one dirt half " + half);
                if (partner != null) ctx.assertTrue(world.getBlockState(pos).isOf(partner.getBlock()), "partner after digging");
            }
            for (var doubled : List.of(ModBlocks.FARMLAND_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.DOUBLE),
                    ModBlocks.FARMLAND_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.IS_DOUBLE, true))) {
                var drops = Block.getDroppedStacks(doubled, world, pos, null, player, tool);
                Block dirt = doubled.isOf(ModBlocks.FARMLAND_SLAB) ? ModBlocks.DIRT_SLAB : ModBlocks.DIRT_VERTICAL_SLAB;
                ctx.assertTrue(drops.size() == 1 && drops.getFirst().isOf(dirt.asItem()) && drops.getFirst().getCount() == 2,
                        "native double drops both halves");
            }
            for (var axis : VerticalSlabAxis.values()) {
                ComponentRefGameTests.placeVerticalDouble(ctx, POS, ModBlocks.FARMLAND_VERTICAL_SLAB, ModBlocks.FARMLAND_VERTICAL_SLAB, axis);
                var drops = ComponentMutations.removeAll(world, pos, cause).drops();
                ctx.assertTrue(drops.stream().allMatch(drop -> drop.isOf(ModBlocks.DIRT_VERTICAL_SLAB.asItem()))
                        && drops.stream().mapToInt(ItemStack::getCount).sum() == 2, "whole farmland pair");
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "farmland")
    public void coveringBottomFarmlandChangesOnlyBuriedHalf(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var bottom = ModBlocks.FARMLAND_SLAB.getDefaultState().with(FarmlandBlock.MOISTURE, 6);
        var top = ModBlocks.FARMLAND_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.TOP).with(FarmlandBlock.MOISTURE, 7);
        world.setBlockState(pos, bottom);
        var result = AbstractDoubleSlabBlock.stack(world, pos, bottom, top, false, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState());
        ctx.assertTrue(result != null && ComponentLookup.get(world, pos, ComponentLocation.NEGATIVE).orElseThrow().state().isOf(ModBlocks.DIRT_SLAB)
                && ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow().state() == top, "buried farmland and wet partner");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void shovelHitAndFeedback(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var tool = new ItemStack(Items.DIAMOND_SHOVEL);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var events = listen(ctx, POS);
        for (var half : halves()) for (Block material : List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.ROOTED_DIRT)) {
            half.put(world, pos, material);
            var partner = half.partner(world, pos);
            int damage = tool.getDamage();
            events.clear();
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                boolean success = use(player, tool, pos, half.hit(pos), Direction.NORTH).isAccepted();
                ctx.assertTrue(success == half.exposed() && probe.flattenSounds == (success ? 1 : 0)
                        && tool.getDamage() - damage == (success ? 1 : 0) && events.equals(success ? List.of(GameEvent.BLOCK_CHANGE) : List.of()),
                        "シャベルの効果 " + half + material + " " + probe.flattenSounds + "/" + tool.getDamage() + events);
                ctx.assertTrue(half.get(world, pos).sourceBlock() == (success ? Blocks.DIRT_PATH : material) && half.partner(world, pos) == partner,
                        "シャベルの対象 " + half + material);
            }
        }
        ctx.dontExpectItemAt(Items.HANGING_ROOTS, POS, 2);
        for (Direction dir : Direction.Type.HORIZONTAL) {
            var half = new Half(dir, true);
            half.put(world, pos, Blocks.ROOTED_DIRT);
            for (BlockState cover : List.of(Blocks.AIR.getDefaultState(), Blocks.STONE.getDefaultState(),
                    ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, dir))) {
                world.setBlockState(pos.up(), cover, Block.FORCE_STATE);
                Direction face = cover.isAir() ? Direction.DOWN : Direction.UP;
                ctx.assertFalse(use(player, tool, pos, half.hit(pos), face).isAccepted(), "塞がれた道・下面 " + cover);
            }
            world.setBlockState(pos.up(), ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, dir.getOpposite()), Block.FORCE_STATE);
            ctx.assertTrue(use(player, tool, pos, half.hit(pos), Direction.UP).isAccepted(), "反対側の上は空き");
        }
        world.setBlockState(pos, Blocks.CAMPFIRE.getDefaultState(), Block.FORCE_STATE);
        ctx.assertTrue(use(player, tool, pos, Vec3d.ofCenter(pos), Direction.UP).isAccepted() && !world.getBlockState(pos).get(Properties.LIT), "焚き火を消す");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void boneMealSelectsGrassAndUsesVanillaFeedback(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        for (var half : halves()) {
            world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            half.put(world, pos, Blocks.GRASS_BLOCK);
            var partner = half.partner(world, pos);
            if (half.paired) {
                var stack = new ItemStack(Items.BONE_MEAL, 2);
                var other = new Half(half.side.getOpposite(), true);
                ctx.assertFalse(use(player, stack, pos, other.hit(pos), Direction.NORTH).isAccepted(), "相方に骨粉 " + half);
                ctx.assertTrue(stack.getCount() == 2, "失敗時の消費");
            }
            var stack = new ItemStack(Items.BONE_MEAL, 2);
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                boolean success = use(player, stack, pos, half.hit(pos), Direction.NORTH).isAccepted();
                ctx.assertTrue(success == half.exposed() && stack.getCount() == (success ? 1 : 2)
                        && probe.boneMealEffects == (success ? 1 : 0), "骨粉の消費と効果 " + half);
                ctx.assertTrue(!world.getBlockState(pos.up()).isAir() == success && half.partner(world, pos) == partner, "植生と相方 " + half);
            }
            world.setBlockState(pos.up(), Blocks.STONE.getDefaultState(), Block.FORCE_STATE);
            ctx.assertFalse(use(player, stack, pos, half.hit(pos), Direction.UP).isAccepted(), "塞がれた草に骨粉");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "soil")
    public void dispenserFertilizesExposedGrass(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (int i = 0; i < 2; i++) {
            BlockPos floor = pos.south(i * 2);
            new Half(i == 0 ? Direction.WEST : Direction.DOWN, true).put(world, floor, Blocks.GRASS_BLOCK);
            BlockPos dispenser = floor.west();
            world.setBlockState(dispenser, Blocks.DISPENSER.getDefaultState().with(DispenserBlock.FACING, Direction.EAST));
            ((DispenserBlockEntity)world.getBlockEntity(dispenser)).setStack(0, new ItemStack(Items.BONE_MEAL, 2));
            world.setBlockState(dispenser.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        }
        ctx.waitAndRun(7, () -> {
            for (int i = 0; i < 2; i++) {
                BlockPos floor = pos.south(i * 2);
                var disp = (DispenserBlockEntity)world.getBlockEntity(floor.west());
                ctx.assertTrue(disp.getStack(0).getCount() == i + 1 && world.getBlockState(floor.up()).isAir() == (i == 1), "ディスペンサー " + i);
            }
            ctx.complete();
        });
    }
}
