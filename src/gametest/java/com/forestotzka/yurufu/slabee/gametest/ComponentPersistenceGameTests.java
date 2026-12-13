package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.StringNbtReader;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkData;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.state.property.Properties;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class ComponentPersistenceGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static NbtCompound fixture(String name) {
        try (var input = Objects.requireNonNull(ComponentPersistenceGameTests.class.getResourceAsStream("/persistence/" + name + ".snbt"))) {
            return parse(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static NbtCompound parse(String snbt) {
        try {
            return StringNbtReader.parse(snbt);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new AssertionError(e);
        }
    }

    private static AbstractDoubleSlabBlockEntity be(TestContext ctx, BlockPos pos) {
        return (AbstractDoubleSlabBlockEntity) ctx.getBlockEntity(pos);
    }

    private static void read(TestContext ctx, BlockPos pos, NbtCompound nbt) {
        be(ctx, pos).read(nbt, ctx.getWorld().getRegistryManager());
    }

    private static NbtCompound save(TestContext ctx, BlockPos pos) {
        return be(ctx, pos).createComponentlessNbt(ctx.getWorld().getRegistryManager());
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void migrateBeta3WithoutResaving(TestContext ctx) {
        var world = ctx.getWorld();
        placeDouble(ctx, POS, ModBlocks.GRASS_SLAB, Blocks.STONE_SLAB);
        world.setBlockState(ctx.getAbsolutePos(POS.up()), Blocks.SNOW_BLOCK.getDefaultState(), Block.FORCE_STATE);
        read(ctx, POS, fixture("beta3-horizontal"));
        BlockPos x = POS.east(2);
        BlockPos z = POS.south(2);
        for (BlockPos rel : List.of(x, z)) {
            boolean wantX = rel.equals(x);
            BlockState before = ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState()
                    .with(DoubleVerticalSlabBlock.AXIS, wantX ? VerticalSlabAxis.Z : VerticalSlabAxis.X);
            ctx.setBlockState(rel, before);
            var input = fixture(wantX ? "beta3-vertical-x" : "beta3-vertical-z");
            try (var probe = new ReplacementProbe(world, ctx.getAbsolutePos(rel), () -> {})) {
                var decoded = BlockEntity.createFromNbt(ctx.getAbsolutePos(rel), before, input, world.getRegistryManager());
                ctx.assertTrue(decoded != null && !decoded.hasWorld(), "チャンク読込中の BE");
                world.addBlockEntity(decoded);
                ctx.assertTrue(probe.writes + probe.listeners + probe.dirty + probe.neighbors == 0, "readNbt が world を変更した");
            }
            ctx.assertTrue(ctx.getBlockState(rel) == before && ComponentLookup.resolve(world, ctx.getAbsolutePos(rel)).isEmpty(),
                    "軸の移行前の参照が見えた");
            var pending = save(ctx, rel);
            ctx.assertTrue(!pending.contains("slabee_components") && pending.getString("axis").equals(input.getString("axis")),
                    "移行前の保存 " + pending);
        }
        var migration = new ReplacementProbe(world, ctx.getAbsolutePos(POS), () -> {});
        ctx.waitAndRun(2, () -> {
            try (migration) {
                ctx.assertTrue(migration.writes == 0 && migration.neighbors == 0 && migration.listeners == 1,
                        "雪と下側の土を反映するときは描画だけを更新する");
            }
            var horizontal = be(ctx, POS);
            expectHalves(ctx, horizontal, ModBlocks.GRASS_SLAB, ModBlocks.DIRT_SLAB);
            ctx.assertTrue(horizontal.getPositiveSlabState().get(Properties.SNOWY)
                    && horizontal.getPositiveSlabState().get(Properties.SLAB_TYPE) == SlabType.TOP, "旧形式の雪とスロット");
            var saved = save(ctx, POS);
            ctx.assertTrue(saved.getCompound("positive_slab").getString("facing").equals("west")
                    && saved.getCompound("negative_slab").getString("id").equals("slabee:dirt_slab")
                    && saved.getCompound("slabee_components").getInt("version") == 1, "移行後の保存 " + saved);
            for (BlockPos rel : List.of(x, z)) {
                boolean wantX = rel.equals(x);
                var slabs = be(ctx, rel);
                expectHalves(ctx, slabs, wantX ? ModBlocks.STONE_VERTICAL_SLAB : ModBlocks.OAK_VERTICAL_SLAB,
                        wantX ? ModBlocks.OAK_VERTICAL_SLAB : ModBlocks.GLASS_VERTICAL_SLAB);
                ctx.assertTrue(ctx.getBlockState(rel).get(DoubleVerticalSlabBlock.AXIS) == (wantX ? VerticalSlabAxis.X : VerticalSlabAxis.Z)
                        && slabs.getPositiveSlabState().get(VerticalSlabBlock.FACING) == (wantX ? Direction.EAST : Direction.SOUTH)
                        && slabs.getNegativeSlabState().get(VerticalSlabBlock.FACING) == (wantX ? Direction.WEST : Direction.NORTH), "移行後の軸");
            }
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void versionedAxisEnvironmentAndNetwork(TestContext ctx) {
        ctx.setBlockState(POS, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.Z));
        ctx.setBlockState(POS.up(), Blocks.SNOW_BLOCK);
        read(ctx, POS, fixture("v1-vertical"));
        var rotated = POS.east(2);
        ctx.setBlockState(rotated, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.X));
        var legacy = fixture("beta3-vertical-x");
        legacy.putString("axis", "?");
        read(ctx, rotated, legacy);
        ctx.setBlockState(rotated, ctx.getBlockState(rotated).with(DoubleVerticalSlabBlock.AXIS, VerticalSlabAxis.Z));
        ctx.waitAndRun(2, () -> {
            ctx.assertTrue(be(ctx, rotated).getPositiveSlabState().get(VerticalSlabBlock.FACING) == Direction.SOUTH
                    && save(ctx, rotated).getString("axis").equals("Z"), "有効な旧 axis がないときは確定時の外側に従う");
            var slabs = be(ctx, POS);
            var expected = ModBlocks.GRASS_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.SOUTH).with(Properties.SNOWY, true);
            ctx.assertTrue(slabs.getPositiveSlabState() == expected && slabs.getNegativeSlabState().get(VerticalSlabBlock.FACING) == Direction.NORTH,
                    "外側の軸・周りの雪 " + slabs.getRenderData());
            var disk = save(ctx, POS);
            ctx.assertTrue(disk.getString("axis").equals("Z")
                    && !disk.getCompound("slabee_components").getCompound("positive").contains("Properties"), "保存の所有権 " + disk);
            checkNetwork(ctx, POS);
            ctx.complete();
        });
    }

    /** 初回入場・再入場のチャンクデータと、更新パケットをそれぞれ新しい BE へ適用する。 */
    private static void checkNetwork(TestContext ctx, BlockPos rel) {
        checkNetworkAt(ctx, ctx.getAbsolutePos(rel));
    }

    static void checkNetworkAt(TestContext ctx, BlockPos pos) {
        ServerWorld world = ctx.getWorld();
        var slabs = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        NbtCompound update = ((BlockEntityUpdateS2CPacket)slabs.toUpdatePacket()).getNbt();
        var chunk = world.getWorldChunk(pos);
        var initial = new AtomicReference<NbtCompound>();
        new ChunkData(chunk).getBlockEntities(chunk.getPos().x, chunk.getPos().z).accept((p, type, nbt) -> {
            if (pos.equals(p) && type == slabs.getType()) initial.set(nbt);
        });
        for (var nbt : List.of(update, initial.get())) {
            ctx.assertTrue(!nbt.contains("positive_render_state") && !nbt.contains("negative_render_state")
                    && nbt.getCompound("slabee_components").getInt("version") == 1, "通信形式 " + nbt);
            var mirror = (AbstractDoubleSlabBlockEntity)slabs.getType().instantiate(pos, world.getBlockState(pos));
            mirror.read(nbt, world.getRegistryManager());
            ctx.assertTrue(slabs.getRenderData().equals(mirror.getRenderData()), "受信側の描画データ " + nbt);
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void repairOnlyExplicitLostSlots(TestContext ctx) {
        var positive = POS;
        var negative = POS.east(2);
        var air = POS.south(2);
        var corrected = POS.east(2).south(2);
        for (var pos : List.of(positive, negative, air, corrected)) ctx.setBlockState(pos, ModBlocks.DOUBLE_SLAB_BLOCK);
        read(ctx, positive, fixture("v1-malformed"));
        read(ctx, negative, parse("{positive_slab:{id:'slabee:stone_vertical_slab'},negative_slab:{id:'slabee:grass_slab'}}"));
        ctx.setBlockState(negative.up(), Blocks.SNOW_BLOCK);
        var broken = parse("{slabee_components:{version:1,positive:{Name:'removed:gone'},negative:{}}}");
        read(ctx, air, broken);
        read(ctx, corrected, broken);
        read(ctx, corrected, fixture("v1-horizontal"));
        ctx.assertTrue(save(ctx, air).equals(broken), "修復前の保存で欠損が既定ハーフに変わった");
        ctx.waitAndRun(2, () -> {
            expectState(ctx, positive, ModBlocks.DIRT_PATH_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.TOP));
            expectState(ctx, negative, ModBlocks.GRASS_SLAB.getDefaultState().with(Properties.SNOWY, true));
            ctx.expectBlock(Blocks.AIR, air);
            for (var pos : List.of(positive, negative, air)) {
                ctx.assertTrue(ctx.getWorld().getBlockEntity(ctx.getAbsolutePos(pos)) == null, "不要な BE " + pos);
            }
            expectHalves(ctx, be(ctx, corrected), ModBlocks.DIRT_PATH_SLAB, ModBlocks.GRASS_SLAB);
            ctx.assertFalse(be(ctx, corrected).getPositiveSlabState().get(Properties.PERSISTENT), "有効な固有状態が失われた");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "farmland")
    public void repairUncoveredFarmlandWithoutLosingMoisture(TestContext ctx) {
        ctx.setBlockState(POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        read(ctx, POS, parse("{slabee_components:{version:1,positive:{Name:'removed:gone'},"
                + "negative:{Name:'slabee:farmland_slab',Properties:{moisture:'5'}}}}"));
        ctx.waitAndRun(2, () -> {
            expectState(ctx, POS, ModBlocks.FARMLAND_SLAB.getDefaultState().with(Properties.MOISTURE, 5));
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void recoverEveryVerticalSlotWithTheAuthoritativeAxis(TestContext ctx) {
        for (VerticalSlabAxis axis : VerticalSlabAxis.values()) {
            for (boolean positive : List.of(false, true)) {
                var rel = POS.add(positive ? 2 : 0, 0, axis == VerticalSlabAxis.X ? 0 : 2);
                ctx.setBlockState(rel, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS, axis));
                var nbt = fixture("v1-vertical");
                var slots = nbt.getCompound("slabee_components");
                slots.remove(positive ? "negative" : "positive");
                // 互換 ID が残っていても、v1 の欠損側を復活させない。
                read(ctx, rel, nbt);
            }
        }
        ctx.waitAndRun(2, () -> {
            for (VerticalSlabAxis axis : VerticalSlabAxis.values()) {
                for (boolean positive : List.of(false, true)) {
                    var rel = POS.add(positive ? 2 : 0, 0, axis == VerticalSlabAxis.X ? 0 : 2);
                    Block material = positive ? ModBlocks.GRASS_VERTICAL_SLAB : ModBlocks.STONE_VERTICAL_SLAB;
                    Direction side = axis == VerticalSlabAxis.X ? Direction.EAST : Direction.SOUTH;
                    expectState(ctx, rel, material.getDefaultState().with(VerticalSlabBlock.FACING, positive ? side : side.getOpposite()));
                    ctx.assertTrue(ctx.getWorld().getBlockEntity(ctx.getAbsolutePos(rel)) == null, "縦の単体に BE が残った");
                }
            }
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void placementAndPartialDataNeverClearValidCells(TestContext ctx) {
        var world = ctx.getWorld();
        BlockPos copied = POS.east(2);
        BlockPos command = POS.south(2);
        BlockPos stale = copied.south(2);
        placeDouble(ctx, POS, Blocks.OAK_SLAB, Blocks.BIRCH_SLAB);
        var pos = ctx.getAbsolutePos(POS);
        var template = new StructureTemplate();
        template.saveFromWorld(world, pos, new Vec3i(1, 1, 1), false, Blocks.STRUCTURE_VOID);
        var dest = ctx.getAbsolutePos(copied);
        ctx.assertTrue(template.place(world, dest, dest, new StructurePlacementData(), world.random, Block.NOTIFY_ALL), "構造物設置");
        var cp = ctx.getAbsolutePos(command);
        world.getServer().getCommandManager().executeWithPrefix(world.getServer().getCommandSource().withWorld(world),
                "setblock " + cp.getX() + " " + cp.getY() + " " + cp.getZ() + " slabee:double_slab_block");
        for (var empty : List.of("{}", "{id:'slabee:double_slab_block',x:1}", "{axis:'X'}", "{slabee_components:{version:1}}")) {
            read(ctx, POS, parse(empty));
            read(ctx, command, parse(empty));
        }
        // 古い BE の遅延処理が、同じ位置に新しく置いた正常なダブルを変更しない。
        ctx.setBlockState(stale, ModBlocks.DOUBLE_SLAB_BLOCK);
        read(ctx, stale, parse("{positive_slab:{id:'unknown:lost'}}"));
        ctx.setBlockState(stale, Blocks.AIR);
        placeDouble(ctx, stale, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        var named = POS.north(2);
        var stack = new ItemStack(Blocks.OAK_SLAB);
        var name = Text.literal("上のハーフ");
        stack.set(DataComponentTypes.CUSTOM_NAME, name);
        ctx.setBlockState(named, Blocks.STONE_SLAB);
        placeItemOn(ctx, stack, named, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
        ctx.waitAndRun(3, () -> {
            ctx.assertTrue(name.equals(be(ctx, named).getComponents().get(DataComponentTypes.CUSTOM_NAME)), "設置アイテムのデータ");
            for (var rel : List.of(POS, copied)) expectHalves(ctx, be(ctx, rel), Blocks.OAK_SLAB, Blocks.BIRCH_SLAB);
            expectHalves(ctx, be(ctx, command), ModBlocks.PURPLE_CONCRETE_SLAB, ModBlocks.BLACK_CONCRETE_SLAB);
            expectHalves(ctx, be(ctx, stale), Blocks.STONE_SLAB, Blocks.OAK_SLAB);
            for (var block : List.of(ModBlocks.DOUBLE_SLAB_BLOCK, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
                var outer = (AbstractDoubleSlabBlock)block;
                var state = outer.getDefaultState();
                ctx.assertTrue(outer.getTicker(world, state, outer.createBlockEntity(pos, state).getType()) == null, "常時 ticker " + block);
            }
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dataCommandPublishesTheCommittedPairByNextTick(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        placeDouble(ctx, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        world.getServer().getCommandManager().executeWithPrefix(world.getServer().getCommandSource().withWorld(world),
                "data modify block " + pos.getX() + " " + pos.getY() + " " + pos.getZ()
                        + " slabee_components.positive.Name set value 'slabee:glowstone_slab'");
        var probe = new ReplacementProbe(world, pos, () -> {
            ctx.assertTrue(ctx.getBlockState(POS).getLuminance() == 15, "通知時の明るさ");
            expectHalves(ctx, be(ctx, POS), ModBlocks.GLOWSTONE_SLAB, Blocks.STONE_SLAB);
        });
        ctx.waitAndRun(1, () -> {
            try (probe) {
                ctx.assertTrue(probe.writes == 1 && probe.listeners == 1 && probe.neighbors == 1, "読込後の書込・同期・隣通知");
                var data = new net.minecraft.command.BlockDataObject(be(ctx, POS), pos).getNbt();
                ctx.assertTrue(data.getCompound("slabee_components").getCompound("positive").getString("Name")
                        .equals(data.getCompound("positive_slab").getString("id")), "/data と互換 ID " + data);
                checkNetwork(ctx, POS);
            }
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void rejectedRepairRetriesAndRetainsItsInput(TestContext ctx) {
        placeDouble(ctx, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var input = parse("{negative_slab:{id:'minecraft:birch_slab'}}");
        read(ctx, POS, input);
        var probe = new ReplacementProbe(world, pos, () -> {});
        probe.rejectWrite = true;
        ctx.waitAndRun(1, () -> {
            try (probe) {
                ctx.assertTrue(probe.writes == 1 && probe.listeners == 0 && probe.dirty == 0 && probe.neighbors == 0, "修復失敗時の通知");
                ctx.assertTrue(save(ctx, POS).equals(input), "失敗時に元の入力が失われた");
            }
        });
        ctx.waitAndRun(3, () -> {
            expectState(ctx, POS, Blocks.BIRCH_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.BOTTOM));
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void futureSchemaAndIncompletePacket(TestContext ctx) {
        placeDouble(ctx, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        var nbt = fixture("beta3-horizontal");
        nbt.put("slabee_components", parse("{version:31,positive:{Name:'minecraft:air'},negative:{Name:'minecraft:air'}}"));
        read(ctx, POS, nbt);
        ctx.waitAndRun(2, () -> {
            var slabs = be(ctx, POS);
            expectHalves(ctx, slabs, ModBlocks.GRASS_SLAB, ModBlocks.DIRT_SLAB);
            var mirror = new DoubleSlabBlockEntity(ctx.getAbsolutePos(POS), ctx.getBlockState(POS));
            var registries = ctx.getWorld().getRegistryManager();
            mirror.read(slabs.toInitialChunkDataNbt(registries), registries);
            var good = mirror.getRenderData();
            mirror.read(new NbtCompound(), registries);
            mirror.read(parse("{slabee_components:{version:1,sync:1b,negative:{Name:'minecraft:stone_slab'}}}"), registries);
            ctx.assertTrue(good.equals(mirror.getRenderData()), "不完全な通信データが既存の描画を壊した");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void beta3RestoresRegisteredForeignSlabs(TestContext ctx) {
        ctx.assertFalse(ModBlockMap.isMappedSlab(ForeignSlabs.HORIZONTAL) || ModBlockMap.isMappedVerticalSlab(ForeignSlabs.VERTICAL),
                "対応表にないハーフを使う");
        var vertical = POS.east(2);
        ctx.setBlockState(POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        ctx.setBlockState(vertical, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK);
        read(ctx, POS, parse("{positive_slab:{id:'slabee-gametest:foreign_slab',facing:'west'},negative_slab:{id:'minecraft:oak_slab',facing:'south'}}"));
        read(ctx, vertical, parse("{axis:'Z',positive_slab:{id:'slabee:stone_vertical_slab'},negative_slab:{id:'slabee-gametest:foreign_vertical_slab'}}"));
        ctx.waitAndRun(2, () -> {
            expectHalves(ctx, be(ctx, POS), ForeignSlabs.HORIZONTAL, Blocks.OAK_SLAB);
            expectHalves(ctx, be(ctx, vertical), ModBlocks.STONE_VERTICAL_SLAB, ForeignSlabs.VERTICAL);
            ctx.assertTrue(be(ctx, vertical).getNegativeSlabState().get(VerticalSlabBlock.FACING) == Direction.NORTH, "他 MOD の縦の向き");
            checkNetwork(ctx, POS);
            checkNetwork(ctx, vertical);
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void foreignSlabSurvivesStackReloadAndPlayerBreak(TestContext ctx) {
        var world = ctx.getWorld();
        var remote = POS.south(800);
        var pos = ctx.getAbsolutePos(remote);
        var chunk = new ChunkPos(pos);
        var foreign = ForeignSlabs.HORIZONTAL.getDefaultState().with(Properties.PERSISTENT, false);
        ctx.setBlockState(remote, foreign);
        placeItemOn(ctx, Blocks.OAK_SLAB, remote, Direction.UP, new Vec3d(0.5, 1, 0.5));
        var original = be(ctx, remote);
        expectHalves(ctx, original, Blocks.OAK_SLAB, ForeignSlabs.HORIZONTAL);
        var expected = original.getNegativeSlabState();
        ctx.assertFalse(expected.get(Properties.PERSISTENT), "固有状態を保持して設置する");
        var unload = new ReplacementProbe(world, pos, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(unload.chunkUnloads > 0 && !world.getChunkManager().isChunkLoaded(chunk.x, chunk.z), "他 MOD のハーフのアンロード待ち");
            unload.close();
        }).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() -> {
            ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong())
                    && ComponentLookup.resolve(world, pos).isPresent(), "ブロック tick と読込待ち");
        }).createAndAddReported(() -> {
            try {
                ctx.assertTrue(original != be(ctx, remote) && be(ctx, remote).getNegativeSlabState() == expected, "別の BE で復元する");
                checkNetwork(ctx, remote);
                var player = ctx.createMockCreativeServerPlayerInWorld();
                player.setSneaking(true);
                HalfBreakGameTests.aim(ctx, player, Vec3d.of(remote).add(0.5, 2, 0.5), Vec3d.of(remote).add(0.5, 1, 0.5));
                player.interactionManager.tryBreakBlock(pos);
                expectState(ctx, remote, expected);
                ctx.assertTrue(world.getBlockEntity(pos) == null, "他 MOD のハーフが単体で残る");
                ctx.setBlockState(remote, Blocks.AIR);
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void legacyLoadAtChunkEdgeDoesNotLoadNeighbor(TestContext ctx) {
        var world = ctx.getWorld();
        var manager = world.getChunkManager();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.east(1536)));
        var pos = chunk.getBlockPos(15, ctx.getAbsolutePos(POS).getY(), 6);
        var leaf = pos.south();
        var lost = pos.south(2);
        var light = pos.south(3);
        var positions = List.of(pos, leaf, lost, light);
        var inputs = List.of(
                "{positive_slab:{id:'minecraft:oak_slab'},negative_slab:{id:'minecraft:stone_slab'}}",
                "{positive_slab:{id:'slabee-gametest:foreign_slab'},negative_slab:{id:'minecraft:stone_slab'}}",
                "{positive_slab:{id:'minecraft:oak_slab'},negative_slab:{id:'removed:slab'}}",
                "{positive_slab:{id:'slabee:glowstone_slab'},negative_slab:{id:'minecraft:stone_slab'}}");
        var storage = world.getWorldChunk(pos);
        // チャンクの未展開 NBT に旧データを入れ、実際のチャンク保存と次回の読込を通す。
        for (int i = 0; i < positions.size(); i++) {
            var at = positions.get(i);
            var data = parse(inputs.get(i));
            data.putString("id", "slabee:double_slab_block");
            data.putInt("x", at.getX());
            data.putInt("y", at.getY());
            data.putInt("z", at.getZ());
            world.setBlockState(at, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState(), Block.FORCE_STATE);
            storage.removeBlockEntity(at);
            storage.addPendingBlockEntityNbt(data);
        }
        // tick末の移行より先に旧形式をディスクに確定し、そのデータを再読込する。
        manager.save(true);
        var probe = new ReplacementProbe(world, pos, () -> {});
        var east = new ReplacementProbe(world, pos.east(), () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(probe.chunkUnloads == 1 && !manager.isChunkLoaded(chunk.x, chunk.z), "境界のアンロード待ち");
        }).createAndAddReported(() -> {
            manager.addTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
            ctx.assertFalse(manager.isChunkLoaded(chunk.x + 1, chunk.z), "隣は未ロード");
            for (var at : positions) {
                var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(at);
                ctx.assertTrue(!be.createComponentlessNbt(world.getRegistryManager()).contains("slabee_components"), "旧形式の実チャンク " + at);
            }
        }).createAndAdd(() -> {
            ctx.assertTrue(ComponentLookup.resolve(world, pos).isPresent(), "同じ外側の移行待ち");
        }).createAndAddReported(() -> {
            try (east) {
                ctx.assertFalse(manager.isTickingFutureReady(chunk.toLong()), "FULL のみのチャンク");
                ctx.assertTrue(probe.chunkLoads == 1 && east.chunkLoads == 0 && !manager.isChunkLoaded(chunk.x + 1, chunk.z),
                        "境界のチャンクと隣の実ロード回数 " + List.of(probe.chunkLoads, east.chunkLoads));
                ctx.assertTrue(probe.writes == 0 && probe.neighbors == 0 && probe.dirty == 0 && probe.listeners == 0,
                        "形式だけの移行 " + List.of(probe.writes, probe.neighbors, probe.dirty, probe.listeners));
                expectHalves(ctx, (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos), Blocks.OAK_SLAB, Blocks.STONE_SLAB);
                for (int i = 1; i < positions.size(); i++) {
                    var be = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(positions.get(i));
                    ctx.assertTrue(be.createComponentlessNbt(world.getRegistryManager()).equals(parse(inputs.get(i))), "待機中の保存 " + i);
                }
                var packet = ((AbstractDoubleSlabBlockEntity)world.getBlockEntity(leaf)).toInitialChunkDataNbt(world.getRegistryManager());
                ctx.assertTrue(packet.getCompound("positive_slab").getString("id").equals("slabee-gametest:foreign_slab"), "待機中の初回同期");
            } finally {
                manager.removeTicket(ChunkTicketType.FORCED, chunk, 0, chunk);
            }
        }).createAndAdd(() -> {
            ctx.assertTrue(probe.chunkUnloads == 2 && !manager.isChunkLoaded(chunk.x, chunk.z), "修復待ちでのアンロード");
        }).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() -> {
            ctx.assertTrue(world.getBlockState(light).getLuminance() == 15 && world.getBlockState(lost).isOf(Blocks.OAK_SLAB)
                    && ComponentLookup.resolve(world, leaf).isPresent(), "ブロック tick 可能になってから修復する");
        }).createAndAddReported(() -> {
            try (probe) {
                ctx.assertTrue(probe.chunkLoads == 2, "待機中の保存から再読込");
                var state = ((AbstractDoubleSlabBlockEntity)world.getBlockEntity(leaf)).getPositiveSlabState();
                ctx.assertTrue(state.isOf(ForeignSlabs.HORIZONTAL) && state.get(Properties.DISTANCE_1_7) == 7, "再読込後の距離");
                for (var at : positions) world.setBlockState(at, Blocks.AIR.getDefaultState());
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void ownedStateSurvivesDoubleAndSingleChunkReload(TestContext ctx) {
        var world = ctx.getWorld();
        BlockPos remote = POS.west(512);
        BlockPos pos = ctx.getAbsolutePos(remote);
        var chunk = new ChunkPos(pos);
        boolean persistent = !ModBlocks.DIRT_PATH_SLAB.getDefaultState().get(Properties.PERSISTENT);
        // 通常のアイテム設置で、先に置いてあったハーフの状態が保持される。
        ctx.setBlockState(remote, ModBlocks.DIRT_PATH_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.TOP)
                .with(Properties.PERSISTENT, persistent));
        try (var probe = new ReplacementProbe(world, pos, () -> {
            expectHalves(ctx, be(ctx, remote), ModBlocks.DIRT_PATH_SLAB, Blocks.OAK_SLAB);
            ctx.assertTrue(be(ctx, remote).getPositiveSlabState().get(Properties.PERSISTENT) == persistent, "設置通知時の固有状態");
        })) {
            placeItemOn(ctx, Blocks.OAK_SLAB, remote, Direction.DOWN, new Vec3d(0.5, 0, 0.5));
            ctx.assertTrue(probe.dirty == 2 && probe.listeners == 1 && probe.neighbors == 1,
                    "設置時の dirty・同期・隣通知 " + List.of(probe.dirty, probe.listeners, probe.neighbors));
        }
        var original = be(ctx, remote);
        var target = ComponentLookup.get(world, pos, ComponentLocation.NEGATIVE).orElseThrow();
        ComponentMutations.replaceComponent(world, target, Blocks.GLOWSTONE, MutationCause.natural());
        var expected = original.getPositiveSlabState();
        ctx.assertTrue(expected.get(Properties.PERSISTENT) == persistent && expected.get(Properties.SLAB_TYPE) == SlabType.TOP, "設置時の固有状態");
        var saved = save(ctx, remote);
        ctx.assertTrue(saved.getCompound("slabee_components").getCompound("positive").getCompound("Properties").getKeys()
                .equals(java.util.Set.of("persistent")), "保存する property " + saved);
        var unload = new ReplacementProbe(world, pos, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(unload.chunkUnloads > 0 && !world.getChunkManager().isChunkLoaded(chunk.x, chunk.z), "1回目のアンロード待ち");
            unload.close();
        }).createAndAddReported(() -> {
            ctx.assertTrue(be(ctx, remote) != original, "元の BE が残っている");
        }).createAndAdd(() -> {
            var restored = ComponentLookup.resolve(world, pos);
            ctx.assertTrue(restored.isPresent(), "読込後の照合待ち");
            expectHalves(ctx, be(ctx, remote), ModBlocks.DIRT_PATH_SLAB, ModBlocks.GLOWSTONE_SLAB);
            ctx.assertTrue(be(ctx, remote).getPositiveSlabState() == expected && world.getBlockState(pos).getLuminance() == 15, "読込後の固有状態・光");
            checkNetwork(ctx, remote);
            var result = ComponentMutations.removeComponent(world, restored.get().get(ComponentLocation.NEGATIVE).orElseThrow(), MutationCause.natural());
            ctx.assertTrue(result.finalState() == expected, "単体化で固有状態を失った");
        }).createAndAdd(() -> {
            ctx.assertFalse(world.getChunkManager().isChunkLoaded(chunk.x, chunk.z), "2回目のアンロード待ち");
        }).createAndAddReported(() -> {
            expectState(ctx, remote, expected);
            ctx.assertTrue(world.getBlockEntity(pos) == null, "単体の BE が残った");
            ctx.setBlockState(remote, Blocks.AIR);
        }).completeIfSuccessful();
    }
}
