package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.SculkCatalystBlockEntity;
import net.minecraft.block.entity.SculkSpreadManager;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

public class SculkSafetyGameTests implements FabricGameTest {
    // 内側の6セルは単体、外側は同じ向きのスカルクに石を重ねる。
    private static void placeHalves(TestContext ctx, BlockPos center) {
        var world = ctx.getWorld();
        var player = ctx.createMockPlayer(GameMode.CREATIVE);
        for (var side : Direction.values()) {
            for (int radius : new int[]{2, 4}) {
                var pos = center.offset(side, radius);
                var face = side == Direction.UP ? Direction.DOWN : Direction.UP;
                var support = pos.offset(face.getOpposite());
                world.setBlockState(support, Blocks.STONE.getDefaultState());
                if (side.getAxis().isHorizontal()) player.setYaw(side.asRotation());
                var hit = Vec3d.ofCenter(support).add(Vec3d.of(face.getVector()).multiply(.5))
                        .add(side.getOffsetX() * .25, 0, side.getOffsetZ() * .25);
                var state = half(Blocks.SCULK, side);
                var stack = new ItemStack(state.getBlock());
                player.setStackInHand(Hand.MAIN_HAND, stack);
                stack.useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND, new BlockHitResult(hit, face, support, false)));
                ctx.assertTrue(world.getBlockState(pos) == state, "スカルクを設置 " + side);
                if (radius == 4) {
                    var partner = half(Blocks.STONE, side.getOpposite());
                    player.setStackInHand(Hand.MAIN_HAND, new ItemStack(partner.getBlock()));
                    player.getMainHandStack().useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND,
                            new BlockHitResult(Vec3d.ofCenter(pos), side.getOpposite(), pos, false)));
                }
            }
        }
    }

    private static void checkHalves(TestContext ctx, BlockPos center, boolean mined) {
        var world = ctx.getWorld();
        for (var side : Direction.values()) {
            var single = center.offset(side, 2);
            var pair = center.offset(side, 4);
            var sculk = half(Blocks.SCULK, side);
            var stone = half(Blocks.STONE, side.getOpposite());
            ctx.assertTrue(world.getBlockState(single) == (mined ? Blocks.AIR.getDefaultState() : sculk)
                    && world.getBlockEntity(single) == null, "単体の状態 " + side);
            if (mined) {
                ctx.assertTrue(world.getBlockState(pair) == stone && world.getBlockEntity(pair) == null, "単体化した石 " + side);
            } else {
                boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
                ctx.assertTrue(world.getBlockEntity(pair) instanceof AbstractDoubleSlabBlockEntity be && !be.hasPendingRead()
                        && be.getPositiveSlabState() == (positive ? sculk : stone)
                        && be.getNegativeSlabState() == (positive ? stone : sculk), "スカルクと石の保持 " + side);
                ComponentPersistenceGameTests.checkNetworkAt(ctx, pair);
            }
        }
        ctx.assertTrue(world.getBlockState(center).isOf(Blocks.SCULK_CATALYST)
                && world.getBlockEntity(center) instanceof SculkCatalystBlockEntity, "カタリストの保持");
    }

    private static void mobDies(TestContext ctx, BlockPos center) {
        var world = ctx.getWorld();
        var catalyst = (SculkCatalystBlockEntity)world.getBlockEntity(center);
        var spread = catalyst.getEventListener().getSpreadManager();
        int before = spread.getCursors().stream().mapToInt(SculkSpreadManager.Cursor::getCharge).sum();
        var mob = EntityType.SILVERFISH.create(world);
        mob.setPosition(Vec3d.ofBottomCenter(center.east(2).up()));
        mob.setAiDisabled(true);
        ctx.assertTrue(world.spawnEntity(mob), "モブを生成");
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        int xp = mob.getXpToDrop(world, player);
        mob.damage(world.getDamageSources().playerAttack(player), mob.getMaxHealth() + 1);
        int after = spread.getCursors().stream().mapToInt(SculkSpreadManager.Cursor::getCharge).sum();
        ctx.assertTrue(mob.isDead() && mob.isExperienceDroppingDisabled() && xp > 0 && after - before == xp,
                "カタリストが死亡経験値をちょうど1体分吸収 " + before + "/" + after + "/" + xp);
        noOrbs(ctx, center);
    }

    private static void noOrbs(TestContext ctx, BlockPos center) {
        ctx.assertTrue(ctx.getWorld().getEntitiesByClass(ExperienceOrbEntity.class, new Box(center).expand(8),
                orb -> true).isEmpty(), "吸収済みの経験値がオーブにも出た");
    }

    private static void mineSculk(TestContext ctx, BlockPos center) {
        var world = ctx.getWorld();
        var tool = new ItemStack(Items.DIAMOND_HOE);
        tool.addEnchantment(world.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SILK_TOUCH), 1);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var player = connectPlayer(ctx, connection, "SculkMiner");
        player.changeGameMode(GameMode.SURVIVAL);
        player.setStackInHand(Hand.MAIN_HAND, tool);
        player.setSneaking(true);
        try {
            for (var side : Direction.values()) {
                for (int radius : new int[]{2, 4}) {
                    var pos = center.offset(side, radius);
                    var target = Vec3d.ofCenter(pos);
                    HalfBreakGameTests.aimAt(player, target.add(Vec3d.of(side.getVector()).multiply(2.0)), target);
                    // ダブルは破壊イベント内で単体化し、バニラのセル破壊を取り消す。
                    player.interactionManager.tryBreakBlock(pos);
                }
            }
        } finally {
            connection.disconnect(Text.literal("test complete"));
            connection.handleDisconnection();
            channel.finishAndReleaseAll();
        }
        checkHalves(ctx, center, true);
        checkDrops(ctx, center);
    }

    private static void checkDrops(TestContext ctx, BlockPos center) {
        var drops = ctx.getWorld().getEntitiesByClass(ItemEntity.class, new Box(center).expand(8), item -> true);
        int horizontal = 0;
        int vertical = 0;
        for (var item : drops) {
            var stack = item.getStack();
            if (stack.isOf(ModBlocks.SCULK_SLAB.asItem())) horizontal += stack.getCount();
            else if (stack.isOf(ModBlocks.SCULK_VERTICAL_SLAB.asItem())) vertical += stack.getCount();
            else ctx.assertTrue(false, "余分なドロップ " + stack);
        }
        ctx.assertTrue(horizontal == 4 && vertical == 8, "シルクで掘った枚数 " + horizontal + "/" + vertical);
        noOrbs(ctx, center);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "sculk_safety", tickLimit = CHUNK_RELOAD_TICKS)
    public void catalystDeathsAndMiningAcrossReload(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(new BlockPos(1, 1, 3488)));
        var center = chunk.getBlockPos(8, 135, 8);
        world.setChunkForced(chunk.x, chunk.z, true);
        var probe = new ReplacementProbe(world, center, () -> {});
        var runner = ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(world.isChunkLoaded(chunk.toLong()) && world.shouldTickEntity(center), "カタリストのチャンク待ち"))
                .createAndAddReported(() -> {
                    // 採掘したアイテムもチャンク内で着地・保存させる。
                    for (var pos : BlockPos.iterate(center.add(-7, -7, -7), center.add(7, -7, 7)))
                        world.setBlockState(pos, Blocks.GLASS.getDefaultState());
                    world.setBlockState(center, Blocks.SCULK_CATALYST.getDefaultState());
                    placeHalves(ctx, center);
                    checkHalves(ctx, center, false);
                    mobDies(ctx, center);
                });
        for (int cycle = 1; cycle <= 2; cycle++) {
            boolean mined = cycle == 2;
            int unloads = cycle;
            runner.expectMinDurationAndRun(24, () -> {
                noOrbs(ctx, center);
                checkHalves(ctx, center, mined);
                world.setChunkForced(chunk.x, chunk.z, false);
            }).createAndAdd(() -> ctx.assertTrue(probe.chunkUnloads >= unloads && !world.isChunkLoaded(center)
                    && !world.isChunkLoaded(chunk.toLong()),
                    "スカルクの実アンロード待ち " + unloads)).createAndAddReported(() -> world.setChunkForced(chunk.x, chunk.z, true))
                    .createAndAdd(() -> {
                        ctx.assertTrue(world.isChunkLoaded(chunk.toLong()) && world.shouldTickEntity(center), "再読み込み待ち");
                        checkHalves(ctx, center, mined);
                        if (mined) checkDrops(ctx, center);
                    });
            if (!mined) runner.createAndAddReported(() -> {
                mobDies(ctx, center);
                mineSculk(ctx, center);
            });
        }
        runner.createAndAddReported(() -> {
            probe.close();
            world.setChunkForced(chunk.x, chunk.z, false);
        }).completeIfSuccessful();
    }
}
