package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.component.*;
import com.forestotzka.yurufu.slabee.falling.FallingPayload;
import com.forestotzka.yurufu.slabee.falling.FallingTransfer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.server.network.EntityTrackerEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.world.GameRules;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;

import java.util.*;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class FallingGameTests implements FabricGameTest {
    private static final List<Block> MATERIALS = List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.WHITE_CONCRETE_POWDER);

    /** Count the contents of every cell, carrier and dropped stack in the shaft, including both endpoints. */
    private record Shaft(TestContext ctx, BlockPos floor, BlockPos source) {
        Shaft(TestContext ctx) {
            this(ctx, ctx.getAbsolutePos(new BlockPos(1, 2, 1)), ctx.getAbsolutePos(new BlockPos(1, 10, 1)));
        }
        ServerWorld world() { return ctx.getWorld(); }
        BlockPos landing() { return floor.up(); }
        Box bounds() { return new Box(floor).union(new Box(source)).expand(1); }
        List<FallingBlockEntity> carriers() {
            return world().getEntitiesByClass(FallingBlockEntity.class, bounds(), Entity::isAlive);
        }
        FallingBlockEntity onlyCarrier() {
            var found = carriers();
            ctx.assertTrue(found.size() == 1, "expected exactly one carrier, found " + found.size());
            return found.getFirst();
        }
        void inventory(int placed, int flying) {
            inventory(placed, flying, 0);
        }
        void inventory(int placed, int flying, int dropped) {
            int halves = 0;
            Box box = bounds();
            var min = BlockPos.ofFloored(box.getMinPos());
            var max = BlockPos.ofFloored(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ));
            for (BlockPos at : BlockPos.iterate(min, max)) {
                var cell = ComponentLookup.resolve(world(), at);
                if (cell.isPresent()) halves += cell.get().components().size();
            }
            int items = world().getEntitiesByClass(ItemEntity.class, bounds(), Entity::isAlive).stream()
                    .mapToInt(e -> e.getStack().getCount()).sum();
            ctx.assertTrue(halves == placed && carriers().size() == flying && items == dropped,
                    "expected placed/airborne/items " + placed + "/" + flying + "/" + dropped + ", got " + halves + "/" + carriers().size() + "/" + items);
        }
        void expectDrop(Block block) {
            var drops = world().getEntitiesByClass(ItemEntity.class, bounds(), Entity::isAlive);
            ctx.assertTrue(drops.size() == 1 && drops.getFirst().getStack().isOf(block.asItem())
                    && drops.getFirst().getStack().getCount() == 1, "expected one " + block + " item, got " + drops);
            drops.getFirst().discard();
        }
        ComponentRef prepare(Block material, Direction side, boolean paired) {
            world().setBlockState(floor, Blocks.STONE.getDefaultState());
            world().setBlockState(source.down(), Blocks.STONE.getDefaultState());
            var target = half(material, side);
            if (paired) pair(world(), source, side, target, half(Blocks.OAK_PLANKS, side.getOpposite()));
            else world().setBlockState(source, target);
            return ComponentLookup.resolve(world(), source).orElseThrow().components().stream()
                    .filter(ref -> ref.side() == side).findFirst().orElseThrow();
        }
        // Transport tests step the server handoff and the carrier synchronously (including save/reload).
        // Natural-gravity tests below advance the actual world scheduler.
        void startTransport() {
            world().removeBlock(source.down(), false);
            FallingTransfer.gravityTick(world(), source);
        }
        void expect(BlockPos at, BlockState expected) {
            var actual = world().getBlockState(at);
            ctx.assertTrue(expected == actual, at + " expected " + expected + " got " + actual);
        }
        void clear() {
            for (var at : List.of(source, source.down(), landing(), floor)) world().setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        }
    }

    private static void tick(FallingBlockEntity e) {
        e.resetPosition(); // ServerWorld.tickEntity normally snapshots the previous position.
        e.tick();
    }

    private static void finishFlight(TestContext ctx, FallingBlockEntity e) {
        for (int i = 0; i < 80 && e.isAlive(); i++) tick(e);
        ctx.assertTrue(e.isRemoved(), "carrier did not land at " + e.getPos());
    }

    private static NbtCompound save(TestContext ctx, FallingBlockEntity e) {
        var nbt = new NbtCompound();
        ctx.assertTrue(e.saveNbt(nbt), "vanilla entity save failed");
        return nbt;
    }

    private static NbtCompound expectPayload(TestContext ctx, FallingBlockEntity e, ComponentRef ref) {
        var nbt = save(ctx, e);
        var p = nbt.getCompound(FallingPayload.KEY);
        ctx.assertTrue(nbt.getString("id").equals("minecraft:falling_block") && p.getInt("version") == 1
                && p.getString("kind").equals(ref.kind().name()) && p.getString("slot").equals(ref.location().name())
                && p.getString("axis").equals(ref.axis().name()) && p.getCompound("state").equals(NbtHelper.fromBlockState(ref.state()))
                && e.getBlockState() == ref.state(), "wrong persisted payload or render state " + nbt);
        var entry = new EntityTrackerEntry(ctx.getWorld(), e, 20, true, packet -> {});
        var packet = (EntitySpawnS2CPacket)e.createSpawnPacket(entry);
        ctx.assertTrue(packet.getEntityType() == EntityType.FALLING_BLOCK
                && Block.getStateFromRawId(packet.getEntityData()) == ref.state(), "wrong client spawn geometry");
        return nbt;
    }

    private static FallingBlockEntity reloadInFlight(Shaft shaft, FallingBlockEntity original, ComponentRef ref) {
        tick(original);
        shaft.ctx.assertTrue(original.getY() < shaft.source.getY() && !original.isOnGround(), "save during descent");
        var nbt = expectPayload(shaft.ctx, original, ref);
        original.discard();
        var restored = (FallingBlockEntity)EntityType.getEntityFromNbt(nbt, shaft.world()).orElseThrow();
        shaft.ctx.assertTrue(shaft.world().spawnEntity(restored) && restored.getUuid().equals(original.getUuid())
                && restored.getVelocity().equals(original.getVelocity()) && restored.getPos().equals(original.getPos()), "restore motion and UUID");
        expectPayload(shaft.ctx, restored, ref);
        return restored;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity", tickLimit = 420)
    public void sandFallsAfterBreakingStone(TestContext ctx) { naturalLayouts(ctx, Blocks.SAND); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity", tickLimit = 420)
    public void redSandFallsAfterBreakingStone(TestContext ctx) { naturalLayouts(ctx, Blocks.RED_SAND); }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity", tickLimit = 420)
    public void gravelFallsAfterBreakingStone(TestContext ctx) { naturalLayouts(ctx, Blocks.GRAVEL); }

    private static void naturalLayouts(TestContext ctx, Block material) {
        var s = new Shaft(ctx);
        long next = ctx.getTick() + 1;
        for (Direction side : Direction.values()) for (boolean paired : List.of(false, true)) {
            var arriving = half(material, side);
            var wood = half(Blocks.OAK_PLANKS, side.getOpposite());
            int total = paired ? 2 : 1;
            boolean held = paired && side == Direction.UP;
            ctx.runAtTick(next, () -> {
                s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
                s.world().setBlockState(s.source.down(), Blocks.STONE.getDefaultState());
                s.world().setBlockState(s.source, paired ? wood : arriving);
                if (paired) {
                    SlabeeTestUtil.placeItemOn(ctx, arriving.getBlock(), new BlockPos(1, 10, 1), side, new Vec3d(.5, .5, .5));
                }
            });
            ctx.runAtTick(next + 5, () -> {
                s.inventory(total, 0); // Initial placement ticks have run on solid support.
                s.world().breakBlock(s.source.down(), false);
            });
            ctx.runAtTick(next + 10, () -> {
                s.inventory(held ? total : total - 1, held ? 0 : 1);
                if (!held) ctx.assertTrue(s.onlyCarrier().getBlockState() == arriving, "airborne " + arriving);
            });
            ctx.runAtTick(next + 32, () -> {
                if (held) {
                    var pair = ComponentLookup.resolve(s.world(), s.source).orElseThrow();
                    ctx.assertTrue(pair.isDouble() && pair.components().getFirst().state() == arriving
                            && pair.components().getLast().state() == wood, "wood must support upper " + arriving);
                    s.expect(s.landing(), Blocks.AIR.getDefaultState());
                } else {
                    s.expect(s.source, paired ? wood : Blocks.AIR.getDefaultState());
                    s.expect(s.landing(), half(material, side.getAxis().isVertical() ? Direction.DOWN : side));
                }
                s.inventory(total, 0);
                s.clear();
            });
            next += 34;
        }
        ctx.runAtTick(next, ctx::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity")
    public void placingUnsupportedSingleAndStackingOnWoodStartFalls(TestContext ctx) {
        var s = new Shaft(ctx);
        s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
        s.world().removeBlock(s.source.down(), false);
        var sand = half(Blocks.SAND, Direction.DOWN);
        var wood = half(Blocks.OAK_PLANKS, Direction.UP);
        s.world().setBlockState(s.source, sand);
        ctx.runAtTick(5, () -> s.inventory(0, 1));
        ctx.runAtTick(30, () -> {
            s.expect(s.landing(), sand);
            s.world().removeBlock(s.landing(), false);
            s.world().setBlockState(s.source, wood);
            SlabeeTestUtil.placeItemOn(ctx, sand.getBlock(), new BlockPos(1, 10, 1), Direction.DOWN, new Vec3d(.5, .5, .5));
            s.inventory(2, 0);
        });
        ctx.runAtTick(35, () -> {
            s.expect(s.source, wood);
            s.inventory(1, 1);
        });
        ctx.runAtTick(60, () -> {
            s.expect(s.landing(), sand);
            s.expect(s.source, wood);
            s.inventory(2, 0);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity", tickLimit = 160)
    public void onlyMatchingSlotsReleaseOverSolidSupport(TestContext ctx) {
        var s = new Shaft(ctx);
        long next = ctx.getTick() + 1;
        for (Direction side : List.of(Direction.UP, Direction.DOWN, Direction.WEST, Direction.NORTH)) {
            boolean horizontal = side.getAxis().isVertical();
            var target = half(Blocks.SPRUCE_PLANKS, horizontal ? Direction.DOWN : side.getOpposite());
            var landed = half(Blocks.GRAVEL, horizontal ? Direction.UP : side);
            ctx.runAtTick(next, () -> {
                s.prepare(Blocks.GRAVEL, side, false);
                s.world().setBlockState(s.source.down(2), Blocks.STONE.getDefaultState());
            });
            ctx.runAtTick(next + 5, () -> s.world().setBlockState(s.source.down(), target));
            ctx.runAtTick(next + 20, () -> {
                var pair = ComponentLookup.resolve(s.world(), s.source.down()).orElseThrow();
                ctx.assertTrue(pair.isDouble() && pair.components().stream().anyMatch(r -> r.state() == target)
                        && pair.components().stream().anyMatch(r -> r.state() == landed), "fit " + side);
                s.expect(s.source, Blocks.AIR.getDefaultState());
                s.inventory(2, 0);
                s.clear();
            });
            next += 24;
        }
        ctx.runAtTick(next, ctx::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity", tickLimit = 240)
    public void landedVerticalHalfStaysOnVanillaSupports(TestContext ctx) {
        var s = new Shaft(ctx);
        var sand = half(Blocks.RED_SAND, Direction.EAST);
        long next = ctx.getTick() + 1;
        for (var support : List.of(Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.WEST),
                Blocks.OAK_FENCE.getDefaultState(), half(Blocks.STONE, Direction.NORTH), half(Blocks.STONE, Direction.EAST))) {
            ctx.runAtTick(next, () -> {
                s.prepare(Blocks.RED_SAND, Direction.EAST, false);
                s.world().setBlockState(s.landing(), support);
                s.world().breakBlock(s.source.down(), false);
            });
            ctx.runAtTick(next + 5, () -> s.onlyCarrier());
            ctx.runAtTick(next + 28, () -> {
                s.expect(s.landing().up(), sand);
                // A real support update after landing must also leave the half in place.
                s.world().setBlockState(s.landing(), Blocks.STONE.getDefaultState());
                s.world().setBlockState(s.landing(), support);
            });
            ctx.runAtTick(next + 38, () -> {
                s.expect(s.landing().up(), sand);
                s.expect(s.landing(), support);
                s.inventory(support.getBlock() instanceof VerticalSlabBlock ? 2 : 1, 0);
                s.world().removeBlock(s.landing().up(), false);
                s.clear();
            });
            next += 40;
        }
        ctx.runAtTick(next, ctx::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity")
    public void restoredSupportAndObstructedVerticalSlotKeepTheHalf(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.SAND, Direction.EAST, false);
        var opposite = half(Blocks.STONE, Direction.WEST);
        s.world().breakBlock(s.source.down(), false);
        s.world().setBlockState(s.source.down(), half(Blocks.OAK_PLANKS, Direction.DOWN));
        ctx.runAtTick(6, () -> {
            s.expect(s.source, ref.state()); // The bottom slab is solid to a stationary vertical half.
            s.inventory(2, 0);
            s.world().setBlockState(s.source.down(2), Blocks.OAK_FENCE.getDefaultState());
            s.world().setBlockState(s.source.down(), opposite);
        });
        ctx.runAtTick(12, () -> {
            s.expect(s.source, ref.state());
            s.inventory(2, 0);
            s.world().setBlockState(s.source.down(2), Blocks.STONE.getDefaultState());
        });
        ctx.runAtTick(24, () -> {
            var merged = ComponentLookup.resolve(s.world(), s.source.down()).orElseThrow();
            ctx.assertTrue(merged.isDouble() && merged.components().getFirst().state() == ref.state()
                    && merged.components().getLast().state() == opposite, "fence removed from the slot");
            s.inventory(2, 0);
            s.prepare(Blocks.SAND, Direction.EAST, false);
            s.world().setBlockState(s.source.down(), Blocks.WATER.getDefaultState());
        });
        ctx.runAtTick(44, () -> {
            s.expect(s.source.down(), ref.state().with(Properties.WATERLOGGED, true));
            s.inventory(1, 0);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity")
    public void gravityCheckKeepsTheBubbleDeadline(TestContext ctx) {
        var s = new Shaft(ctx);
        s.world().setBlockState(s.source.down(), Blocks.STONE.getDefaultState());
        s.world().setBlockState(s.source.up(), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        pair(s.world(), s.source, Direction.EAST, half(Blocks.SAND, Direction.EAST), half(Blocks.SOUL_SAND, Direction.WEST));
        ctx.runAtTick(5, () -> {
            s.expect(s.source.up(), Blocks.WATER.getDefaultState());
            s.inventory(2, 0);
        });
        ctx.runAtTick(24, () -> {
            ctx.assertTrue(s.world().getBlockState(s.source.up()).isOf(Blocks.BUBBLE_COLUMN), "original bubble tick must still run");
            s.inventory(2, 0);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "gravity_chain", tickLimit = 100)
    public void columnTransfersEachHalfOnceAndStops(TestContext ctx) {
        var base = new Shaft(ctx);
        int layers = 12;
        var s = new Shaft(ctx, base.floor, base.source.up(layers - 1));
        var east = half(Blocks.SAND, Direction.EAST);
        var west = half(Blocks.GRAVEL, Direction.WEST);
        var seen = new HashSet<UUID>();
        var activeTickNanos = new LongSummaryStatistics();
        s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
        s.world().setBlockState(base.source.down(), Blocks.STONE.getDefaultState());
        for (int i = 0; i < layers; i++) pair(s.world(), base.source.up(i), Direction.EAST, east, west);
        ctx.runAtTick(5, () -> {
            s.inventory(2 * layers, 0);
            s.world().breakBlock(base.source.down(), false);
        });
        for (int t = 6; t < 80; t++) ctx.runAtTick(t, () -> {
            var flying = s.carriers();
            flying.forEach(e -> seen.add(e.getUuid()));
            if (!flying.isEmpty()) {
                var server = s.world().getServer();
                long[] ring = server.getTickTimes();
                activeTickNanos.accept(ring[(server.getTicks() - 1) % ring.length]);
            }
            ctx.assertTrue(seen.size() <= 2 * layers, "repeated releases: " + seen.size());
            s.inventory(2 * layers - flying.size(), flying.size());
        });
        ctx.runAtTick(80, () -> {
            org.slf4j.LoggerFactory.getLogger("slabee-gametest").info("Gravity column: {} carriers, {} active ticks, mean server tick {} ms",
                    seen.size(), activeTickNanos.getCount(), activeTickNanos.getAverage() / 1_000_000);
            ctx.assertTrue(seen.size() == 2 * layers, "all halves must travel: " + seen.size());
            for (int i = 0; i < layers; i++) {
                var at = s.landing().up(i);
                var pair = ComponentLookup.resolve(s.world(), at).orElseThrow();
                ctx.assertTrue(pair.isDouble() && pair.components().getFirst().state() == east
                        && pair.components().getLast().state() == west, "chain layer " + i);
                ctx.assertFalse(s.world().getBlockTickScheduler().isQueued(at, half(Blocks.SAND, Direction.DOWN).getBlock()),
                        "gravity still queued at settled layer " + i);
            }
            s.inventory(2 * layers, 0);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void singlesAndMixedPairsConserveEveryHalf(TestContext ctx) {
        var s = new Shaft(ctx);
        for (Block material : MATERIALS) for (Direction side : Direction.values()) for (boolean paired : List.of(false, true)) {
            var ref = s.prepare(material, side, paired);
            int total = paired ? 2 : 1;
            s.inventory(total, 0);
            ctx.assertFalse(FallingTransfer.start(s.world(), ref, s.world()::spawnEntity), "full support");
            s.startTransport();
            if (paired && side == Direction.UP) {
                ctx.assertTrue(ComponentLookup.get(s.world(), s.source, ref.location()).orElseThrow().equals(ref), "upper must stay on partner");
                s.inventory(2, 0);
            } else {
                var e = reloadInFlight(s, s.onlyCarrier(), ref);
                s.inventory(total - 1, 1);
                ctx.assertFalse(FallingTransfer.start(s.world(), ref, s.world()::spawnEntity), "stale start duplicated");
                var remaining = paired ? half(Blocks.OAK_PLANKS, side.getOpposite()) : Blocks.AIR.getDefaultState();
                s.expect(s.source, remaining);
                finishFlight(ctx, e);
                s.expect(s.landing(), half(material, side.getAxis().isVertical() ? Direction.DOWN : side));
                s.expect(s.source, remaining);
                s.inventory(total, 0);
            }
            s.clear();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void complementarySlotsMergeOnce(TestContext ctx) {
        var s = new Shaft(ctx);
        for (Direction side : Direction.values()) {
            var ref = s.prepare(Blocks.GRAVEL, side, !side.getAxis().isVertical());
            var arrivingSide = side.getAxis().isVertical() ? Direction.UP : side;
            var partner = half(Blocks.SPRUCE_PLANKS, arrivingSide.getOpposite());
            s.world().setBlockState(s.landing(), partner);
            s.startTransport();
            var e = s.onlyCarrier();
            finishFlight(ctx, e);
            var pair = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
            ctx.assertTrue(pair.isDouble() && pair.components().stream().anyMatch(r -> r.state() == half(Blocks.GRAVEL, arrivingSide))
                    && pair.components().stream().anyMatch(r -> r.state() == partner), "wrong merged states " + pair);
            s.expect(s.source, ref.isSingle() ? Blocks.AIR.getDefaultState() : half(Blocks.OAK_PLANKS, side.getOpposite()));
            s.inventory(ref.isSingle() ? 2 : 3, 0);
            s.clear();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void projectedSupportReleasesOnlyUnsupportedSide(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.RED_SAND, Direction.WEST, true);
        var other = half(Blocks.GRAVEL, Direction.EAST);
        pair(s.world(), s.source, Direction.WEST, ref.state(), other);
        var support = half(Blocks.STONE, Direction.EAST);
        s.world().setBlockState(s.source.down(), support);
        FallingTransfer.gravityTick(s.world(), s.source);
        s.expect(s.source, other);
        s.inventory(2, 1);
        finishFlight(ctx, s.onlyCarrier());
        var merged = ComponentLookup.resolve(s.world(), s.source.down()).orElseThrow();
        ctx.assertTrue(merged.isDouble() && merged.components().getFirst().state() == support
                && merged.components().getLast().state() == ref.state(), "projected landing");
        s.expect(s.source, other);
        s.inventory(3, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void twoGravityHalvesLandIndependently(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.SAND, Direction.EAST, true);
        var west = half(Blocks.GRAVEL, Direction.WEST);
        pair(s.world(), s.source, Direction.EAST, ref.state(), west);
        s.startTransport();
        s.inventory(0, 2);
        var falling = s.carriers();
        for (int i = 0; i < 80 && falling.stream().anyMatch(Entity::isAlive); i++) {
            for (var e : falling) if (e.isAlive()) tick(e);
        }
        var pair = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
        ctx.assertTrue(pair.isDouble() && pair.components().getFirst().state() == ref.state()
                && pair.components().getLast().state() == west, "lost competing arrival");
        s.inventory(2, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void verticalLandsOnSameSideOrCrossAxisWithoutMerging(TestContext ctx) {
        var s = new Shaft(ctx);
        for (var supportSide : List.of(Direction.EAST, Direction.NORTH)) {
            var ref = s.prepare(Blocks.SAND, Direction.EAST, false);
            var support = half(Blocks.STONE, supportSide);
            s.world().setBlockState(s.landing(), support);
            s.startTransport();
            finishFlight(ctx, s.onlyCarrier());
            s.expect(s.landing(), support);
            s.expect(s.landing().up(), ref.state());
            s.inventory(2, 0);
            s.world().removeBlock(s.landing().up(), false);
            s.clear();
        }
        ctx.complete();
    }

    private enum Landing { ABOVE, REPLACE, DROP, MERGE }

    private record Terrain(BlockState surface, Landing vanilla, Landing horizontal, Landing vertical, double offsetX) {
        Terrain(BlockState surface, Landing expected) {
            this(surface, expected, expected, expected, 0);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void compareVanillaSandAndBothHalvesOnLandingSurfaces(TestContext ctx) {
        var s = new Shaft(ctx);
        var stairs = Blocks.OAK_STAIRS.getDefaultState().with(StairsBlock.FACING, Direction.WEST);
        var eastUpperQuarter = new Box(.5, .5, 0, 1, 1, 1);
        ctx.assertFalse(stairs.getCollisionShape(s.world(), s.landing()).getBoundingBoxes().stream()
                .anyMatch(eastUpperQuarter::intersects), "east half must be above the low stair tread");
        var fence = Blocks.OAK_FENCE.getDefaultState();
        // The east half is over the low stair tread, and offset past the fence post.
        var terrains = List.of(new Terrain(stairs, Landing.ABOVE),
                new Terrain(fence, Landing.ABOVE, Landing.ABOVE, Landing.ABOVE, .3),
                new Terrain(Blocks.COBBLESTONE_WALL.getDefaultState(), Landing.ABOVE),
                new Terrain(Blocks.HOPPER.getDefaultState(), Landing.ABOVE),
                new Terrain(Blocks.CAULDRON.getDefaultState(), Landing.ABOVE),
                new Terrain(half(Blocks.SPRUCE_PLANKS, Direction.UP), Landing.ABOVE),
                new Terrain(half(Blocks.SPRUCE_PLANKS, Direction.DOWN), Landing.DROP, Landing.MERGE, Landing.DROP, 0),
                new Terrain(Blocks.DIRT_PATH.getDefaultState(), Landing.DROP),
                new Terrain(Blocks.TORCH.getDefaultState(), Landing.DROP),
                new Terrain(Blocks.SHORT_GRASS.getDefaultState(), Landing.REPLACE),
                new Terrain(half(Blocks.SPRUCE_PLANKS, Direction.WEST), Landing.ABOVE, Landing.ABOVE, Landing.MERGE, 0),
                new Terrain(ForeignSlabs.VERTICAL.getDefaultState().with(VerticalSlabBlock.FACING, Direction.WEST), Landing.ABOVE));
        for (var terrain : terrains) {
            // Rebuild the same shaft for each fall so the first arrival cannot support the next.
            s.world().removeBlock(s.source.down(), false);
            s.world().setBlockState(s.floor, Blocks.DIRT.getDefaultState());
            s.world().setBlockState(s.landing(), terrain.surface);
            var sand = Blocks.SAND.getDefaultState();
            s.world().setBlockState(s.source, sand);
            var vanilla = FallingBlockEntity.spawnFromBlock(s.world(), s.source, sand);
            var start = Vec3d.ofBottomCenter(s.landing().up(3)).add(terrain.offsetX, 0, 0);
            vanilla.setPosition(start);
            finishFlight(ctx, vanilla);
            var stopped = vanilla.getBlockPos();
            if (terrain.vanilla == Landing.ABOVE) {
                ctx.assertTrue(stopped.equals(s.landing().up()) && s.world().getBlockState(stopped) == sand,
                        "vanilla on " + terrain.surface + " ended at " + vanilla.getPos() + " in " + s.world().getBlockState(stopped));
            }
            checkLanding(s, terrain, terrain.vanilla, sand);
            for (var side : List.of(Direction.UP, Direction.EAST)) {
                s.prepare(Blocks.SAND, side, false);
                s.world().setBlockState(s.floor, Blocks.DIRT.getDefaultState());
                s.world().setBlockState(s.landing(), terrain.surface);
                s.startTransport();
                var e = s.onlyCarrier();
                e.setPosition(start);
                finishFlight(ctx, e);
                ctx.assertTrue(e.getBlockPos().equals(stopped), "different stop cell from vanilla on " + terrain.surface);
                var expected = side == Direction.UP ? terrain.horizontal : terrain.vertical;
                var arrivingSide = side == Direction.UP && expected != Landing.MERGE ? Direction.DOWN : side;
                checkLanding(s, terrain, expected, half(Blocks.SAND, arrivingSide));
            }
        }
        ctx.complete();
    }

    private static void checkLanding(Shaft s, Terrain terrain, Landing expected, BlockState arriving) {
        var at = s.landing();
        int originalHalves = terrain.surface.getBlock() instanceof SlabBlock
                || terrain.surface.getBlock() instanceof VerticalSlabBlock ? 1 : 0;
        switch (expected) {
            case ABOVE -> {
                s.expect(at, terrain.surface);
                s.expect(at.up(), arriving);
            }
            case REPLACE -> s.expect(at, arriving);
            case DROP -> {
                s.expect(at, terrain.surface);
                s.expect(at.up(), Blocks.AIR.getDefaultState());
            }
            case MERGE -> {
                var cell = ComponentLookup.resolve(s.world(), at).orElseThrow();
                s.ctx.assertTrue(cell.isDouble() && cell.components().stream().anyMatch(r -> r.state() == arriving)
                        && cell.components().stream().anyMatch(r -> r.state() == terrain.surface), "wrong halves on " + terrain.surface);
            }
        }
        int placed = originalHalves + (expected != Landing.DROP && !arriving.isOf(Blocks.SAND) ? 1 : 0);
        s.inventory(placed, 0, expected == Landing.DROP ? 1 : 0);
        if (expected == Landing.DROP) s.expectDrop(arriving.getBlock());
        s.world().removeBlock(at.up(), false);
        s.clear();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void fastPowderSweepsSourcesButOnlyDetectsFlowAtItsEndpoint(TestContext ctx) {
        var s = new Shaft(ctx);
        var flowing = Blocks.WATER.getDefaultState().with(Properties.LEVEL_15, 4);
        for (var water : List.of(Blocks.WATER.getDefaultState(), flowing)) for (boolean fast : List.of(false, true)) {
            s.prepare(Blocks.BLUE_CONCRETE_POWDER, Direction.UP, false);
            var at = s.source.down(3);
            s.world().setBlockState(at, water, Block.FORCE_STATE);
            s.startTransport();
            var entity = s.onlyCarrier();
            if (fast) {
                entity.setVelocity(0, -5, 0);
                tick(entity);
                ctx.assertTrue(entity.getY() < at.getY(), "both endpoints should be dry");
            }
            finishFlight(ctx, entity);
            if (fast && water == flowing) {
                s.expect(at, flowing);
                s.expect(s.landing(), half(Blocks.BLUE_CONCRETE_POWDER, Direction.DOWN));
            } else {
                s.expect(at, half(Blocks.BLUE_CONCRETE, Direction.DOWN).with(Properties.WATERLOGGED, water != flowing));
                s.expect(s.landing(), Blocks.AIR.getDefaultState());
            }
            s.inventory(1, 0);
            // Run the full vanilla block down the same shaft with the same water and velocity.
            s.world().setBlockState(s.landing(), Blocks.AIR.getDefaultState());
            s.world().setBlockState(at, water, Block.FORCE_STATE);
            var powder = Blocks.BLUE_CONCRETE_POWDER.getDefaultState();
            s.world().setBlockState(s.source, powder);
            var vanilla = FallingBlockEntity.spawnFromBlock(s.world(), s.source, powder);
            if (fast) vanilla.setVelocity(0, -5, 0);
            finishFlight(ctx, vanilla);
            if (fast && water == flowing) {
                s.expect(at, flowing);
                s.expect(s.landing(), powder);
            } else {
                s.expect(at, Blocks.BLUE_CONCRETE.getDefaultState());
                s.expect(s.landing(), Blocks.AIR.getDefaultState());
            }
            s.world().setBlockState(at, Blocks.AIR.getDefaultState());
            s.clear();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void sweptSourceInBottomCellHardensBeforeVoidRemoval(TestContext ctx) {
        var world = ctx.getWorld();
        var bottom = ctx.getAbsolutePos(new BlockPos(1, 0, 1)).withY(world.getBottomY());
        var s = new Shaft(ctx, bottom, bottom.up(4));
        var terrain = new HashMap<BlockPos, BlockState>();
        try {
            for (int i = 0; i <= 4; i++) {
                var at = bottom.up(i);
                terrain.put(at, world.getBlockState(at));
                world.setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            }
            s.prepare(Blocks.YELLOW_CONCRETE_POWDER, Direction.UP, false);
            world.setBlockState(bottom, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
            s.startTransport();
            var entity = s.onlyCarrier();
            entity.setVelocity(0, -6, 0);
            tick(entity);
            ctx.assertTrue(entity.isRemoved() && entity.getY() < bottom.getY(), "cross water before leaving the world");
            s.expect(bottom, half(Blocks.YELLOW_CONCRETE, Direction.DOWN).with(Properties.WATERLOGGED, true));
            s.inventory(1, 0);
        } finally {
            terrain.forEach((at, state) -> world.setBlockState(at, state, Block.FORCE_STATE));
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void waterAtTheLandingSlotConvertsOnlyTheArrivingPowder(TestContext ctx) {
        var s = new Shaft(ctx);
        for (var side : List.of(Direction.WEST, Direction.SOUTH, Direction.UP)) {
            var wood = half(Blocks.BIRCH_PLANKS, side.getOpposite());
            for (boolean logged : List.of(false, true)) {
                var ref = s.prepare(Blocks.RED_CONCRETE_POWDER, side, false);
                s.world().setBlockState(s.landing(), wood.with(Properties.WATERLOGGED, logged));
                // Dry partner, exposed side water (upper slot uses a horizontal neighbor).
                var water = s.landing().offset(side == Direction.UP ? Direction.NORTH : side);
                if (!logged) s.world().setBlockState(water, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
                s.startTransport();
                var restored = reloadInFlight(s, s.onlyCarrier(), ref);
                finishFlight(ctx, restored);
                var cell = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
                ctx.assertTrue(cell.isDouble() && cell.components().stream().anyMatch(r -> r.state() == half(Blocks.RED_CONCRETE, side))
                        && cell.components().stream().anyMatch(r -> r.state() == wood), "wet landing in " + side + " slot");
                s.inventory(2, 0);
                if (!logged) s.world().setBlockState(water, Blocks.AIR.getDefaultState());
                s.clear();
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void waterArrivingDuringTakeoffKeepsExactlyOneConcreteHalf(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.CYAN_CONCRETE_POWDER, Direction.WEST, true);
        s.world().breakBlock(s.source.down(), false);
        boolean started = FallingTransfer.start(s.world(), ref, carrier -> {
            if (!s.world().spawnEntity(carrier)) return false;
            s.world().setBlockState(s.source.west(), Blocks.WATER.getDefaultState());
            return true;
        });
        ctx.assertFalse(started, "stale powder carrier must be discarded");
        var cell = ComponentLookup.resolve(s.world(), s.source).orElseThrow();
        ctx.assertTrue(cell.isDouble() && cell.components().getFirst().state() == half(Blocks.OAK_PLANKS, Direction.EAST)
                && cell.components().getLast().state() == half(Blocks.CYAN_CONCRETE, Direction.WEST), "wrong halves after race");
        s.inventory(2, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_water")
    public void cancelDropAlsoDiscardsPowderWhenWaterEndsTheFlight(TestContext ctx) {
        var s = new Shaft(ctx);
        s.prepare(Blocks.GREEN_CONCRETE_POWDER, Direction.EAST, false);
        var water = s.source.down(3);
        s.world().setBlockState(water, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        s.startTransport();
        var original = s.onlyCarrier();
        var nbt = save(ctx, original);
        nbt.putBoolean("CancelDrop", true);
        original.discard();
        var restored = (FallingBlockEntity)EntityType.getEntityFromNbt(nbt, s.world()).orElseThrow();
        ctx.assertTrue(s.world().spawnEntity(restored), "restore CancelDrop carrier");
        restored.setVelocity(0, -5, 0);
        tick(restored);
        ctx.assertTrue(restored.isRemoved() && !restored.isOnGround(), "water should end CancelDrop flight");
        s.expect(water, Blocks.WATER.getDefaultState());
        s.inventory(0, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void diagonalContactDoesNotMergeIntoLowerStep(TestContext ctx) {
        var s = new Shaft(ctx);
        for (int stepHeight : List.of(-1, 0, 1)) {
            var ref = s.prepare(Blocks.GRAVEL, Direction.EAST, false);
            var lower = half(Blocks.OAK_PLANKS, Direction.WEST);
            var step = s.landing().east().up(Math.max(stepHeight, 0));
            var stepState = stepHeight < 0 ? half(Blocks.STONE, Direction.DOWN) : Blocks.STONE.getDefaultState();
            s.world().setBlockState(s.landing(), lower);
            s.world().setBlockState(step, stepState);
            s.startTransport();
            var e = s.onlyCarrier();
            // The carrier overlaps the oak, but its east half cannot descend past the step next door.
            e.setPosition(Vec3d.ofBottomCenter(s.landing().up(3)).add(.15, 0, 0));
            e.setVelocity(.05, -1.2, 0);
            finishFlight(ctx, e);
            ctx.assertTrue(e.getBlockPos().equals(s.landing().up(Math.max(stepHeight, 0) + 1)), "expected contact at step height");
            s.expect(s.landing(), lower);
            // If the step prevented a merge, vanilla can still place above the oak. Only
            // the raised step stops the carrier over an air cell with air immediately below.
            boolean placed = stepHeight <= 0;
            s.expect(s.landing().up(), placed ? ref.state() : Blocks.AIR.getDefaultState());
            s.inventory((stepHeight < 0 ? 2 : 1) + (placed ? 1 : 0), 0, placed ? 0 : 1);
            if (placed) {
                ctx.assertFalse(s.world().getBlockTickScheduler().isQueued(s.landing().up(), ref.block()), "landing must not queue a second fall");
                s.world().removeBlock(s.landing().up(), false);
            } else s.expectDrop(ref.block());
            s.world().removeBlock(step, false);
            s.clear();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void longFlightUsesVanillaTimeout(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.GRAVEL, Direction.NORTH, false);
        s.startTransport();
        var e = s.onlyCarrier();
        e.timeFalling = 599;
        tick(e);
        s.inventory(0, 1);
        tick(e);
        s.inventory(0, 0, 1);
        s.expectDrop(ref.block());
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void worldBorderLandingMatchesVanillaSand(TestContext ctx) {
        var s = new Shaft(ctx);
        var border = s.world().getWorldBorder();
        double centerX = border.getCenterX(), centerZ = border.getCenterZ(), size = border.getSize();
        try {
            border.setCenter(s.source.getX() - 1, s.source.getZ() + .5);
            for (double width : List.of(4.0, 2.0)) {
                border.setSize(width); // The landing cell is just inside, then just outside.
                s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
                s.world().removeBlock(s.source.down(), false); // Clear the test structure's barrier roof for both falls.
                var sand = Blocks.SAND.getDefaultState();
                s.world().setBlockState(s.source, sand);
                var vanilla = FallingBlockEntity.spawnFromBlock(s.world(), s.source, sand);
                finishFlight(ctx, vanilla);
                boolean placed = s.world().getBlockState(s.landing()) == sand;
                ctx.assertTrue(placed || !s.world().getEntitiesByClass(ItemEntity.class, s.bounds(), Entity::isAlive).isEmpty(),
                        "vanilla sand at border width " + width + " ended at " + vanilla.getPos()
                                + " in " + s.world().getBlockState(vanilla.getBlockPos()) + " above " + s.world().getBlockState(vanilla.getBlockPos().down())
                                + ", expected landing cell " + s.landing() + " on " + s.world().getBlockState(s.floor));
                if (!placed) s.expectDrop(Blocks.SAND);
                s.clear();
                var ref = s.prepare(Blocks.SAND, Direction.DOWN, false);
                s.startTransport();
                finishFlight(ctx, s.onlyCarrier());
                s.inventory(placed ? 1 : 0, 0, placed ? 0 : 1);
                if (placed) s.expect(s.landing(), ref.state());
                else s.expectDrop(ref.block());
                s.clear();
            }
        } finally {
            border.setCenter(centerX, centerZ);
            border.setSize(size);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void sandPassesThroughWaterAndLandsWaterlogged(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.SAND, Direction.UP, false);
        var water = s.source.down(3);
        s.world().setBlockState(water, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        s.world().setBlockState(s.landing(), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        s.startTransport();
        var e = s.onlyCarrier();
        expectPayload(ctx, e, ref);
        e.setVelocity(0, -5, 0);
        tick(e);
        ctx.assertTrue(e.isAlive() && e.getY() < water.getY(), "sand should pass through the water");
        finishFlight(ctx, e);
        s.expect(water, Blocks.WATER.getDefaultState());
        s.expect(s.landing(), half(Blocks.SAND, Direction.DOWN).with(Properties.WATERLOGGED, true));
        s.inventory(1, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void spawnRejectionAndFailedSourceWriteLeaveOriginalPair(TestContext ctx) {
        var s = new Shaft(ctx);
        rejectAndRetry(ctx, s, Blocks.SAND, Direction.DOWN);
        s.clear();
        rejectAndRetry(ctx, s, Blocks.WHITE_CONCRETE_POWDER, Direction.SOUTH);
        ctx.complete();
    }

    private static void rejectAndRetry(TestContext ctx, Shaft s, Block material, Direction side) {
        s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
        s.world().removeBlock(s.source.down(), false);
        pair(s.world(), s.source, side, half(material, side), half(Blocks.OAK_PLANKS, side.getOpposite()));
        var before = ComponentLookup.resolve(s.world(), s.source);
        var ref = before.orElseThrow().components().stream().filter(r -> r.side() == side).findFirst().orElseThrow();
        var be = s.world().getBlockEntity(s.source);
        var marker = EntityType.MARKER.create(s.world());
        marker.setPosition(Vec3d.ofCenter(s.source));
        ctx.assertTrue(s.world().spawnEntity(marker), "UUID collision control");
        boolean[] tried = {false};
        ctx.assertFalse(FallingTransfer.start(s.world(), ref, e -> {
            e.setUuid(marker.getUuid());
            tried[0] = true;
            return s.world().spawnEntity(e);
        }), "spawn should be rejected");
        ctx.assertTrue(tried[0] && s.world().getBlockEntity(s.source) == be && before.equals(ComponentLookup.resolve(s.world(), s.source)), "rollback lost pair");
        s.inventory(2, 0);
        marker.discard();
        try (var probe = new ReplacementProbe(s.world(), s.source, () -> {})) {
            probe.rejectWrite = true;
            ctx.assertFalse(FallingTransfer.start(s.world(), ref, s.world()::spawnEntity), "failed source write");
            ctx.assertTrue(probe.writes == 1 && s.world().getBlockEntity(s.source) == be
                    && before.equals(ComponentLookup.resolve(s.world(), s.source)), "source changed on write rejection");
        }
        s.inventory(2, 0);
        ctx.assertFalse(FallingTransfer.start(s.world(), ref, e -> {
            boolean spawned = s.world().spawnEntity(e);
            s.world().setBlockState(s.source.down(), Blocks.STONE.getDefaultState());
            return spawned;
        }), "support restored during spawn");
        s.inventory(2, 0);
        s.world().removeBlock(s.source.down(), false);
        ctx.assertTrue(FallingTransfer.start(s.world(), ref, s.world()::spawnEntity), "retry");
        finishFlight(ctx, s.onlyCarrier());
        s.inventory(2, 0);
        s.expect(s.source, half(Blocks.OAK_PLANKS, side.getOpposite()));
        s.expect(s.landing(), ref.state());
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void rejectedMergePreservesPartnerAndDropsOneItem(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.GRAVEL, Direction.UP, false);
        var partner = half(Blocks.BIRCH_PLANKS, Direction.DOWN);
        s.world().setBlockState(s.landing(), partner);
        s.startTransport();
        var e = s.onlyCarrier();
        try (var probe = new ReplacementProbe(s.world(), s.landing(), () -> {})) {
            probe.rejectWrite = true;
            finishFlight(ctx, e);
            ctx.assertTrue(probe.writes == 1, "rejected merge should not write twice");
        }
        s.expect(s.source, Blocks.AIR.getDefaultState());
        s.expect(s.landing(), partner);
        s.inventory(1, 0, 1);
        s.expectDrop(ref.block());
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void singleLeavesSourceWaterBehind(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.SAND, Direction.WEST, false);
        s.world().setBlockState(s.source, ref.state().with(Properties.WATERLOGGED, true));
        s.startTransport();
        var e = s.onlyCarrier();
        s.expect(s.source, Blocks.WATER.getDefaultState());
        expectPayload(ctx, e, ref);
        s.inventory(0, 1);
        finishFlight(ctx, e);
        s.expect(s.landing(), ref.state());
        s.expect(s.source, Blocks.WATER.getDefaultState());
        s.inventory(1, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void lateObstructionsRespectBothDropSettings(TestContext ctx) {
        var s = new Shaft(ctx);
        var rule = s.world().getGameRules().get(GameRules.DO_ENTITY_DROPS);
        boolean original = rule.get();
        try {
            for (boolean gameDrops : List.of(true, false)) for (boolean entityDrops : List.of(true, false)) {
                rule.set(gameDrops, s.world().getServer());
                for (Direction side : List.of(Direction.DOWN, Direction.WEST)) {
                    var ref = s.prepare(Blocks.RED_SAND, side, true);
                    s.startTransport();
                    var e = reloadInFlight(s, s.onlyCarrier(), ref);
                    e.dropItem = entityDrops;
                    var obstacle = side == Direction.DOWN ? Blocks.TORCH.getDefaultState() : half(Blocks.STONE, Direction.DOWN);
                    e.setPosition(Vec3d.ofBottomCenter(s.landing().up()));
                    s.world().setBlockState(s.landing(), obstacle);
                    finishFlight(ctx, e);
                    s.expect(s.source, half(Blocks.OAK_PLANKS, side.getOpposite()));
                    s.expect(s.landing(), obstacle);
                    s.inventory(side == Direction.DOWN ? 1 : 2, 0, gameDrops && entityDrops ? 1 : 0);
                    if (gameDrops && entityDrops) s.expectDrop(ref.block());
                    s.clear();
                }
            }
        } finally {
            rule.set(original, s.world().getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void voidConsumesOnlyTheFallingHalf(TestContext ctx) {
        var s = new Shaft(ctx);
        s.prepare(Blocks.GRAVEL, Direction.DOWN, true);
        s.startTransport();
        var e = s.onlyCarrier();
        var bottom = s.floor.withY(s.world().getBottomY());
        var terrain = new HashMap<BlockPos, BlockState>();
        try {
            for (int i = 0; i <= 3; i++) {
                var at = bottom.up(i);
                terrain.put(at, s.world().getBlockState(at));
                s.world().setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
            }
            e.timeFalling = 100;
            e.setPosition(Vec3d.ofBottomCenter(bottom).add(0, .85, 0));
            tick(e);
            ctx.assertTrue(e.isAlive() && e.getBlockPos().equals(bottom), "the last buildable cell is above the void");
            finishFlight(ctx, e);
            ctx.assertTrue(e.getY() < bottom.getY(), "carrier should cross the world bottom");
            s.expect(s.source, half(Blocks.OAK_PLANKS, Direction.UP));
            new Shaft(ctx, e.getBlockPos(), s.source).inventory(1, 0);
        } finally {
            terrain.forEach((at, state) -> s.world().setBlockState(at, state, Block.FORCE_STATE));
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void unadaptedHalfAndUntaggedVanillaAreUnaffected(TestContext ctx) {
        var s = new Shaft(ctx);
        s.world().setBlockState(s.floor, Blocks.STONE.getDefaultState());
        s.world().setBlockState(s.source, ForeignSlabs.HORIZONTAL.getDefaultState());
        var foreign = ComponentLookup.resolve(s.world(), s.source).orElseThrow().single();
        ctx.assertFalse(FallingTransfer.start(s.world(), foreign, s.world()::spawnEntity), "foreign half accepted");
        s.inventory(1, 0);
        var ref = s.prepare(Blocks.GRAVEL, Direction.UP, false);
        var foreignBottom = foreign.state().with(SlabBlock.TYPE, net.minecraft.block.enums.SlabType.BOTTOM);
        s.world().setBlockState(s.landing(), foreignBottom);
        s.startTransport();
        var tagged = s.onlyCarrier();
        finishFlight(ctx, tagged);
        s.expect(s.landing(), foreignBottom);
        s.inventory(1, 0, 1);
        s.expectDrop(ref.block());
        for (var block : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.GRAVEL, Blocks.WHITE_CONCRETE_POWDER, Blocks.OAK_SLAB)) {
            s.world().removeBlock(s.landing(), false);
            var state = block == Blocks.OAK_SLAB ? half(Blocks.OAK_PLANKS, Direction.UP) : block.getDefaultState();
            s.world().setBlockState(s.source, state, Block.FORCE_STATE);
            var vanilla = FallingBlockEntity.spawnFromBlock(s.world(), s.source, state);
            ctx.assertFalse(save(ctx, vanilla).contains(FallingPayload.KEY), "tag on vanilla " + block);
            finishFlight(ctx, vanilla);
            s.expect(s.landing(), state);
            s.inventory(block == Blocks.OAK_SLAB ? 1 : 0, 0);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void reloadedGravelMergesWithWaterloggedComplement(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.GRAVEL, Direction.SOUTH, true);
        var dryPartner = half(Blocks.BIRCH_PLANKS, Direction.NORTH);
        s.world().setBlockState(s.landing(), dryPartner.with(Properties.WATERLOGGED, true));
        s.startTransport();
        var restored = reloadInFlight(s, s.onlyCarrier(), ref);
        s.inventory(2, 1);
        finishFlight(ctx, restored);
        var pair = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
        ctx.assertTrue(pair.isDouble() && pair.components().getFirst().state() == half(Blocks.GRAVEL, Direction.SOUTH)
                && pair.components().getLast().state() == dryPartner, "dry halves in merged double");
        s.expect(s.source, half(Blocks.OAK_PLANKS, Direction.NORTH));
        s.inventory(3, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void unknownVersionAndInvalidSlotArePreservedForReview(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.RED_SAND, Direction.EAST, true);
        s.startTransport();
        var original = s.onlyCarrier();
        var saved = expectPayload(ctx, original, ref);
        original.discard();
        for (String field : List.of("version", "slot", "axis", "state")) {
            var fixture = saved.copy();
            var data = fixture.getCompound(FallingPayload.KEY);
            switch (field) {
                case "version" -> data.putInt(field, 2);
                case "slot" -> data.putString(field, "NEGATIVE");
                case "axis" -> data.putString(field, "Z");
                case "state" -> data.put(field, NbtHelper.fromBlockState(ForeignSlabs.HORIZONTAL.getDefaultState()));
            }
            var restored = (FallingBlockEntity)EntityType.getEntityFromNbt(fixture, s.world()).orElseThrow();
            ctx.assertTrue(s.world().spawnEntity(restored), "malformed fixture spawn");
            for (int i = 0; i < 80; i++) tick(restored);
            ctx.assertTrue(restored.getPos().equals(original.getPos()) && save(ctx, restored).getCompound(FallingPayload.KEY).equals(data),
                    "silently executed or rewrote invalid payload: " + field);
            s.expect(s.source, half(Blocks.OAK_PLANKS, Direction.WEST));
            s.inventory(1, 1);
            restored.discard();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1_chunk", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void crossingGravelSurvivesRealChunkUnload(TestContext ctx) {
        crossingChunk(ctx, Blocks.GRAVEL, Blocks.GRAVEL);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "powder_chunk", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void crossingPowderHardensAfterRealChunkUnload(TestContext ctx) {
        crossingChunk(ctx, Blocks.MAGENTA_CONCRETE_POWDER, Blocks.MAGENTA_CONCRETE);
    }

    private static void crossingChunk(TestContext ctx, Block material, Block result) {
        var world = ctx.getWorld();
        var west = new ChunkPos(ctx.getAbsolutePos(new BlockPos(2048, 1, 2048)));
        var east = new ChunkPos(west.x + 1, west.z);
        var from = west.getBlockPos(15, ctx.getAbsolutePos(new BlockPos(0, 30, 0)).getY(), 8);
        var shaft = new Shaft(ctx, from.east().down(18), from);
        var landing = shaft.landing();
        world.setChunkForced(west.x, west.z, true);
        world.setChunkForced(east.x, east.z, true);
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(world.shouldTickEntity(from) && world.shouldTickEntity(landing), "waiting for both entity-ticking chunks");
        }).createAndAddReported(() -> crossAndUnload(ctx, shaft, west, east, material, result));
    }

    private static void crossAndUnload(TestContext ctx, Shaft shaft, ChunkPos west, ChunkPos east, Block material, Block result) {
        var world = shaft.world();
        var from = shaft.source;
        var landing = shaft.landing();
        var ref = shaft.prepare(material, Direction.NORTH, true);
        world.setBlockState(landing, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        shaft.startTransport();
        var original = shaft.onlyCarrier();
        original.setVelocity(.8, -.5, 0);
        var probe = new ReplacementProbe(world, landing, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(east.equals(new ChunkPos(original.getBlockPos())) && original.getY() < from.getY(), "waiting for crossing while descending");
        }).createAndAddReported(() -> {
            original.setVelocity(0, -.4, 0);
            expectPayload(ctx, original, ref);
            shaft.inventory(1, 1);
            world.setChunkForced(west.x, west.z, false);
            world.setChunkForced(east.x, east.z, false);
        }).createAndAdd(() -> {
            ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(landing) && !world.isChunkLoaded(from)
                    && original.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK, "waiting for chunk and entity unload " + original.getRemovalReason());
        }).createAndAddReported(() -> {
            probe.close();
            world.setChunkForced(east.x, east.z, true);
        }).createAndAdd(() -> {
            var restored = world.getEntity(original.getUuid());
            ctx.assertTrue(restored instanceof FallingBlockEntity && restored != original, "waiting for a new carrier with the saved UUID");
        }).createAndAddReported(() -> {
            expectPayload(ctx, (FallingBlockEntity)world.getEntity(original.getUuid()), ref);
            shaft.inventory(1, 1);
            shaft.expect(from, half(Blocks.OAK_PLANKS, Direction.SOUTH));
        }).createAndAdd(() -> {
            ctx.assertTrue(world.getBlockState(landing).isOf(half(result, Direction.NORTH).getBlock()), "waiting for landing after reload");
        }).createAndAddReported(() -> {
            try {
                shaft.expect(landing, half(result, Direction.NORTH).with(Properties.WATERLOGGED, true));
                shaft.expect(from, half(Blocks.OAK_PLANKS, Direction.SOUTH));
                shaft.inventory(2, 0);
                ctx.assertTrue(world.getEntity(original.getUuid()) == null, "carrier survived landing");
                shaft.clear();
            } finally {
                world.setChunkForced(east.x, east.z, false);
            }
        }).completeIfSuccessful();
    }
}
