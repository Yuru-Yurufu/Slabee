package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.List;
import java.util.UUID;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class ComponentToolGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 2, 1);
    private static final List<Block> COPPER = List.of(Blocks.CUT_COPPER, Blocks.EXPOSED_CUT_COPPER,
            Blocks.WEATHERED_CUT_COPPER, Blocks.OXIDIZED_CUT_COPPER);
    private static final List<Block> WAXED = List.of(Blocks.WAXED_CUT_COPPER, Blocks.WAXED_EXPOSED_CUT_COPPER,
            Blocks.WAXED_WEATHERED_CUT_COPPER, Blocks.WAXED_OXIDIZED_CUT_COPPER);

    private static boolean use(ServerPlayerEntity player, BlockPos pos, Hand hand, Direction side) {
        var hit = new BlockHitResult(Vec3d.ofCenter(pos).offset(side, .5), side, pos, false);
        return player.interactionManager.interactBlock(player, player.getWorld(), player.getStackInHand(hand), hand, hit).isAccepted();
    }

    private static void expectPair(TestContext ctx, BlockPos pos, Direction side, Block material, Block other) {
        var cell = ComponentLookup.resolve(ctx.getWorld(), pos).orElseThrow();
        ctx.assertTrue(cell.isDouble() && cell.axis() == side.getAxis(), "ダブルの軸 " + side);
        for (var ref : cell.components()) {
            ctx.assertTrue(ref.state() == half(ref.side() == side ? material : other, ref.side()), "変更後のハーフ " + ref);
        }
    }

    private static boolean earned(ServerPlayerEntity player, String name) {
        var entry = player.getServerWorld().getServer().getAdvancementLoader().get(Identifier.ofVanilla("husbandry/" + name));
        return player.getAdvancementTracker().getProgress(entry).isDone();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "component_tools")
    public void mixedToolsCommitAndChargeOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), "ToolTester"), false);
        var player = new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        world.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        try {
            player.changeGameMode(GameMode.SURVIVAL);
            var wax = new ItemStack(Items.HONEYCOMB, 3);
            var axe = new ItemStack(Items.IRON_AXE);
            player.setStackInHand(Hand.OFF_HAND, wax);
            player.setStackInHand(Hand.MAIN_HAND, axe);
            pair(world, pos, Direction.UP, half(COPPER.get(1), Direction.UP), half(COPPER.get(3), Direction.DOWN));
            try (var probe = new ReplacementProbe(world, pos, () -> expectPair(ctx, pos, Direction.UP, WAXED.get(1), WAXED.get(3)))) {
                ctx.assertTrue(use(player, pos, Hand.OFF_HAND, Direction.UP), "両方ロウ引き");
                ctx.assertTrue(probe.dirty == 1 && probe.listeners == 1 && probe.neighbors == 1 && probe.writes == 1
                        && !world.getBlockState(pos).hasRandomTicks(), "ロウ引きで酸化の tick 対象から外して一括同期");
                ctx.assertTrue(wax.getCount() == 2 && probe.waxEvents == 1 && probe.toolCriteria == 1 && earned(player, "wax_on"), "消費・演出・進捗が各1回");
            }
            pair(world, pos, Direction.EAST, half(COPPER.get(3), Direction.EAST), half(WAXED.get(2), Direction.WEST));
            try (var probe = new ReplacementProbe(world, pos, () -> expectPair(ctx, pos, Direction.EAST, COPPER.get(2), COPPER.get(2)))) {
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.EAST), "酸化戻しとロウ取り");
                ctx.assertTrue(axe.getDamage() == 1 && probe.axeSounds == 1 && probe.scrapeEvents == 1 && probe.unwaxEvents == 0,
                        "当てた側の演出1回、耐久1");
                ctx.assertTrue(probe.toolCriteria == 1 && earned(player, "wax_off") && probe.dirty == 1 && probe.listeners == 1 && probe.neighbors == 1,
                        "反対側でのロウ取りも同じ操作の進捗");
            }
            pair(world, pos, Direction.NORTH, half(Blocks.CRIMSON_HYPHAE, Direction.NORTH), half(COPPER.get(1), Direction.SOUTH));
            ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.NORTH) && axe.getDamage() == 2, "剥皮と酸化戻し");
            expectPair(ctx, pos, Direction.NORTH, Blocks.STRIPPED_CRIMSON_HYPHAE, COPPER.getFirst());
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                ctx.assertFalse(use(player, pos, Hand.MAIN_HAND, Direction.SOUTH), "これ以上変化しない");
                ctx.assertTrue(axe.getDamage() == 2 && probe.toolCriteria == 0 && probe.axeSounds == 0 && probe.dirty == 0, "不成立は無消費・無通知");
            }
            var single = half(COPPER.get(1), Direction.WEST).with(Properties.WATERLOGGED, true);
            world.setBlockState(pos, single);
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                probe.rejectWrite = true;
                ctx.assertFalse(use(player, pos, Hand.OFF_HAND, Direction.WEST), "書き込み失敗");
                ctx.assertTrue(world.getBlockState(pos) == single && wax.getCount() == 2 && probe.waxEvents == 0
                        && probe.toolCriteria == 0 && probe.listeners == 0, "失敗時は無消費・無通知");
            }
        } finally {
            connection.disconnect(Text.literal("テスト終了"));
            connection.handleDisconnection();
            channel.finishAndReleaseAll();
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "component_tools")
    public void sneakTargetsBreakingSideThroughShield(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockCreativeServerPlayerInWorld();
        var axe = new ItemStack(Items.STONE_AXE);
        player.setStackInHand(Hand.MAIN_HAND, axe);
        player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.SHIELD));
        for (var side : Direction.values()) {
            pair(world, pos, side, half(Blocks.OAK_LOG, side), half(WAXED.get(2), side.getOpposite()));
            player.setSneaking(false);
            ctx.assertFalse(use(player, pos, Hand.MAIN_HAND, side), "盾で斧を止める");
            player.setSneaking(true);
            var target = Vec3d.ofCenter(POS);
            HalfBreakGameTests.aim(ctx, player, target.offset(side, 2), target);
            ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side.getOpposite()), "採掘と同じ視線で剥皮");
            expectPair(ctx, pos, side, Blocks.STRIPPED_OAK_LOG, WAXED.get(2));
            ctx.assertFalse(use(player, pos, Hand.MAIN_HAND, side.getOpposite()), "処理済みなら相方に移らない");
            ctx.assertFalse(earned(player, "wax_off"), "未操作の相方で進捗が出た");
        }
        // 北面の中央ちょうどは下側。Packet の面が反対でも、採掘と同じ判定を使う。
        pair(world, pos, Direction.UP, half(COPPER.get(1), Direction.UP), half(COPPER.get(3), Direction.DOWN));
        var wax = new ItemStack(Items.HONEYCOMB);
        player.setStackInHand(Hand.MAIN_HAND, wax);
        var center = Vec3d.ofCenter(POS);
        HalfBreakGameTests.aim(ctx, player, center.offset(Direction.NORTH, 2), center);
        ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.UP), "スニークでロウ引き");
        expectPair(ctx, pos, Direction.DOWN, WAXED.get(3), COPPER.get(1));
        ctx.assertTrue(wax.getCount() == 1 && axe.getDamage() == 0, "クリエイティブは無消費");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "component_tools")
    public void allCopperStagesAndSlots(TestContext ctx) {
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockCreativeServerPlayerInWorld();
        for (var side : Direction.values()) {
            for (int i = 0; i < COPPER.size(); i++) {
                pair(ctx.getWorld(), pos, side, half(COPPER.get(i), side), half(Blocks.STONE, side.getOpposite()));
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.HONEYCOMB));
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side.getOpposite()), "石側からロウ引き");
                expectPair(ctx, pos, side, WAXED.get(i), Blocks.STONE);
                ctx.assertFalse(use(player, pos, Hand.MAIN_HAND, side), "ロウの重複");
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side), "ロウだけを外す");
                expectPair(ctx, pos, side, COPPER.get(i), Blocks.STONE);
                ctx.assertTrue(ctx.getBlockState(POS).hasRandomTicks() == (i < 3), "ロウ取り後の酸化可否");
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side) == (i > 0), "酸化を1段階戻す");
                expectPair(ctx, pos, side, COPPER.get(Math.max(0, i - 1)), Blocks.STONE);
                var water = half(COPPER.get(i), side).with(Properties.WATERLOGGED, true);
                ctx.getWorld().setBlockState(pos, water);
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.HONEYCOMB));
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side), "単体へロウ引き");
                expectState(ctx, POS, half(WAXED.get(i), side).with(Properties.WATERLOGGED, true));
                player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
                ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, side), "単体からロウ取り");
                expectState(ctx, POS, water);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "component_tools")
    public void allStrippedFamiliesAndVanillaLog(TestContext ctx) {
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockCreativeServerPlayerInWorld();
        player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.IRON_AXE));
        for (String name : List.of("oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "dark_oak_log", "mangrove_log", "cherry_log",
                "oak_wood", "spruce_wood", "birch_wood", "jungle_wood", "acacia_wood", "dark_oak_wood", "mangrove_wood", "cherry_wood",
                "crimson_stem", "warped_stem", "crimson_hyphae", "warped_hyphae", "bamboo_block")) {
            var source = Registries.BLOCK.get(Identifier.ofVanilla(name));
            var stripped = Registries.BLOCK.get(Identifier.ofVanilla("stripped_" + name));
            for (var side : Direction.values()) {
                ctx.getWorld().setBlockState(pos, half(source, side));
                ctx.assertTrue(use(player, pos, Hand.OFF_HAND, side), "左手の斧で " + name);
                expectState(ctx, POS, half(stripped, side));
                ctx.assertFalse(ctx.getBlockState(POS).contains(Properties.AXIS), "木目の向きは固定");
                ctx.assertFalse(use(player, pos, Hand.OFF_HAND, side), "二重の剥皮");
            }
        }
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.STONE_AXE));
        player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.SHIELD));
        ctx.setBlockState(POS, Blocks.OAK_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
        ctx.assertFalse(use(player, pos, Hand.MAIN_HAND, Direction.UP), "通常原木と盾");
        player.setSneaking(true);
        ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.UP), "通常原木の剥皮");
        expectState(ctx, POS, Blocks.STRIPPED_OAK_LOG.getDefaultState().with(Properties.AXIS, Direction.Axis.X));
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "component_tools")
    public void waxedCopperLootAndForeignPartner(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var player = ctx.createMockCreativeServerPlayerInWorld();
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.HONEYCOMB));
        var foreign = ForeignSlabs.HORIZONTAL.getDefaultState().with(Properties.SLAB_TYPE, SlabType.BOTTOM);
        pair(world, pos, Direction.UP, half(COPPER.get(3), Direction.UP), foreign);
        ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.DOWN), "対応表にない相方側からロウ引き");
        var ref = ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow();
        var result = ComponentMutations.removeComponent(world, ref, MutationCause.survivalBreak(player, new ItemStack(Items.IRON_PICKAXE)));
        ctx.assertTrue(world.getBlockState(pos) == foreign && result.changed(), "元の相方が単体で残る");
        var drops = world.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(.5), e -> true);
        ctx.assertTrue(drops.size() == 1 && drops.getFirst().getStack().isOf(Items.WAXED_OXIDIZED_CUT_COPPER_SLAB)
                && drops.getFirst().getStack().getCount() == 1, "ロウを引いた銅ハーフが1枚ドロップ");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = CHUNK_RELOAD_TICKS, batchId = "component_tools")
    public void strippedDropAfterReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.south(1664)));
        var pos = chunk.getBlockPos(8, 150, 8);
        var player = ctx.createMockCreativeServerPlayerInWorld();
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        pair(world, pos, Direction.SOUTH, half(Blocks.BAMBOO_BLOCK, Direction.SOUTH), half(Blocks.STONE, Direction.NORTH));
        ctx.assertTrue(use(player, pos, Hand.MAIN_HAND, Direction.SOUTH), "竹の剥皮");
        var probe = new ReplacementProbe(world, pos, () -> {});
        var original = world.getBlockEntity(pos);
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos), "アンロード待ち")
        ).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true)).createAndAdd(() ->
                ctx.assertTrue(world.getChunkManager().isTickingFutureReady(chunk.toLong())
                        && ComponentLookup.resolve(world, pos).isPresent(), "再読込と初期化を待つ")
        ).createAndAddReported(() -> {
            try (probe) {
                expectPair(ctx, pos, Direction.SOUTH, Blocks.STRIPPED_BAMBOO_BLOCK, Blocks.STONE);
                ctx.assertTrue(world.getBlockEntity(pos) != original, "新しい BE から読む");
                var ref = ComponentLookup.get(world, pos, ComponentLocation.POSITIVE).orElseThrow();
                var removal = ComponentMutations.removeComponent(world, ref, MutationCause.survivalBreak(player, player.getMainHandStack()));
                ctx.assertTrue(removal.drops().size() == 1 && removal.drops().getFirst().isOf(ref.block().asItem())
                        && removal.drops().getFirst().getCount() == 1, "剥皮後のハーフが1枚ドロップ");
                ctx.assertTrue(world.getBlockState(pos) == half(Blocks.STONE, Direction.NORTH), "相方の向き");
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }
}
