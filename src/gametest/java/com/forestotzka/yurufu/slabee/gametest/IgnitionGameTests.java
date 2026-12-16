package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.Flammability;
import com.forestotzka.yurufu.slabee.gametest.mixin.FireBlockInvoker;
import com.forestotzka.yurufu.slabee.gametest.mixin.LavaFluidInvoker;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FireBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.GameRules;

import java.util.Map;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class IgnitionGameTests implements FabricGameTest {
    private static final FireBlockInvoker FIRE = (FireBlockInvoker) Blocks.FIRE;
    private static final LavaFluidInvoker LAVA = (LavaFluidInvoker) Fluids.LAVA;
    private static final BlockPos CENTER = new BlockPos(2, 5, 2);
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void vanillaDoubleUsesOriginalFuelOnEveryFace(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER.up(15));
        for (var slab : new Block[]{Blocks.OAK_SLAB, Blocks.BAMBOO_MOSAIC_SLAB, Blocks.CRIMSON_SLAB, Blocks.WARPED_SLAB,
                Blocks.PETRIFIED_OAK_SLAB, Blocks.STONE_SLAB}) {
            var full = slab.getDefaultState().with(Properties.SLAB_TYPE, SlabType.DOUBLE);
            world.setBlockState(pos, full);
            var material = ModBlockMap.toOriginal(slab);
            for (var face : Direction.values()) {
                ctx.assertTrue(FIRE.airChance(world, pos.offset(face)) == FlammableBlockRegistry.getDefaultInstance().get(material).getBurnChance()
                        && LAVA.canLight(world, pos.offset(face)) == material.getDefaultState().isBurnable(), slab + "/" + face);
            }
        }
        ctx.complete();
    }

    private static final Map<Direction, BooleanProperty> FACES = Map.of(
            Direction.NORTH, FireBlock.NORTH, Direction.SOUTH, FireBlock.SOUTH,
            Direction.WEST, FireBlock.WEST, Direction.EAST, FireBlock.EAST, Direction.UP, FireBlock.UP);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void sourceTablesAndWaterloggedSingles(TestContext ctx) {
        var registry = FlammableBlockRegistry.getDefaultInstance();
        for (Block slab : Registries.BLOCK) {
            if (!ModBlockMap.isMappedSlab(slab) && !ModBlockMap.isMappedVerticalSlab(slab)) continue;
            var source = ModBlockMap.toOriginal(slab);
            var state = slab.getDefaultState();
            var rates = registry.get(source);
            ctx.assertTrue(registry.get(slab).equals(rates) && FIRE.flammable(state) == (rates.getBurnChance() > 0)
                    && FIRE.spreadChance(state) == rates.getSpreadChance(), "燃焼表 " + slab);
            var wet = state.with(Properties.WATERLOGGED, true);
            ctx.assertTrue(!FIRE.flammable(wet) && FIRE.spreadChance(wet) == 0, "水没 " + slab);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void fabricSourceOverridesAndForeignHalves(TestContext ctx) {
        var registry = FlammableBlockRegistry.getDefaultInstance();
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var vanilla = registry.get(Blocks.OAK_SLAB);
        try {
            registry.add(Blocks.OAK_PLANKS, 13, 27);
            registry.add(ForeignSlabs.VERTICAL, 19, 7);
            var wood = half(Blocks.OAK_PLANKS, Direction.EAST);
            ctx.assertTrue(FIRE.flammable(wood) && FIRE.spreadChance(wood) == 27
                    && registry.get(ModBlocks.OAK_VERTICAL_SLAB).equals(registry.get(Blocks.OAK_PLANKS)),
                    "後から登録した元の値");
            ctx.assertTrue(registry.get(Blocks.OAK_SLAB).equals(vanilla), "通常のハーフの表");
            pair(world, pos, Direction.EAST, wood, ForeignSlabs.VERTICAL.getDefaultState());
            ctx.assertTrue(FIRE.airChance(world, pos.east()) == 13 && FIRE.airChance(world, pos.west()) == 19
                    && FIRE.airChance(world, pos.up()) == 19, "接触面の最大値と他 MOD の登録");
            ctx.assertTrue(!LAVA.canLight(world, pos.west()) && LAVA.canLight(world, pos.east()),
                    "溶岩は火の表とは独立した burnable 設定を使う");
        } finally {
            registry.clear(ForeignSlabs.VERTICAL);
            registry.clear(Blocks.OAK_PLANKS);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void projectedFacesAndFireStates(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var fire = Blocks.FIRE.getDefaultState();
        for (var woodSide : Direction.values()) {
            var wood = half(Blocks.OAK_LOG, woodSide);
            var dryFuel = FlammableBlockRegistry.getDefaultInstance().get(Blocks.OAK_LOG).getBurnChance();
            pair(world, pos, woodSide, wood, half(Blocks.CRIMSON_PLANKS, woodSide.getOpposite()));
            var outer = world.getBlockState(pos);
            for (var face : Direction.values()) {
                var air = pos.offset(face);
                var label = woodSide + "/" + face;
                boolean woodExposed = face != woodSide.getOpposite();
                var halves = Flammability.contacted(world, pos, outer, face);
                ctx.assertTrue(halves.size() == (face.getAxis() == woodSide.getAxis() ? 1 : 2)
                        && halves.stream().anyMatch(ref -> ref.side() == woodSide) == woodExposed, "投影 " + label);
                ctx.assertTrue(FIRE.airChance(world, air) == (woodExposed ? dryFuel : 0), "空きセルの着火値 " + label);
                ctx.assertTrue(LAVA.canLight(world, air) == woodExposed, "溶岩 " + label);
                boolean floor = face == Direction.UP && outer.isSideSolidFullSquare(world, pos, Direction.UP);
                ctx.assertTrue(fire.canPlaceAt(world, air) == (woodExposed || floor), "生存 " + label);
                if (face != Direction.UP) {
                    var shape = AbstractFireBlock.getState(world, air);
                    for (var entry : FACES.entrySet()) {
                        ctx.assertTrue(shape.get(entry.getValue()) == (woodExposed && entry.getKey() == face.getOpposite()),
                                "火の面 " + label + "/" + entry.getKey());
                    }
                }
            }
            world.setBlockState(pos, wood, Block.FORCE_STATE);
            for (var face : Direction.values()) {
                ctx.assertTrue(Flammability.contacted(world, pos, wood, face).size() == 1
                        && FIRE.airChance(world, pos.offset(face)) == dryFuel && LAVA.canLight(world, pos.offset(face)),
                        "単体 " + woodSide + "/" + face);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void fireOnPartialFloorAndVanillaControls(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        // 床が全面支持しないとき、床の燃料があれば平らな火、なければ西の壁に付く。
        world.setBlockState(pos.up().west(), Blocks.OAK_PLANKS.getDefaultState());
        for (Block material : new Block[]{Blocks.WHITE_WOOL, Blocks.STONE}) {
            pair(world, pos, Direction.EAST, half(material, Direction.EAST), half(Blocks.DIRT_PATH, Direction.WEST));
            ctx.assertTrue(!world.getBlockState(pos).isSideSolidFullSquare(world, pos, Direction.UP), "土の道の低い上面");
            var shape = AbstractFireBlock.getState(world, pos.up());
            ctx.assertTrue(shape.get(FireBlock.WEST) == (material == Blocks.STONE), "ダブルの床 " + material);
        }
        world.setBlockState(pos.up().west(), Blocks.AIR.getDefaultState());
        for (Block block : new Block[]{Blocks.OAK_PLANKS, Blocks.STONE, Blocks.OAK_SLAB, Blocks.WARPED_SLAB}) {
            var state = block.getDefaultState();
            world.setBlockState(pos, state);
            ctx.assertTrue(FIRE.airChance(world, pos.north()) == FlammableBlockRegistry.getDefaultInstance().get(block).getBurnChance()
                    && LAVA.canLight(world, pos.north()) == state.isBurnable(), "バニラの対照 " + block);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void agedFireAndVanillaConsumption(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var aged = Blocks.FIRE.getDefaultState().with(FireBlock.AGE, 15);
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            // 横にも燃料を置き、周辺チェックを通ってから年齢15の床チェックへ進める。
            world.setBlockState(pos.up().east(), Blocks.OAK_PLANKS.getDefaultState());
            for (var woodSide : new Direction[]{Direction.UP, Direction.DOWN}) {
                pair(world, pos, woodSide, half(Blocks.OAK_LOG, woodSide), half(Blocks.STONE, woodSide.getOpposite()));
                world.setBlockState(pos.up(), aged, Block.FORCE_STATE);
                aged.scheduledTick(world, pos.up(), new CheckedRandom(0) {
                    @Override public int nextInt(int bound) { return bound == 4 ? 0 : bound - 1; }
                });
                ctx.assertTrue(world.getBlockState(pos.up()).isOf(Blocks.FIRE) == (woodSide == Direction.UP), "年齢15 " + woodSide);
                var outer = world.getBlockState(pos);
                FIRE.burn(world, pos, 1, new CheckedRandom(42), 5);
                ctx.assertTrue(world.getBlockState(pos) == outer, "ダブルを丸ごと燃やした");
            }
            var single = ModBlocks.OAK_LOG_SLAB.getDefaultState();
            for (var state : new BlockState[]{single, Blocks.OAK_SLAB.getDefaultState()}) {
                world.setBlockState(pos, state, Block.FORCE_STATE);
                FIRE.burn(world, pos, 1, new CheckedRandom(42), 5);
                ctx.assertTrue(world.getBlockState(pos) != state, "バニラの単体燃焼 " + state);
                var wet = state.with(Properties.WATERLOGGED, true);
                world.setBlockState(pos, wet, Block.FORCE_STATE);
                FIRE.burn(world, pos, 1, new CheckedRandom(42), 5);
                ctx.assertTrue(world.getBlockState(pos) == wet, "水没した単体の保持");
            }
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition")
    public void lavaPlacesFireOnlyAtExposedFuel(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            for (boolean walk : new boolean[]{false, true}) {
                var face = walk ? Direction.WEST : Direction.UP;
                var air = pos.offset(face);
                var lava = walk ? air.down() : pos.west();
                world.setBlockState(lava, Blocks.LAVA.getDefaultState(), Block.FORCE_STATE);
                for (var side : new Direction[]{face, face.getOpposite()}) {
                    pair(world, pos, side, half(Blocks.OAK_PLANKS, side), half(Blocks.WARPED_PLANKS, side.getOpposite()));
                    world.setBlockState(air, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
                    // 上昇探索はまっすぐ1段、地表探索は3回とも東隣を選ぶ。
                    Fluids.LAVA.getDefaultState().onRandomTick(world, lava, new CheckedRandom(0) {
                        int calls;
                        @Override public int nextInt(int bound) {
                            if (calls++ == 0) return walk ? 1 : 0;
                            return !walk && calls % 2 == 0 ? 2 : 1;
                        }
                    });
                    ctx.assertTrue(world.getBlockState(air).isOf(Blocks.FIRE) == (side == face), "溶岩着火 " + face + "/" + side);
                }
                world.setBlockState(lava, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            }
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "ignition", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void mixedFuelAfterChunkReload(TestContext ctx) {
        ServerWorld world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(CENTER.south(1024)));
        var pos = chunk.getBlockPos(8, ctx.getAbsolutePos(CENTER).getY(), 8);
        pair(world, pos, Direction.NORTH, half(Blocks.WHITE_WOOL, Direction.NORTH), half(Blocks.PETRIFIED_OAK_SLAB, Direction.SOUTH));
        var original = world.getBlockEntity(pos);
        int chance = FlammableBlockRegistry.getDefaultInstance().get(Blocks.WHITE_WOOL).getBurnChance();
        checkSavedSides(ctx, pos, chance);
        var unload = new ReplacementProbe(world, pos, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(unload.chunkUnloads > 0 && !world.isChunkLoaded(pos), "アンロード待ち")
        ).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() ->
                ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "読み込み待ち")
        ).createAndAddReported(() -> {
            try (unload) {
                ctx.assertTrue(world.getBlockEntity(pos) != original, "元の BE が残っている");
                checkSavedSides(ctx, pos, chance);
                world.setBlockState(pos, Blocks.AIR.getDefaultState());
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    private static void checkSavedSides(TestContext ctx, BlockPos pos, int chance) {
        var world = ctx.getWorld();
        ctx.assertTrue(chance > 0 && FIRE.airChance(world, pos.north()) == chance && FIRE.airChance(world, pos.south()) == 0
                && LAVA.canLight(world, pos.north()) && !LAVA.canLight(world, pos.south()), "保存セルの燃焼面");
    }
}
