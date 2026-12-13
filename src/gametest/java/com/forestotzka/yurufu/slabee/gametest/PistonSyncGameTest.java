package com.forestotzka.yurufu.slabee.gametest;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.PistonBlock;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.s2c.play.*;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class PistonSyncGameTest implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "piston_packets", tickLimit = 400)
    public void watchingPlayerReceivesPushAndPull(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(new BlockPos(1, 3, 1)));
        var base = chunk.getBlockPos(5, 122, 5);
        var slab = SlabeeTestUtil.half(Blocks.OAK_LOG, Direction.NORTH);
        world.setBlockState(base, Blocks.STICKY_PISTON.getDefaultState().with(PistonBlock.FACING, Direction.EAST));
        world.setBlockState(base.east(), slab);
        var connection = new ClientConnection(NetworkSide.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        var watcher = SlabeeTestUtil.connectPlayer(ctx, connection, "PistonWatcher");
        watcher.networkHandler.requestTeleport(base.getX(), base.getY() + 4, base.getZ(), 0, 0);
        world.getChunkManager().updatePosition(watcher);

        var events = new ArrayList<Integer>();
        var updates = new HashMap<BlockPos, BlockState>();
        // 初回のチャンク配信が終わってから電源を入れ、参加者宛ての差分だけを観測する。
        class Watch {
            boolean receivedChunk;
            void read() {
                channel.runPendingTasks();
                channel.flushOutbound();
                Object packet;
                while ((packet = channel.readOutbound()) != null) {
                    if (packet instanceof ChunkDataS2CPacket full && full.getChunkX() == chunk.x && full.getChunkZ() == chunk.z)
                        receivedChunk = true;
                    if (packet instanceof ChunkSentS2CPacket) watcher.networkHandler.chunkDataSender.onAcknowledgeChunks(8);
                    if (packet instanceof BlockEventS2CPacket event && event.getPos().equals(base)) events.add(event.getType());
                    if (packet instanceof BlockUpdateS2CPacket block) updates.put(block.getPos(), block.getState());
                    if (packet instanceof ChunkDeltaUpdateS2CPacket delta)
                        delta.visitUpdates((pos, state) -> updates.put(pos.toImmutable(), state));
                }
            }
        }
        var watch = new Watch();
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            watcher.networkHandler.chunkDataSender.sendChunkBatches(watcher);
            watch.read();
            ctx.assertTrue(watch.receivedChunk, "観測者の初回チャンク待ち");
        }).createAndAddReported(() -> {
            updates.clear();
            world.setBlockState(base.west(), Blocks.REDSTONE_BLOCK.getDefaultState());
        }).createAndAdd(() -> {
            watch.read();
            ctx.assertTrue(events.equals(List.of(0)) && updates.get(base.east(2)) == slab, "伸長イベントと押し先の確定状態");
        }).createAndAddReported(() -> {
            updates.clear();
            world.removeBlock(base.west(), false);
        }).createAndAdd(() -> {
            watch.read();
            ctx.assertTrue(events.equals(List.of(0, 1)) && updates.get(base.east()) == slab && updates.get(base.east(2)) == Blocks.AIR.getDefaultState(),
                    "引き戻しイベントと引き先の確定状態");
        }).createAndAddReported(() -> {
            connection.disconnect(Text.literal("test complete"));
            connection.handleDisconnection();
            channel.finishAndReleaseAll();
        }).completeIfSuccessful();
    }
}
