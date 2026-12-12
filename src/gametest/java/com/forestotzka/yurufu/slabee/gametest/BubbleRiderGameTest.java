package com.forestotzka.yurufu.slabee.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.network.packet.c2s.play.TeleportConfirmC2SPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameMode;
import org.slf4j.LoggerFactory;

import java.util.UUID;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class BubbleRiderGameTest implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "bubble_rider", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void correctionsAfterMagmaDismount(TestContext ctx) {
        var world = ctx.getWorld();
        var origin = ctx.getAbsolutePos(new BlockPos(0, 3, 0));
        var chunk = new ChunkPos(origin);
        var root = chunk.getBlockPos(3, origin.getY(), 8);
        boolean added = world.setChunkForced(chunk.x, chunk.z, true);
        ctx.createTimedTaskRunner().createAndAdd(() ->
                ctx.assertTrue(world.shouldTickEntity(root), "計測用チャンクの Entity tick 待ち")).createAndAddReported(() -> {
            Rider vanilla = new Rider(ctx, root, false);
            Rider mixed = new Rider(ctx, root.east(8), true);
            ctx.runAtEveryTick(() -> {
                boolean finished = false;
                try {
                    vanilla.step(ctx);
                    mixed.step(ctx);
                    if (vanilla.moves != 84 || mixed.moves != 84) return;
                    finished = true;
                    LoggerFactory.getLogger("slabee-gametest").info("84 ticks after dismount: vanilla={}, mixed={}", vanilla.corrections, mixed.corrections);
                    ctx.assertTrue(mixed.corrections <= vanilla.corrections + 1 && mixed.corrections <= 3, "降船後に位置補正が続いた");
                    ctx.assertTrue(vanilla.travel > .5 && mixed.travel > .5, "降船後に水中を移動");
                    ctx.complete();
                } catch (RuntimeException error) {
                    finished = true;
                    throw error;
                } finally {
                    if (finished) {
                        vanilla.close();
                        mixed.close();
                        if (added) world.setChunkForced(chunk.x, chunk.z, false);
                    }
                }
            });
        });
    }

    /** 実際の移動ハンドラに、別の Player が入力なしで予測した位置を送る。 */
    private static final class Rider {
        final ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        final EmbeddedChannel channel = new EmbeddedChannel(connection);
        final ServerPlayerEntity rider;
        final PlayerEntity predicted;
        final BoatEntity boat;
        int moves, corrections, mountedTicks;
        double dismountY, travel;
        boolean dismounted;

        Rider(TestContext ctx, BlockPos root, boolean mixed) {
            var world = ctx.getWorld();
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    var p = root.add(dx, 0, dz);
                    if (mixed) pair(world, p, Direction.WEST, half(Blocks.SOUL_SAND, Direction.WEST), half(Blocks.MAGMA_BLOCK, Direction.EAST));
                    else world.setBlockState(p, Blocks.MAGMA_BLOCK.getDefaultState());
                    for (int i = 1; i <= 8; i++) world.setBlockState(p.up(i), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
                    BubbleColumnBlock.update(world, p.up(), world.getBlockState(p));
                }
            }
            var profile = new GameProfile(UUID.randomUUID(), mixed ? "mixed-rider" : "magma-rider");
            var data = ConnectedClientData.createDefault(profile, false);
            rider = new ServerPlayerEntity(world.getServer(), world, profile, data.syncedOptions());
            world.getServer().getPlayerManager().onPlayerConnect(connection, rider, data);
            rider.changeGameMode(GameMode.SURVIVAL);
            predicted = ctx.createMockPlayer(GameMode.SURVIVAL);
            boat = new BoatEntity(world, root.getX() + .2, root.getY() + 8.85, root.getZ() + .5);
            world.spawnEntity(boat);
            rider.networkHandler.requestTeleport(boat.getX(), boat.getY(), boat.getZ(), 0, 0);
            ctx.assertTrue(receiveCorrections() > 0, "位置補正パケットの受信確認");
            ctx.assertTrue(rider.startRiding(boat, true), "マグマ側に乗船");
        }

        void step(TestContext ctx) {
            if (moves == 84) return;
            // EmbeddedChannel は通常のサーバーの接続リストには入らない。
            rider.networkHandler.tick();
            if (rider.hasVehicle()) {
                receiveCorrections();
                ctx.assertTrue(++mountedTicks < 75, "60 tick 前後で降船 " + rider.getName().getString());
                return;
            }
            if (!dismounted) {
                ctx.assertTrue(mountedTicks >= 58 && boat.getVelocity().y < 0, "水面の引き込みで降船");
                dismounted = true;
                dismountY = rider.getY();
                predicted.setPosition(rider.getPos());
                predicted.setVelocity(rider.getVelocity());
            }
            corrections += receiveCorrections();
            predicted.tick();
            rider.networkHandler.onPlayerMove(new PlayerMoveC2SPacket.PositionAndOnGround(
                    predicted.getX(), predicted.getY(), predicted.getZ(), predicted.isOnGround()));
            corrections += receiveCorrections();
            travel = Math.max(travel, Math.abs(rider.getY() - dismountY));
            moves++;
        }

        int receiveCorrections() {
            channel.runPendingTasks();
            channel.flushOutbound();
            int count = 0;
            Object packet;
            while ((packet = channel.readOutbound()) != null) {
                if (packet instanceof PlayerPositionLookS2CPacket correction) {
                    rider.networkHandler.onTeleportConfirm(new TeleportConfirmC2SPacket(correction.getTeleportId()));
                    predicted.setPosition(rider.getPos());
                    predicted.setVelocity(0, 0, 0);
                    count++;
                }
            }
            return count;
        }

        void close() {
            connection.disconnect(Text.literal("test complete"));
            connection.handleDisconnection();
            channel.finishAndReleaseAll();
            boat.discard();
        }
    }
}
