package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.network.BreakOverlay.Side;
import com.forestotzka.yurufu.slabee.network.BreakOverlay;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.impl.networking.ChannelInfoHolder;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.PistonBlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.player.BlockBreakingInfo;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkPhase;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.common.CustomPayloadC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;
import net.minecraft.network.packet.s2c.common.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.play.BlockBreakingProgressS2CPacket;
import net.minecraft.server.network.ChunkFilter;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BreakOverlayGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    /** 接続時のチャンネル登録とバニラの採掘経路を通し、観察者に届くパケットを記録する。 */
    private static final class Peer implements AutoCloseable {
        final ServerPlayerEntity player;
        final List<BreakOverlay> overlays = new ArrayList<>();
        final List<BlockBreakingProgressS2CPacket> progress = new ArrayList<>();
        int ready;
        int vanillaPairs;
        final BlockPos pos;
        final ClientConnection connection;

        Peer(TestContext context, String name, boolean supported) {
            this(context, name, supported, false);
        }

        Peer(TestContext context, String name, boolean supported, boolean nativePairs) {
            ServerWorld world = context.getWorld();
            pos = context.getAbsolutePos(POS);
            ConnectedClientData data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), name), false);
            player = new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
            connection = new ClientConnection(NetworkSide.SERVERBOUND) {
                @Override
                public void send(Packet<?> packet, PacketCallbacks callbacks, boolean flush) {
                    if (packet instanceof CustomPayloadS2CPacket custom && custom.payload() instanceof BreakOverlay overlay) {
                        overlays.add(overlay);
                    }
                    if (packet instanceof CustomPayloadS2CPacket custom && custom.payload() instanceof BreakOverlay.Ready) ready++;
                    if (packet instanceof CustomPayloadS2CPacket custom && custom.payload() instanceof BreakOverlay.VanillaPairs) vanillaPairs++;
                    if (packet instanceof BlockBreakingProgressS2CPacket vanilla) progress.add(vanilla);
                    super.send(packet, callbacks, flush);
                }
            };
            new EmbeddedChannel(connection);
            if (supported) {
                ((ChannelInfoHolder) connection).fabric_getPendingChannelsNames(NetworkPhase.PLAY)
                        .addAll(List.of(BreakOverlay.ID.id(), BreakOverlay.Ready.ID.id()));
            }
            if (nativePairs) ((ChannelInfoHolder) connection).fabric_getPendingChannelsNames(NetworkPhase.PLAY)
                    .add(BreakOverlay.VanillaPairs.ID.id());
            world.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
            player.changeGameMode(GameMode.SURVIVAL);
            aim(context, 0.75);
            player.setOnGround(true);
            player.setChunkFilter(ChunkFilter.cylindrical(new ChunkPos(pos), 2));
        }

        void aim(TestContext context, double y) {
            HalfBreakGameTests.aim(context, player, new Vec3d(1.5, 2, -1.5), Vec3d.of(POS).add(0.5, y, 0));
        }

        void action(Action action) {
            player.interactionManager.processBlockBreakingAction(pos, action, Direction.NORTH, player.getWorld().getTopY(), 1);
        }

        @Override
        public void close() {
            connection.disconnect(Text.literal("テスト終了"));
            connection.handleDisconnection();
        }
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sideChangesWithoutRestartingMining(TestContext context) {
        SlabeeTestUtil.placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.STONE_SLAB);
        try (Peer miner = new Peer(context, "Miner", true);
             Peer viewer = new Peer(context, "Viewer", false);
             Peer legacy = new Peer(context, "Legacy", false)) {
            viewer.player.networkHandler.onCustomPayload(new CustomPayloadC2SPacket(new RegistrationPayload(
                    RegistrationPayload.REGISTER, List.of(BreakOverlay.ID.id(), BreakOverlay.Ready.ID.id()))));
            context.assertTrue(miner.ready == 1 && viewer.ready == 1 && legacy.ready == 0, "設定時・接続後の登録だけに対応を通知");
            miner.player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            miner.player.setSneaking(true);
            miner.action(Action.START_DESTROY_BLOCK);
            for (int i = 0; i < 3; i++) miner.player.interactionManager.update();
            int beforeSwitch = legacy.progress.getLast().getProgress();
            miner.aim(context, 0.25);
            miner.player.interactionManager.update();
            context.assertTrue(beforeSwitch > viewer.overlays.getFirst().stage()
                    && viewer.overlays.getLast().stage() == beforeSwitch, "進んだ段階を保って反対側に切り替える");
            miner.player.setSneaking(false);
            miner.player.interactionManager.update();
            miner.action(Action.ABORT_DESTROY_BLOCK);
            miner.player.interactionManager.update();

            var sides = viewer.overlays.stream().map(BreakOverlay::side).toList();
            context.assertTrue(sides.equals(List.of(Side.POSITIVE, Side.NEGATIVE, Side.WHOLE, Side.END)), "開始・視線・スニーク・中止 " + sides);
            context.assertTrue(viewer.overlays.stream().allMatch(p -> p.pos().equals(miner.pos) && p.miner() == miner.player.getId()), "座標と採掘者");
            context.assertTrue(legacy.overlays.isEmpty() && !legacy.progress.isEmpty(), "旧クライアントにはバニラの進捗だけ");
            legacy.player.setSneaking(true);
            legacy.action(Action.START_DESTROY_BLOCK);
            context.assertTrue(viewer.overlays.size() == 4, "旧クライアントが掘ると全体表示");
            legacy.action(Action.ABORT_DESTROY_BLOCK);
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void simultaneousMinersKeepIndependentStages(TestContext context) {
        SlabeeTestUtil.placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        try (Peer upper = new Peer(context, "Upper", true);
             Peer lower = new Peer(context, "Lower", true);
             Peer viewer = new Peer(context, "Viewer", true)) {
            upper.player.setSneaking(true);
            lower.player.setSneaking(true);
            lower.aim(context, 0.25);
            upper.action(Action.START_DESTROY_BLOCK);
            for (int i = 0; i < 20; i++) upper.player.interactionManager.update();
            lower.action(Action.START_DESTROY_BLOCK);

            context.assertTrue(viewer.overlays.size() == 2, "開始時だけ同期 " + viewer.overlays);
            var upperStart = viewer.overlays.get(0);
            var lowerStart = viewer.overlays.get(1);
            context.assertTrue(upperStart.side() == Side.POSITIVE && lowerStart.side() == Side.NEGATIVE, "二人の照準は独立");
            BlockBreakingInfo a = progress(viewer, upperStart);
            BlockBreakingInfo b = progress(viewer, lowerStart);
            context.assertTrue(a.getStage() > b.getStage(), "上だけ採掘が先に進む " + a.getStage() + "/" + b.getStage());
            var stages = BreakOverlay.Stages.collect(List.of(a, b), info -> info == a ? upperStart.side() : lowerStart.side());
            context.assertTrue(stages.equals(new BreakOverlay.Stages(a.getStage(), b.getStage(), true)), "別々のヒビ " + stages);

            upper.action(Action.ABORT_DESTROY_BLOCK);
            lower.player.interactionManager.update();
            var last = viewer.overlays.getLast();
            context.assertTrue(viewer.overlays.size() == 3 && last.side() == Side.END && last.miner() == a.getActorId(), "片方だけ中止");
            context.setBlockState(POS, Blocks.STONE);
            lower.player.interactionManager.update();
            last = viewer.overlays.getLast();
            context.assertTrue(last.side() == Side.END && last.miner() == b.getActorId(), "置き換わったセルの終了");
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void verticalOverlayFollowsAimOnBothAxes(TestContext context) {
        try (Peer viewer = new Peer(context, "Viewer", true);
             Peer miner = new Peer(context, "Miner", true)) {
            miner.player.setSneaking(true);
            for (var axis : VerticalSlabAxis.values()) {
                ComponentRefGameTests.placeVerticalDouble(context, POS, ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.GLASS_VERTICAL_SLAB, axis);
                Vec3d eye = axis == VerticalSlabAxis.X ? new Vec3d(1.5, 2, -1.5) : new Vec3d(-1.5, 2, 1.5);
                Vec3d positive = axis == VerticalSlabAxis.X ? new Vec3d(0.75, 0.5, 0) : new Vec3d(0, 0.5, 0.75);
                Vec3d negative = axis == VerticalSlabAxis.X ? new Vec3d(0.25, 0.5, 0) : new Vec3d(0, 0.5, 0.25);
                HalfBreakGameTests.aim(context, miner.player, eye, Vec3d.of(POS).add(positive));
                miner.action(Action.START_DESTROY_BLOCK);
                HalfBreakGameTests.aim(context, miner.player, eye, Vec3d.of(POS).add(negative));
                miner.player.interactionManager.update();
                miner.action(Action.STOP_DESTROY_BLOCK);
                var sides = viewer.overlays.stream().map(BreakOverlay::side).toList();
                context.assertTrue(sides.equals(List.of(Side.POSITIVE, Side.NEGATIVE, Side.END)), axis + " の破壊側 " + sides);
                context.expectBlock(ModBlocks.DIRT_PATH_VERTICAL_SLAB, POS);
                viewer.overlays.clear();
            }
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void trackingAndDisconnectClearOnlyThatSession(TestContext context) {
        SlabeeTestUtil.placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        try (Peer viewer = new Peer(context, "Viewer", true)) {
            try (Peer miner = new Peer(context, "Miner", true)) {
                miner.player.setSneaking(true);
                miner.action(Action.START_DESTROY_BLOCK);
                viewer.player.setChunkFilter(ChunkFilter.IGNORE_ALL);
                miner.player.interactionManager.update();
                viewer.player.setChunkFilter(ChunkFilter.cylindrical(new ChunkPos(miner.pos), 2));
                miner.player.interactionManager.update();
            }
            var sides = viewer.overlays.stream().map(BreakOverlay::side).toList();
            context.assertTrue(sides.equals(List.of(Side.POSITIVE, Side.END, Side.POSITIVE, Side.END)), "監視解除・再開・切断 " + sides);
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dimensionChangeEndsMiningAtOldPosition(TestContext context) {
        SlabeeTestUtil.placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        try (Peer viewer = new Peer(context, "Viewer", true);
             Peer miner = new Peer(context, "Miner", true)) {
            miner.player.setSneaking(true);
            miner.action(Action.START_DESTROY_BLOCK);
            ServerWorld nether = context.getWorld().getServer().getWorld(World.NETHER);
            miner.player.teleport(nether, 0.5, 70, 0.5, 0, 0);
            var sides = viewer.overlays.stream().map(BreakOverlay::side).toList();
            context.assertTrue(sides.equals(List.of(Side.POSITIVE, Side.END)), "移動元のヒビを消す " + sides);
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void movingPairEndsRemoteCracksAndRejectsLateStop(TestContext context) {
        var state = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        try (Peer miner = new Peer(context, "Miner", true, true); Peer viewer = new Peer(context, "Viewer", true, true)) {
            context.assertTrue(miner.vanillaPairs == 1 && viewer.vanillaPairs == 1, "接続時に新形式の対応を通知");
            for (boolean delayed : List.of(false, true)) {
                context.setBlockState(POS, state);
                miner.player.setSneaking(true);
                miner.action(Action.START_DESTROY_BLOCK);
                if (delayed) miner.action(Action.STOP_DESTROY_BLOCK);
                var moving = Blocks.MOVING_PISTON.getDefaultState();
                context.setBlockState(POS, moving);
                context.getWorld().addBlockEntity(new PistonBlockEntity(miner.pos, moving, state, Direction.EAST, true, false));
                context.assertTrue(!miner.player.interactionManager.tryBreakBlock(miner.pos), "運搬中の二枚は直接壊せない");
                if (!delayed) miner.action(Action.STOP_DESTROY_BLOCK);
                miner.player.interactionManager.update();
                context.setBlockState(POS, Blocks.PISTON_HEAD);
                for (int i = 0; i < 120; i++) miner.player.interactionManager.update();
                context.expectBlock(Blocks.PISTON_HEAD, POS);
                var sides = viewer.overlays.stream().map(BreakOverlay::side).toList();
                context.assertTrue(sides.equals(List.of(Side.POSITIVE, Side.END)), "移動時のヒビ " + sides);
                viewer.overlays.clear();
            }
            var moving = Blocks.MOVING_PISTON.getDefaultState();
            context.setBlockState(POS, moving);
            context.getWorld().addBlockEntity(new PistonBlockEntity(miner.pos, moving, state, Direction.EAST, true, false));
            miner.action(Action.START_DESTROY_BLOCK);
            context.setBlockState(POS, state);
            miner.player.interactionManager.update();
            miner.action(Action.STOP_DESTROY_BLOCK);
            SlabeeTestUtil.expectState(context, POS, state);
        }
        context.complete();
    }

    // Holding the button keeps mining the same position without sending START again.
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blockReplacingMovedPairCanBeMined(TestContext context) {
        var pair = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        for (boolean released : new boolean[]{false, true}) {
            try (Peer miner = new Peer(context, "Miner", true)) {
                context.setBlockState(POS, pair);
                miner.action(Action.START_DESTROY_BLOCK);
                for (int i = 0; i < 120; i++) miner.player.interactionManager.update();
                context.setBlockState(POS, Blocks.PISTON_HEAD);
                miner.action(released ? Action.ABORT_DESTROY_BLOCK : Action.STOP_DESTROY_BLOCK);
                context.expectBlock(Blocks.PISTON_HEAD, POS);
                for (int i = 0; i < 120; i++) miner.player.interactionManager.update();
                context.expectBlock(Blocks.PISTON_HEAD, POS);
                miner.action(Action.STOP_DESTROY_BLOCK);
                context.expectBlock(Blocks.AIR, POS);
            }
        }
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void blocksFedIntoMinedPairPositionCanBeMined(TestContext context) {
        var pair = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        try (Peer miner = new Peer(context, "Miner", true)) {
            context.setBlockState(POS, pair);
            miner.action(Action.START_DESTROY_BLOCK);
            for (var next : List.of(pair, Blocks.STONE.getDefaultState(), pair)) {
                context.setBlockState(POS, next);
                for (int i = 0; i < 250; i++) miner.player.interactionManager.update();
                miner.action(Action.STOP_DESTROY_BLOCK);
                context.expectBlock(Blocks.AIR, POS);
            }
        }
        context.complete();
    }

    private static BlockBreakingInfo progress(Peer viewer, BreakOverlay start) {
        var info = new BlockBreakingInfo(start.miner(), start.pos());
        info.setStage(start.stage());
        for (var packet : viewer.progress) {
            if (packet.getEntityId() == start.miner() && packet.getPos().equals(start.pos())) info.setStage(packet.getProgress());
        }
        return info;
    }
}
