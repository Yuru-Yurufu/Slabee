package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import com.forestotzka.yurufu.slabee.component.persistence.ComponentStateCodec;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.TreeConfiguredFeatures;

import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;
import static net.minecraft.block.ConnectingBlock.FACING_PROPERTIES;

public class MushroomFaceGameTests implements FabricGameTest {
    private static final Block RED = Blocks.RED_MUSHROOM_BLOCK;
    private static final List<Block> MATERIALS = List.of(RED, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM);
    private static final BlockPos POS = new BlockPos(1, 2, 1);
    private static final Vec3d CENTER = new Vec3d(.5, .5, .5);

    private static BlockState mask(BlockState state, int bits) {
        for (Direction d : Direction.values()) state = state.with(FACING_PROPERTIES.get(d), (bits & (1 << d.getId())) != 0);
        return state;
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void fullAndHalfPlacementInEitherOrder(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        var base = RED.getDefaultState();
        for (boolean fullFirst : List.of(true, false)) {
            for (Direction d : List.of(Direction.DOWN, Direction.EAST)) {
                var at = POS.offset(d);
                var q = p.offset(d);
                world.setBlockState(p, Blocks.AIR.getDefaultState());
                world.setBlockState(q, Blocks.AIR.getDefaultState());
                // Lower half above a full block, or beside one. Use items for both placement directions.
                if (fullFirst) {
                    ctx.setBlockState(at, base);
                    placeItemOn(ctx, ModBlocks.RED_MUSHROOM_SLAB, at, d.getOpposite(), CENTER);
                } else {
                    ctx.setBlockState(POS, half(RED, Direction.DOWN));
                    placeItemOn(ctx, RED, POS, d, CENTER);
                }
                expectState(ctx, POS, half(RED, Direction.DOWN).with(FACING_PROPERTIES.get(d), false));
                BlockState full = d == Direction.DOWN ? base.with(MushroomBlock.UP, false) : base;
                expectState(ctx, at, full);
                world.setBlockState(p, Blocks.AIR.getDefaultState());
                expectState(ctx, at, full);
                world.setBlockState(q, Blocks.AIR.getDefaultState());
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void singleCoverageAndGapEveryDirection(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        for (Direction side : Direction.values()) {
            for (Direction face : Direction.values()) {
                for (Direction otherSide : Direction.values()) {
                    BlockState single = half(RED, side);
                    BlockState neighbor = half(RED, otherSide);
                    var result = single.getStateForNeighborUpdate(face, neighbor, world, p, p.offset(face));
                    boolean covered = face != side.getOpposite() && (otherSide == face.getOpposite()
                            || (side == otherSide && side.getAxis() != face.getAxis()));
                    var expected = single.with(FACING_PROPERTIES.get(face), !covered);
                    ctx.assertTrue(result == expected, "coverage " + List.of(side, face, otherSide));
                    ctx.assertTrue(result.getStateForNeighborUpdate(face, Blocks.AIR.getDefaultState(), world, p, p.offset(face))
                            == expected, "removal restored outer bit");
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void stackingAndRemovalEveryMaterialAndSlot(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        for (Block material : MATERIALS) {
            for (Direction side : Direction.values()) {
                for (Block partner : List.of(material, Blocks.STONE, material == RED ? Blocks.MUSHROOM_STEM : RED)) {
                    Direction seam = side.getOpposite();
                    var existing = half(material, side).with(FACING_PROPERTIES.get(side), false);
                    var added = half(partner, seam);
                    ctx.setBlockState(POS, existing);
                    placeItemOn(ctx, added.getBlock(), POS, seam, CENTER);
                    var container = ComponentLookup.resolve(world, p).orElseThrow();
                    var survivor = container.components().stream().filter(ref -> ref.side() == side).findFirst().orElseThrow();
                    var removed = container.partnerOf(survivor).orElseThrow();
                    boolean same = partner == material;
                    var expected = existing.with(FACING_PROPERTIES.get(seam), !same);
                    ctx.assertTrue(survivor.state() == expected && removed.state() ==
                            (same ? added.with(FACING_PROPERTIES.get(side), false) : added), "stack " + container.components());
                    ComponentPersistenceGameTests.checkNetworkAt(ctx, p);
                    ComponentMutations.removeComponent(world, removed, MutationCause.natural());
                    expectState(ctx, POS, expected);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void neighboringDoubleCombinesOnlyMatchingAreas(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        var q = p.east();
        for (Direction side : List.of(Direction.DOWN, Direction.NORTH, Direction.WEST)) {
            var single = half(RED, side);
            var partner = half(Blocks.MUSHROOM_STEM, side.getOpposite());
            ctx.setBlockState(POS, RED);
            pair(world, q, side, single, partner);
            boolean whole = side == Direction.WEST;
            expectState(ctx, POS, RED.getDefaultState().with(MushroomBlock.EAST, !whole));
            pair(world, q, side, single, half(RED, side.getOpposite()));
            expectState(ctx, POS, RED.getDefaultState().with(MushroomBlock.EAST, false));
            world.setBlockState(q, Blocks.AIR.getDefaultState());
        }
        // Two occupied receivers, one external face change and one publication.
        world.setBlockState(p, Blocks.AIR.getDefaultState());
        pair(world, p, Direction.UP, half(RED, Direction.UP), half(RED, Direction.DOWN));
        try (var probe = new ReplacementProbe(world, p, () -> {})) {
            world.setBlockState(q, RED.getDefaultState());
            var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(p);
            ctx.assertTrue(!be.getPositiveSlabState().get(MushroomBlock.EAST)
                    && !be.getNegativeSlabState().get(MushroomBlock.EAST) && probe.listeners == 1, "two slots, one update");
            world.setBlockState(q, Blocks.AIR.getDefaultState());
            world.setBlockState(q, RED.getDefaultState());
            ctx.assertTrue(probe.listeners == 1, "unchanged faces published");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void stackingAndRemovalOnlyTouchTheChangedFace(TestContext ctx) {
        // A legacy bottom half already beside red has an all-outside history.
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        ctx.setBlockState(POS.east(), RED.getDefaultState().with(MushroomBlock.WEST, false));
        world.setBlockState(p, half(RED, Direction.DOWN), Block.FORCE_STATE);
        placeItemOn(ctx, ModBlocks.RED_MUSHROOM_SLAB, POS, Direction.UP, CENTER);
        var pair = ComponentLookup.resolve(world, p).orElseThrow();
        var upper = pair.get(ComponentLocation.POSITIVE).orElseThrow();
        ctx.assertTrue(!upper.state().get(MushroomBlock.EAST), "newly placed side checks its neighbor");
        ComponentMutations.removeComponent(world, upper, MutationCause.natural());
        expectState(ctx, POS, half(RED, Direction.DOWN).with(MushroomBlock.UP, false));
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void everyMaskAndLegacyDefaults(TestContext ctx) {
        var blocks = ctx.getWorld().getRegistryManager().getWrapperOrThrow(RegistryKeys.BLOCK);
        for (Block material : MATERIALS) {
            for (Direction side : List.of(Direction.UP, Direction.EAST, Direction.SOUTH)) {
                boolean horizontal = side == Direction.UP;
                var family = horizontal ? ComponentStateCodec.Family.HORIZONTAL : ComponentStateCodec.Family.VERTICAL;
                var axis = horizontal ? null : side == Direction.EAST ? VerticalSlabAxis.X : VerticalSlabAxis.Z;
                for (int bits = 0; bits < 64; bits++) {
                    var a = mask(half(material, side), bits);
                    var b = mask(half(material, side.getOpposite()), 63 - bits);
                    for (boolean sync : List.of(false, true)) {
                        var nbt = new NbtCompound();
                        ComponentStateCodec.write(nbt, family, a, b, axis, sync);
                        var read = ComponentStateCodec.read(nbt, family, blocks, ComponentStateCodec.Catalog.SLABEE, axis,
                                problem -> { throw new AssertionError(problem); }, sync);
                        ctx.assertTrue(read.positive().orElseThrow() == a && read.negative().orElseThrow() == b, "mask " + bits);
                    }
                    ctx.assertTrue(NbtHelper.toBlockState(blocks, NbtHelper.fromBlockState(a)) == a, "single mask " + bits);
                }
                var legacySingle = NbtHelper.fromBlockState(half(material, side));
                FACING_PROPERTIES.values().forEach(bit -> legacySingle.getCompound("Properties").remove(bit.getName()));
                ctx.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, legacySingle).getOrThrow()
                        == mask(half(material, side), 63), "legacy Single chunk palette");
                var old = new NbtCompound();
                ComponentStateCodec.write(old, family, half(material, side), half(material, side.getOpposite()), axis, false);
                for (var slot : List.of("positive", "negative")) old.getCompound("slabee_components").getCompound(slot).remove("Properties");
                for (boolean legacy : List.of(false, true)) {
                    if (legacy) old.remove("slabee_components");
                    var read = ComponentStateCodec.read(old, family, blocks, ComponentStateCodec.Catalog.SLABEE, axis,
                            problem -> { throw new AssertionError(problem); }, false);
                    ctx.assertTrue(read.positive().orElseThrow() == mask(half(material, side), 63)
                            && read.negative().orElseThrow() == mask(half(material, side.getOpposite()), 63), "old faces");
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void neighborPlacementImmediatelyAfterRead(TestContext ctx) {
        var world = ctx.getWorld();
        var p = ctx.getAbsolutePos(POS);
        pair(world, p, Direction.DOWN, half(RED, Direction.DOWN), half(RED, Direction.UP));
        var be = (AbstractDoubleSlabBlockEntity) world.getBlockEntity(p);
        be.read(be.createComponentlessNbt(world.getRegistryManager()), world.getRegistryManager());
        ctx.assertTrue(be.hasPendingRead(), "pre-activation interval");
        placeItemOn(ctx, RED, POS, Direction.EAST, CENTER);
        expectState(ctx, POS.east(), RED.getDefaultState().with(MushroomBlock.WEST, false));
        ctx.setBlockState(POS.east(), Blocks.AIR);
        var saved = be.createComponentlessNbt(world.getRegistryManager());
        be.read(saved, world.getRegistryManager());

        // A legacy Z pair can briefly have an X outer state. A save after contact must
        // publish the authoritative axis together with its newly recorded slot properties.
        var legacyPos = POS.south(2);
        ctx.setBlockState(legacyPos, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState()
                .with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.X));
        var legacy = new NbtCompound();
        ComponentStateCodec.write(legacy, ComponentStateCodec.Family.VERTICAL, half(RED, Direction.SOUTH),
                half(Blocks.MUSHROOM_STEM, Direction.NORTH), VerticalSlabAxis.Z);
        legacy.remove(ComponentStateCodec.COMPONENTS_KEY);
        var vertical = (AbstractDoubleSlabBlockEntity) ctx.getBlockEntity(legacyPos);
        vertical.read(legacy, world.getRegistryManager());
        ctx.setBlockState(legacyPos.east(), RED);
        ctx.assertTrue(ctx.getBlockState(legacyPos).get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.Z, "legacy axis on edit");
        vertical.read(vertical.createComponentlessNbt(world.getRegistryManager()), world.getRegistryManager());
        ctx.waitAndRun(2, () -> {
            ctx.assertTrue(vertical.getPositiveSlabState() == half(RED, Direction.SOUTH).with(MushroomBlock.EAST, false)
                    && vertical.getNegativeSlabState() == half(Blocks.MUSHROOM_STEM, Direction.NORTH), "legacy slot edit before save");
            ctx.assertTrue(!be.getPositiveSlabState().get(MushroomBlock.EAST)
                    && !be.getNegativeSlabState().get(MushroomBlock.EAST), "new contact survived activation and removal");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void generatedCapsAndStemsKeepVanillaHistory(TestContext ctx) {
        var world = ctx.getWorld();
        for (boolean red : List.of(false, true)) {
            var p = ctx.getAbsolutePos(POS).up(12).east(red ? 10 : 0);
            world.setBlockState(p.down(), Blocks.DIRT.getDefaultState());
            var key = red ? TreeConfiguredFeatures.HUGE_RED_MUSHROOM : TreeConfiguredFeatures.HUGE_BROWN_MUSHROOM;
            var feature = world.getRegistryManager().get(RegistryKeys.CONFIGURED_FEATURE).get(key);
            ctx.assertTrue(feature.generate(world, world.getChunkManager().getChunkGenerator(), Random.create(11), p), "generate " + key);
            var stem = world.getBlockState(p);
            ctx.assertTrue(stem.isOf(Blocks.MUSHROOM_STEM) && !stem.get(MushroomBlock.UP) && !stem.get(MushroomBlock.DOWN), "stem ends");
            int h = 1;
            while (world.getBlockState(p.up(h)).isOf(Blocks.MUSHROOM_STEM)) h++;
            var cap = world.getBlockState(p.up(h));
            ctx.assertTrue(cap.isOf(red ? RED : Blocks.BROWN_MUSHROOM_BLOCK) && cap.get(MushroomBlock.UP)
                    && !cap.get(MushroomBlock.DOWN) && !cap.get(MushroomBlock.NORTH), "center cap " + cap);
            world.removeBlock(p.up(h - 1), false);
            ctx.assertTrue(world.getBlockState(p.up(h)) == cap, "exposed generated underside");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom")
    public void rotateAndMirrorSingleFaceHistory(TestContext ctx) {
        for (Direction side : Direction.values()) {
            for (Direction marked : Direction.values()) {
                var state = half(RED, side).with(FACING_PROPERTIES.get(marked), false);
                for (BlockRotation rotation : BlockRotation.values()) {
                    var expected = half(RED, rotation.rotate(side)).with(FACING_PROPERTIES.get(rotation.rotate(marked)), false);
                    ctx.assertTrue(state.rotate(rotation) == expected, "rotate " + side + " " + marked);
                }
                for (BlockMirror mirror : BlockMirror.values()) {
                    var expected = half(RED, mirror.apply(side)).with(FACING_PROPERTIES.get(mirror.apply(marked)), false);
                    ctx.assertTrue(state.mirror(mirror) == expected, "mirror " + side + " " + marked);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "mushroom", tickLimit = CHUNK_RELOAD_TICKS)
    public void exposedSeamSurvivesTwoChunkReloads(TestContext ctx) {
        var world = ctx.getWorld();
        var remote = POS.east(2048);
        var p = ctx.getAbsolutePos(remote);
        var chunk = new ChunkPos(p);
        var survivor = half(RED, Direction.WEST).with(MushroomBlock.NORTH, false);
        ctx.setBlockState(remote, survivor);
        placeItemOn(ctx, survivor.getBlock(), remote, Direction.EAST, CENTER);
        var expected = survivor.with(MushroomBlock.EAST, false);
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertFalse(world.getChunkManager().isChunkLoaded(chunk.x, chunk.z), "wait for Double unload");
        }).createAndAdd(() -> {
            var slots = ComponentLookup.resolve(world, p).orElseThrow(() -> new net.minecraft.test.GameTestException("wait for Double load"));
            ComponentPersistenceGameTests.checkNetworkAt(ctx, p);
            ctx.assertTrue(slots.get(ComponentLocation.NEGATIVE).orElseThrow().state() == expected, "persisted seam");
            ComponentMutations.removeComponent(world, slots.get(ComponentLocation.POSITIVE).orElseThrow(), MutationCause.natural());
            expectState(ctx, remote, expected);
        }).createAndAdd(() -> {
            ctx.assertFalse(world.getChunkManager().isChunkLoaded(chunk.x, chunk.z), "wait for Single unload");
        }).createAndAddReported(() -> {
            expectState(ctx, remote, expected);
            ctx.setBlockState(remote, Blocks.AIR);
        }).completeIfSuccessful();
    }
}
