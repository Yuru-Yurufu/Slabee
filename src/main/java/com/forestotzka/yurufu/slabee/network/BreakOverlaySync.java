package com.forestotzka.yurufu.slabee.network;

import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import net.minecraft.block.BlockState;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class BreakOverlaySync {
    private static final Map<ServerPlayerEntity, BreakOverlaySync> ACTIVE = new HashMap<>();

    private final ComponentContainer cell;
    private final BreakOverlayTarget target;
    private Set<ServerPlayerEntity> viewers = new HashSet<>();
    private BreakOverlay.Side lastSide;

    private BreakOverlaySync(ComponentContainer cell, BreakOverlayTarget target) {
        this.cell = cell;
        this.target = target;
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(BreakOverlay.ID, BreakOverlay.CODEC);
        PayloadTypeRegistry.playS2C().register(BreakOverlay.Ready.ID, PacketCodec.unit(BreakOverlay.Ready.INSTANCE));
        PayloadTypeRegistry.playS2C().register(BreakOverlay.VanillaPairs.ID, PacketCodec.unit(BreakOverlay.VanillaPairs.INSTANCE));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ready(handler.player));
        S2CPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            // 設定フェーズで登録済みの場合は、プレイ接続の初期化が済んだ JOIN で送る。
            if ((channels.contains(BreakOverlay.Ready.ID.id()) || channels.contains(BreakOverlay.VanillaPairs.ID.id()))
                    && server.getPlayerManager().getPlayer(handler.player.getUuid()) == handler.player) ready(handler.player);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof ServerPlayerEntity player) {
                end(player);
                ACTIVE.values().forEach(session -> session.viewers.remove(player));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
    }

    private static void ready(ServerPlayerEntity player) {
        if (player.networkHandler == null) return;
        if (ServerPlayNetworking.canSend(player, BreakOverlay.VanillaPairs.ID)) {
            ServerPlayNetworking.send(player, BreakOverlay.VanillaPairs.INSTANCE);
        } else if (ServerPlayNetworking.canSend(player, BreakOverlay.Ready.ID)) {
            ServerPlayNetworking.send(player, BreakOverlay.Ready.INSTANCE);
        }
    }

    public static void start(ServerPlayerEntity miner, BlockPos pos, BlockState state) {
        end(miner);
        ServerWorld world = miner.getServerWorld();
        if (!VanillaDoubleSlabs.hasHalves(state) || !world.isChunkLoaded(pos)
                || miner.networkHandler == null || !ServerPlayNetworking.canSend(miner, BreakOverlay.ID)) return;
        var target = BreakOverlayTarget.capture(world, pos, state);
        if (target != null) ComponentLookup.resolveHalves(world, pos, target.outer()).ifPresent(cell ->
                ACTIVE.put(miner, new BreakOverlaySync(cell, target)));
    }

    public static void update(ServerPlayerEntity miner, @Nullable BlockPos pos, int stage) {
        BreakOverlaySync session = ACTIVE.get(miner);
        if (session == null) return;
        ServerWorld world = miner.getServerWorld();
        if (!session.cell.pos().equals(pos) || world != session.target.world() || !world.isChunkLoaded(pos)) {
            end(miner);
            return;
        }

        if (!session.target.valid()) {
            // 同じ場所を掘り続けていれば、新しいダブルの側を次の更新で伝える。
            if (session.target.entity() == null) end(miner);
            else start(miner, pos, world.getBlockState(pos));
            return;
        }
        if (stage < 0 || stage > 9) {
            session.clearViewers(miner);
            return;
        }
        BreakOverlay.Side side = BreakOverlay.Side.of(miner, session.cell);
        // バニラのヒビと同じ32マス以内。途中から見える人にも現在の段階を届ける。
        Set<ServerPlayerEntity> nearby = new HashSet<>();
        for (ServerPlayerEntity viewer : PlayerLookup.tracking(world, pos)) {
            if (viewer == miner || viewer.squaredDistanceTo(pos.getX(), pos.getY(), pos.getZ()) >= 1024
                    || !ServerPlayNetworking.canSend(viewer, BreakOverlay.ID)) continue;
            nearby.add(viewer);
            if (side != session.lastSide || !session.viewers.contains(viewer)) {
                ServerPlayNetworking.send(viewer, new BreakOverlay(miner.getId(), pos, side, stage));
            }
        }
        session.viewers.removeAll(nearby);
        session.clearViewers(miner);
        session.viewers = nearby;
        session.lastSide = side;
    }

    public static void end(ServerPlayerEntity miner) {
        BreakOverlaySync old = ACTIVE.remove(miner);
        if (old != null) old.clearViewers(miner);
    }

    private void clearViewers(ServerPlayerEntity miner) {
        for (ServerPlayerEntity viewer : viewers) {
            if (viewer.getWorld() == target.world() && !viewer.isDisconnected() && ServerPlayNetworking.canSend(viewer, BreakOverlay.ID)) {
                ServerPlayNetworking.send(viewer, new BreakOverlay(miner.getId(), cell.pos(), BreakOverlay.Side.END, -1));
            }
        }
        viewers.clear();
    }
}
