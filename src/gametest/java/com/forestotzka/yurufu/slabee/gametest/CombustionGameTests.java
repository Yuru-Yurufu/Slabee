package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.component.MutationResult.Outcome;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.event.GameEvent;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.rolls;

public class CombustionGameTests implements FabricGameTest {
    private static final BlockPos CENTER = new BlockPos(2, 4, 2);

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void vanillaOakBurnsBySlot(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var oak = Blocks.OAK_SLAB.getDefaultState();
        var full = oak.with(SlabBlock.TYPE, SlabType.DOUBLE);
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        for (var expected : new BlockState[]{oak.with(SlabBlock.TYPE, SlabType.TOP), oak.with(SlabBlock.TYPE, SlabType.BOTTOM),
                Blocks.FIRE.getDefaultState().with(FireBlock.AGE, 8), Blocks.AIR.getDefaultState()}) {
            world.setBlockState(pos, full);
            var random = rolls(expected == oak.with(SlabBlock.TYPE, SlabType.TOP) ? 99 : 0,
                    expected == oak.with(SlabBlock.TYPE, SlabType.BOTTOM) ? 99 : 0, expected.isAir() ? 5 : 4, 4);
            var result = FireComponents.burn(world, pos, full, Direction.NORTH, 100, random, 7);
            ctx.assertTrue(result.finalState() == expected && world.getBlockState(pos) == expected, "木の燃焼後 " + expected);
        }

        // The scheduled fire contacts the pair from below, so only its bottom can burn.
        var fire = pos.down();
        world.setBlockState(fire.down(), Blocks.NETHERRACK.getDefaultState());
        world.setBlockState(pos, full);
        world.setBlockState(fire, Blocks.FIRE.getDefaultState());
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            world.getBlockState(fire).scheduledTick(world, fire, new CheckedRandom(0) {
                @Override public int nextInt(int bound) { return 0; }
            });
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.assertTrue(world.getBlockState(pos) == oak.with(SlabBlock.TYPE, SlabType.TOP), "下からの着火");
        ctx.assertTrue(world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1), e -> true).isEmpty(), "燃焼ドロップ");
        ctx.complete();
    }

    private static void woodenPair(ServerWorld world, BlockPos pos) {
        pair(world, pos, Direction.UP, half(Blocks.OAK_LOG, Direction.UP), half(Blocks.WHITE_WOOL, Direction.DOWN));
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void burnOncePerCell(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var events = SlabeeTestUtil.listen(ctx, CENTER);
        world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
        record Case(int positive, int negative, int replacement, Block expected, int removed) {}
        for (var c : new Case[]{
                new Case(99, 99, 0, ModBlocks.DOUBLE_SLAB_BLOCK, 0),
                new Case(0, 99, 0, ModBlocks.WHITE_WOOL_SLAB, 1),
                new Case(99, 0, 0, ModBlocks.OAK_LOG_SLAB, 1),
                new Case(0, 0, 5, Blocks.AIR, 2),
                new Case(0, 0, 4, Blocks.FIRE, 2)}) {
            woodenPair(world, pos);
            events.clear();
            try (var probe = new ReplacementProbe(world, pos, () -> {
                ctx.assertTrue(world.getBlockState(pos).isOf(c.expected()) && world.getBlockEntity(pos) == null,
                        "途中の状態を通知 " + c);
            })) {
                var result = FireComponents.burn(world, pos, world.getBlockState(pos), Direction.NORTH, 100,
                        rolls(c.positive(), c.negative(), c.replacement(), 4), 7);
                var finalState = world.getBlockState(pos);
                var expectedOutcome = switch (c.removed()) {
                    case 0 -> Outcome.NO_CHANGE;
                    case 1 -> Outcome.SINGLEIZED;
                    default -> c.expected() == Blocks.AIR ? Outcome.CELL_CLEARED : Outcome.IGNITED;
                };
                ctx.assertTrue(result.outcome() == expectedOutcome && result.finalState() == finalState
                        && result.removed().size() == c.removed(), "燃焼結果の内訳 " + c);
                ctx.assertTrue(finalState.isOf(c.expected()), "燃焼結果 " + c + "/" + finalState);
                if (c.removed() == 1) ctx.assertTrue(finalState.get(SlabBlock.TYPE) ==
                        (c.positive() == 0 ? SlabType.BOTTOM : SlabType.TOP), "残ったスロット");
                if (c.expected() == Blocks.FIRE) ctx.assertTrue(finalState.get(FireBlock.AGE) == 8, "火の年齢");
                int changes = c.removed() == 0 ? 0 : 1;
                ctx.assertTrue(probe.writes == changes && probe.listeners == changes && probe.neighbors == changes,
                        "書き込みと通知 " + probe.writes + "/" + probe.listeners + "/" + probe.neighbors);
                ctx.assertTrue(events.stream().filter(GameEvent.BLOCK_DESTROY::equals).count() == c.removed(), "燃えた枚数とイベント");
                ctx.assertTrue(world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(1), e -> true).isEmpty(), "燃焼ドロップ");
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void clearedCellConditions(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER.up(12));
        float rain = world.getRainGradient(1);
        try {
            world.setRainGradient(0);
            for (int stage = 0; stage < 4; stage++) {
                world.setBlockState(pos.down(), (stage == 0 ? Blocks.AIR : Blocks.SOUL_SOIL).getDefaultState());
                if (stage == 2) world.setRainGradient(1);
                if (stage == 3) world.setBlockState(pos.up(2), Blocks.GLASS.getDefaultState());
                woodenPair(world, pos);
                FireComponents.burn(world, pos, world.getBlockState(pos), Direction.NORTH, 100, rolls(0, 0, 0, 0), 0);
                ctx.assertTrue(world.getBlockState(pos).isOf(stage == 1 || stage == 3 ? Blocks.SOUL_FIRE : Blocks.AIR),
                        "支持・魂・雨・屋根 " + stage + "/" + world.getBlockState(pos));
            }
        } finally {
            world.setRainGradient(rain);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void scheduledFireOnlyBurnsContactedSlots(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var fire = pos.west();
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            world.setBlockState(fire.down(), Blocks.NETHERRACK.getDefaultState());
            world.setBlockState(fire, Blocks.FIRE.getDefaultState());
            pair(world, pos, Direction.EAST, half(Blocks.OAK_LOG, Direction.EAST), half(Blocks.WHITE_WOOL, Direction.WEST));
            world.getBlockState(fire).scheduledTick(world, fire, new CheckedRandom(0) {
                @Override public int nextInt(int bound) { return 0; }
            });
            ctx.assertTrue(world.getBlockState(pos) == half(Blocks.OAK_LOG, Direction.EAST), "東隣の西面だけ燃える");
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void spreadThroughMixedCells(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        var zero = new CheckedRandom(0) {
            @Override public int nextInt(int bound) { return 0; }
        };
        try {
            rule.set(true, world.getServer());
            world.setBlockState(pos.west().down(), Blocks.NETHERRACK.getDefaultState());
            world.setBlockState(pos.down(), Blocks.STONE.getDefaultState());
            world.setBlockState(pos.west(), Blocks.FIRE.getDefaultState());
            woodenPair(world, pos);
            var partner = half(Blocks.WARPED_PLANKS, Direction.EAST);
            pair(world, pos.east(), Direction.EAST, partner, half(Blocks.WHITE_WOOL, Direction.WEST));
            world.getBlockState(pos.west()).scheduledTick(world, pos.west(), zero);
            var fire = world.getBlockState(pos);
            ctx.assertTrue(fire.isOf(Blocks.FIRE), "延焼で2枚を火にする");
            fire.scheduledTick(world, pos, zero);
            ctx.assertTrue(world.getBlockState(pos.east()) == partner, "次のセルの西側だけ焼失");
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void soulContactAndPriority(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        for (var material : new Block[]{Blocks.SOUL_SAND, Blocks.SOUL_SOIL}) {
            for (var side : Direction.values()) {
                var soul = half(material, side);
                var normal = half(Blocks.STONE, side.getOpposite());
                for (boolean single : new boolean[]{true, false}) {
                    if (single) world.setBlockState(pos, soul, Block.FORCE_STATE);
                    else pair(world, pos, side, soul, normal);
                    for (var face : Direction.values()) {
                        var fire = pos.offset(face);
                        boolean expected = face == Direction.UP && (single || side != Direction.DOWN);
                        var selected = AbstractFireBlock.getState(world, fire);
                        ctx.assertTrue(selected.isOf(expected ? Blocks.SOUL_FIRE : Blocks.FIRE)
                                && Blocks.SOUL_FIRE.getDefaultState().canPlaceAt(world, fire) == expected,
                                "魂の接触 " + material + "/" + side + "/" + face + "/" + single);
                    }
                    if (!single) {
                        var refs = ComponentLookup.resolve(world, pos).orElseThrow().components();
                        ctx.assertTrue(refs.stream().anyMatch(r -> r.state() == normal), "魂の選択で相方が変化");
                    }
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void verticalSoulCannotSupportFireFromSideOrAbove(TestContext ctx) {
        var world = ctx.getWorld();
        var fire = ctx.getAbsolutePos(CENTER);
        var floor = fire.down();
        world.setBlockState(fire.east(), half(Blocks.SOUL_SAND, Direction.WEST));
        pair(world, fire.up(), Direction.NORTH, half(Blocks.SOUL_SOIL, Direction.NORTH), half(Blocks.STONE, Direction.SOUTH));

        world.setBlockState(floor, half(Blocks.SOUL_SOIL, Direction.EAST));
        SlabeeTestUtil.placeItemOn(ctx, new ItemStack(Items.FLINT_AND_STEEL), CENTER.down(), Direction.UP, new Vec3d(.75, 1, .5));
        ctx.assertTrue(world.getBlockState(fire).isOf(Blocks.SOUL_FIRE), "真下の縦ハーフで魂の炎を点火");
        world.removeBlock(floor, false);
        ctx.assertTrue(world.isAir(fire), "横と上にソウル系が残っても消火");

        SlabeeTestUtil.placeItemOn(ctx, new ItemStack(Items.FLINT_AND_STEEL), CENTER.east(), Direction.WEST, new Vec3d(0, .5, .5));
        ctx.assertTrue(world.isAir(fire), "支えのない空中には着火できない");
        world.setBlockState(floor, Blocks.STONE.getDefaultState());
        SlabeeTestUtil.placeItemOn(ctx, new ItemStack(Items.FLINT_AND_STEEL), CENTER.down(), Direction.UP, new Vec3d(.5, 1, .5));
        ctx.assertTrue(world.getBlockState(fire).isOf(Blocks.FIRE), "横と上にソウル系があっても石の上は通常の火");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void everlastingExposedMaterial(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            for (Block material : new Block[]{Blocks.MAGMA_BLOCK, Blocks.NETHERRACK}) {
                for (var side : Direction.values()) {
                    for (boolean single : new boolean[]{true, false}) {
                        if (single) world.setBlockState(pos, half(material, side), Block.FORCE_STATE);
                        else pair(world, pos, side, half(material, side), half(Blocks.STONE, side.getOpposite()));
                        var aged = Blocks.FIRE.getDefaultState().with(FireBlock.AGE, 15);
                        world.setBlockState(pos.up(), aged, Block.FORCE_STATE);
                        aged.scheduledTick(world, pos.up(), new CheckedRandom(42));
                        ctx.assertTrue(world.getBlockState(pos.up()).isOf(Blocks.FIRE) == (single || side != Direction.DOWN),
                                "永久燃焼 " + material + "/" + side + "/" + single);
                    }
                }
            }
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void loweredFlintFireAndEntityContact(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(CENTER);
        var bee = ctx.spawnEntity(EntityType.BEE, CENTER.up());
        bee.setBaby(true);
        bee.setNoGravity(true);
        bee.setAiDisabled(true);
        for (var slab : new Block[]{Blocks.STONE_SLAB, ModBlocks.SOUL_SAND_SLAB}) {
            var floor = slab.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
            world.setBlockState(pos, floor);
            world.setBlockState(pos.up().east(), Blocks.OAK_LOG.getDefaultState());
            SlabeeTestUtil.placeItemOn(ctx, new ItemStack(Items.FLINT_AND_STEEL), CENTER, Direction.UP, new Vec3d(.5, .5, .5));
            var fire = world.getBlockState(pos.up());
            ctx.assertTrue(fire == (slab == Blocks.STONE_SLAB ? Blocks.FIRE : Blocks.SOUL_FIRE).getDefaultState(), "床の火 " + fire);
            ctx.assertTrue(LoweredBlocks.lowered(world, pos.up(), fire) && LoweredBlocks.redrawHeight(world, pos, floor,
                    floor.with(SlabBlock.TYPE, SlabType.TOP)) == 1, "モデルと描画セクション");
            var shape = LoweredBlocks.outline(world, pos.up(), fire, fire.getOutlineShape(world, pos.up()));
            ctx.assertTrue(shape.getMin(Direction.Axis.Y) == -.5, "選択枠");
            var from = Vec3d.of(pos).add(.5, .52, -.5);
            var hit = world.raycast(new RaycastContext(from, from.add(0, 0, 2), RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE, ShapeContext.absent()));
            ctx.assertTrue(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos.up()), "床のセルから火を選択");
            for (double h : new double[]{.56, 1.1, 1.6}) {
                bee.refreshPositionAndAngles(pos.getX() + .5, pos.getY() + h, pos.getZ() + .5, 0, 0);
                bee.setFireTicks(-1);
                bee.move(MovementType.SELF, new Vec3d(.005, 0, 0));
                ctx.assertTrue(bee.isOnFire() == (h < 1.5), "火の接触 " + h);
            }
            world.removeBlock(pos.up().east(), false);
            world.removeBlock(pos, false);
            ctx.assertTrue(world.isAir(pos.up()), "床を外すと消火");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void lavaSelectsFireAtTheDestination(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(CENTER);
        var lava = base.west();
        var rule = world.getGameRules().get(GameRules.DO_FIRE_TICK);
        boolean saved = rule.get();
        try {
            rule.set(true, world.getServer());
            world.setBlockState(lava, Blocks.LAVA.getDefaultState(), Block.FORCE_STATE);
            for (int stage = 0; stage < 6; stage++) {
                world.setBlockState(base.down(), Blocks.STONE.getDefaultState());
                world.setBlockState(base, Blocks.OAK_PLANKS.getDefaultState());
                world.setBlockState(base.north(), Blocks.AIR.getDefaultState());
                if (stage == 0) pair(world, base, Direction.EAST, half(Blocks.OAK_PLANKS, Direction.EAST),
                        half(Blocks.SOUL_SAND, Direction.WEST));
                if (stage == 1) world.setBlockState(base.north(), half(Blocks.SOUL_SOIL, Direction.SOUTH));
                if (stage == 2) world.setBlockState(base, Blocks.OAK_SLAB.getDefaultState());
                if (stage == 3) world.setBlockState(base.down(), Blocks.SOUL_SOIL.getDefaultState());
                if (stage == 5) world.setBlockState(base.down(), half(Blocks.SOUL_SOIL, Direction.EAST));
                world.setBlockState(base.up(), Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
                Fluids.LAVA.getDefaultState().onRandomTick(world, lava, rolls(0, 2, 1, 2, 1, 2, 1));
                var fire = world.getBlockState(base.up());
                // 通常ブロックだけの地表探索はバニラが参照する床座標のまま。
                Block expected = switch (stage) {
                    case 0 -> Blocks.SOUL_FIRE;
                    case 3 -> Blocks.AIR; // 木の上では、床座標で選ばれた魂の炎は残れない。
                    default -> Blocks.FIRE;
                };
                ctx.assertTrue(fire.isOf(expected), "溶岩の火の種類 " + stage + "/" + fire);
                ctx.assertTrue(LoweredBlocks.lowered(world, base.up(), fire) == (stage == 2), "溶岩の火の高さ");
            }
        } finally {
            rule.set(saved, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion")
    public void verticalSoulBesidePortalKeepsNormalIgnition(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(CENTER);
        for (int x = -1; x <= 2; x++) {
            for (int y = -1; y <= 3; y++) {
                var block = x == -1 || x == 2 || y == -1 || y == 3 ? Blocks.OBSIDIAN : Blocks.AIR;
                world.setBlockState(base.add(x, y, 0), block.getDefaultState());
            }
        }
        var backing = base.north();
        var partner = half(Blocks.STONE, Direction.NORTH);
        pair(world, backing, Direction.SOUTH, half(Blocks.SOUL_SOIL, Direction.SOUTH), partner);
        ctx.assertTrue(AbstractFireBlock.getState(world, base).isOf(Blocks.FIRE), "黒曜石の上は通常の火");
        SlabeeTestUtil.placeItemOn(ctx, new ItemStack(Items.FLINT_AND_STEEL), CENTER.down(), Direction.UP, new Vec3d(.5, 1, .5));
        ctx.assertTrue(world.getBlockState(base).isOf(Blocks.NETHER_PORTAL) && world.getBlockState(base.east().up(2)).isOf(Blocks.NETHER_PORTAL),
                "火打ち石からポータルが開く");
        ctx.assertTrue(ComponentLookup.resolve(world, backing).orElseThrow().components().stream().anyMatch(r -> r.state() == partner),
                "ポータルの相方を保持");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "combustion", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void fireAndFuelAfterChunkReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(CENTER.south(1408)));
        var fuel = chunk.getBlockPos(3, ctx.getAbsolutePos(CENTER).getY() + 4, 6);
        var floor = fuel.east(8);
        woodenPair(world, fuel);
        var original = world.getBlockEntity(fuel);
        world.setBlockState(floor, half(Blocks.SOUL_SAND, Direction.DOWN));
        world.setBlockState(floor.up(), AbstractFireBlock.getState(world, floor.up()));
        var unload = new ReplacementProbe(world, fuel, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(unload.chunkUnloads > 0 && !world.isChunkLoaded(fuel), "アンロード待ち")
        ).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() ->
                ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong()), "読み込み待ち")
        ).createAndAddReported(() -> {
            try (unload) {
                ctx.assertTrue(world.getBlockEntity(fuel) != original, "保存した燃料を読み直す");
                var fire = world.getBlockState(floor.up());
                ctx.assertTrue(fire.isOf(Blocks.SOUL_FIRE) && fire.canPlaceAt(world, floor.up())
                        && LoweredBlocks.lowered(world, floor.up(), fire), "保存した魂の床火");
                FireComponents.burn(world, fuel, world.getBlockState(fuel), Direction.NORTH, 100, rolls(99, 0), 0);
                ctx.assertTrue(world.getBlockState(fuel) == half(Blocks.OAK_LOG, Direction.UP), "再読込後も同じ側だけ燃える");
            } finally {
                world.removeBlock(floor, false);
                world.removeBlock(fuel, false);
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }
}
