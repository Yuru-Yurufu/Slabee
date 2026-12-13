package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.*;
import com.forestotzka.yurufu.slabee.gametest.falling.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.server.network.EntityTrackerEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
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
            ctx.assertTrue(halves == placed && carriers().size() == flying && items == 0,
                    "expected placed/airborne/items " + placed + "/" + flying + "/0, got " + halves + "/" + carriers().size() + "/" + items);
        }
        ComponentRef prepare(Block material, Direction side, boolean paired) {
            world().setBlockState(floor, Blocks.STONE.getDefaultState());
            world().setBlockState(source.down(), FallingSupportFixture.SUPPORT.getDefaultState());
            var target = half(material, side);
            if (paired) pair(world(), source, side, target, half(Blocks.OAK_PLANKS, side.getOpposite()));
            else world().setBlockState(source, target);
            return ComponentLookup.resolve(world(), source).orElseThrow().components().stream()
                    .filter(ref -> ref.side() == side).findFirst().orElseThrow();
        }
        void release() { world().removeBlock(source.down(), false); }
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

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void singlesAndMixedPairsConserveEveryHalf(TestContext ctx) {
        var s = new Shaft(ctx);
        for (Block material : MATERIALS) for (Direction side : Direction.values()) for (boolean paired : List.of(false, true)) {
            var ref = s.prepare(material, side, paired);
            int total = paired ? 2 : 1;
            s.inventory(total, 0);
            ctx.assertFalse(FallingTransfer.start(s.world(), ref, s.world()::spawnEntity), "full support");
            s.release();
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
                s.expect(s.landing(), ref.state());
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
        for (Direction side : List.of(Direction.UP, Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH)) {
            var ref = s.prepare(Blocks.GRAVEL, side, !side.getAxis().isVertical());
            var partner = half(Blocks.SPRUCE_PLANKS, side.getOpposite());
            s.world().setBlockState(s.landing(), partner);
            s.release();
            var e = s.onlyCarrier();
            finishFlight(ctx, e);
            var pair = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
            ctx.assertTrue(pair.isDouble() && pair.components().stream().anyMatch(r -> r.state() == ref.state())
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
        s.release();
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
    public void powderCrossesWaterOrLandsInWater(TestContext ctx) {
        var s = new Shaft(ctx);
        for (boolean fast : List.of(false, true)) {
            Direction side = fast ? Direction.DOWN : Direction.NORTH;
            var ref = s.prepare(Blocks.WHITE_CONCRETE_POWDER, side, true);
            var water = fast ? s.source.down(3) : s.landing();
            s.world().setBlockState(water, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
            s.release();
            var e = s.onlyCarrier();
            expectPayload(ctx, e, ref);
            if (fast) {
                e.setVelocity(0, -5, 0); // Both ends of this step are dry.
                tick(e);
                ctx.assertTrue(e.isRemoved() && e.getY() < water.getY(), "must sweep across the water in one tick");
            } else finishFlight(ctx, e);
            s.expect(water, half(Blocks.WHITE_CONCRETE, side).with(Properties.WATERLOGGED, true));
            s.expect(s.source, half(Blocks.OAK_PLANKS, side.getOpposite()));
            s.inventory(2, 0);
            s.world().removeBlock(water, false);
            s.clear();
        }
        // In the last buildable water cell the same movement step can end below the world.
        var bottom = s.floor.withY(s.world().getBottomY());
        var edge = new Shaft(ctx, bottom, bottom.up(4));
        var terrain = new HashMap<BlockPos, BlockState>();
        for (int i = 0; i <= 4; i++) {
            var at = bottom.up(i);
            terrain.put(at, s.world().getBlockState(at));
            s.world().setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
        }
        var ref = edge.prepare(Blocks.WHITE_CONCRETE_POWDER, Direction.UP, false);
        edge.world().setBlockState(bottom, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        edge.release();
        var e = edge.onlyCarrier();
        e.setVelocity(0, -6, 0);
        tick(e);
        ctx.assertTrue(e.isRemoved() && e.getY() < bottom.getY(), "crossed water before leaving the world");
        edge.expect(bottom, half(Blocks.WHITE_CONCRETE, ref.side()).with(Properties.WATERLOGGED, true));
        edge.inventory(1, 0);
        terrain.forEach((at, state) -> s.world().setBlockState(at, state, Block.FORCE_STATE));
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
    public void rejectedMergePreservesDestinationAndCarrier(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.GRAVEL, Direction.UP, false);
        var partner = half(Blocks.BIRCH_PLANKS, Direction.DOWN);
        s.world().setBlockState(s.landing(), partner);
        s.release();
        var e = s.onlyCarrier();
        try (var probe = new ReplacementProbe(s.world(), s.landing(), () -> {})) {
            probe.rejectWrite = true;
            for (int i = 0; i < 80; i++) tick(e);
            ctx.assertTrue(probe.writes == 1, "rejected merge should not write twice");
        }
        ctx.assertTrue(expectPayload(ctx, e, ref).getCompound(FallingPayload.KEY).getBoolean("held"), "missing pending half");
        s.expect(s.source, Blocks.AIR.getDefaultState());
        s.expect(s.landing(), partner);
        s.inventory(1, 1);
        e.discard();
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void singleLeavesSourceWaterBehind(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.SAND, Direction.WEST, false);
        s.world().setBlockState(s.source, ref.state().with(Properties.WATERLOGGED, true));
        s.release();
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
    public void blockedLandingAndVoidRetainOneSavedCarrier(TestContext ctx) {
        var s = new Shaft(ctx);
        for (boolean voidFall : List.of(false, true)) {
            var ref = s.prepare(Blocks.SAND, Direction.DOWN, true);
            var obstacle = half(Blocks.STONE, Direction.DOWN);
            if (!voidFall) s.world().setBlockState(s.landing(), obstacle);
            s.release();
            var e = s.onlyCarrier();
            var terrain = new HashMap<BlockPos, BlockState>();
            if (voidFall) {
                // A real fall through the last buildable cell in a clear shaft.
                var bottom = s.source.withY(s.world().getBottomY());
                for (int i = 0; i <= 3; i++) {
                    var at = bottom.up(i);
                    terrain.put(at, s.world().getBlockState(at));
                    s.world().setBlockState(at, Blocks.AIR.getDefaultState(), Block.FORCE_STATE);
                }
                e.setPosition(Vec3d.ofBottomCenter(bottom.up(2)));
            }
            for (int i = 0; i < 80; i++) tick(e);
            var held = save(ctx, e);
            ctx.assertTrue(held.getCompound(FallingPayload.KEY).getBoolean("held"), "did not hold the obstructed carrier");
            e.discard();
            e = (FallingBlockEntity)EntityType.getEntityFromNbt(held, s.world()).orElseThrow();
            ctx.assertTrue(s.world().spawnEntity(e), "restore held carrier");
            for (int i = 0; i < 620; i++) tick(e);
            var nbt = expectPayload(ctx, e, ref);
            ctx.assertTrue(e.isAlive() && nbt.getCompound(FallingPayload.KEY).getBoolean("held"), "evidence carrier lost");
            s.expect(s.source, half(Blocks.OAK_PLANKS, Direction.UP));
            if (voidFall) {
                ctx.assertTrue(e.getY() == s.world().getBottomY(), "void guard did not run");
                new Shaft(ctx, e.getBlockPos(), s.source).inventory(1, 1);
            } else {
                s.expect(s.landing(), obstacle);
                s.inventory(2, 1);
            }
            e.discard();
            s.clear();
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
        s.release();
        var tagged = s.onlyCarrier();
        for (int i = 0; i < 80; i++) tick(tagged);
        ctx.assertTrue(expectPayload(ctx, tagged, ref).getCompound(FallingPayload.KEY).getBoolean("held"), "foreign merge accepted");
        s.expect(s.landing(), foreignBottom);
        s.inventory(1, 1);
        tagged.discard();
        s.world().removeBlock(s.landing(), false);
        s.world().setBlockState(s.source, Blocks.SAND.getDefaultState(), Block.FORCE_STATE);
        var vanilla = FallingBlockEntity.spawnFromBlock(s.world(), s.source, Blocks.SAND.getDefaultState());
        ctx.assertFalse(save(ctx, vanilla).contains(FallingPayload.KEY), "tag on vanilla sand");
        finishFlight(ctx, vanilla);
        ctx.assertTrue(s.world().getBlockState(s.landing()).isOf(Blocks.SAND), "vanilla ended at " + vanilla.getPos()
                + " against " + s.world().getBlockState(vanilla.getBlockPos().down()) + " in " + s.world().getBlockState(vanilla.getBlockPos()));
        s.inventory(0, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void reloadedPowderMergesWithWaterloggedComplement(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.WHITE_CONCRETE_POWDER, Direction.SOUTH, true);
        var dryPartner = half(Blocks.BIRCH_PLANKS, Direction.NORTH);
        s.world().setBlockState(s.landing(), dryPartner.with(Properties.WATERLOGGED, true));
        s.release();
        var restored = reloadInFlight(s, s.onlyCarrier(), ref);
        s.inventory(2, 1);
        finishFlight(ctx, restored);
        var pair = ComponentLookup.resolve(s.world(), s.landing()).orElseThrow();
        ctx.assertTrue(pair.isDouble() && pair.components().getFirst().state() == half(Blocks.WHITE_CONCRETE, Direction.SOUTH)
                && pair.components().getLast().state() == dryPartner, "only the arriving powder hardens");
        s.expect(s.source, half(Blocks.OAK_PLANKS, Direction.NORTH));
        s.inventory(3, 0);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "b1")
    public void unknownVersionAndInvalidSlotArePreservedForReview(TestContext ctx) {
        var s = new Shaft(ctx);
        var ref = s.prepare(Blocks.RED_SAND, Direction.EAST, true);
        s.release();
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
    public void crossingPowderSurvivesRealChunkUnload(TestContext ctx) {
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
        }).createAndAddReported(() -> crossAndUnload(ctx, shaft, west, east));
    }

    private static void crossAndUnload(TestContext ctx, Shaft shaft, ChunkPos west, ChunkPos east) {
        var world = shaft.world();
        var from = shaft.source;
        var landing = shaft.landing();
        var ref = shaft.prepare(Blocks.WHITE_CONCRETE_POWDER, Direction.NORTH, true);
        world.setBlockState(landing, Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
        shaft.release();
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
            ctx.assertTrue(world.getBlockState(landing).isOf(half(Blocks.WHITE_CONCRETE, Direction.NORTH).getBlock()), "waiting for landing after reload");
        }).createAndAddReported(() -> {
            try {
                shaft.expect(landing, half(Blocks.WHITE_CONCRETE, Direction.NORTH).with(Properties.WATERLOGGED, true));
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
