package com.forestotzka.yurufu.slabee.handler;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import com.forestotzka.yurufu.slabee.network.BreakOverlayTarget;
import net.minecraft.block.BlockState;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.mixin.ClientPlayerInteractionManagerAccessor;
import com.forestotzka.yurufu.slabee.mixin.WorldRendererAccessor;
import com.forestotzka.yurufu.slabee.network.BreakOverlay;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.player.BlockBreakingInfo;
import net.minecraft.util.math.ChunkPos;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

public final class ClientBreakOverlays {
    private record Target(BreakOverlay packet, BreakOverlayTarget snapshot) {}

    private static final Map<Integer, Target> REMOTE = new HashMap<>();
    private static ClientPlayNetworkHandler enabledConnection;

    private static ClientPlayNetworkHandler vanillaPairsConnection;

    public static boolean supportsVanillaPairs() {
        return vanillaPairsConnection != null;
    }

    public static boolean canSplit(BlockState state) {
        return SlabeeUtils.isDoubleSlab(state) || (supportsVanillaPairs() && VanillaDoubleSlabs.contains(state));
    }

    private ClientBreakOverlays() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(BreakOverlay.Ready.ID, (packet, context) -> enabledConnection = context.client().getNetworkHandler());
        ClientPlayNetworking.registerGlobalReceiver(BreakOverlay.VanillaPairs.ID, (packet, context) -> {
            vanillaPairsConnection = context.client().getNetworkHandler();
            enabledConnection = vanillaPairsConnection;
        });
        ClientPlayNetworking.registerGlobalReceiver(BreakOverlay.ID, (packet, context) -> receive(context.client(), packet));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            if (vanillaPairsConnection == handler) vanillaPairsConnection = null;
            if (enabledConnection == handler) {
                enabledConnection = null;
                clear(client, target -> true);
            }
        }));
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, world) -> clear(client, target -> true));
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> clear(MinecraftClient.getInstance(), target ->
                ChunkPos.toLong(target.packet.pos()) == chunk.getPos().toLong()));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            Target target = REMOTE.remove(entity.getId());
            if (target != null) clearProgress(MinecraftClient.getInstance(), target);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> clear(client, target -> !target.snapshot.valid()));
    }

    private static void clear(MinecraftClient client, Predicate<Target> remove) {
        REMOTE.values().removeIf(target -> {
            if (!remove.test(target)) return false;
            clearProgress(client, target);
            return true;
        });
    }

    private static void clearProgress(MinecraftClient client, Target target) {
        int miner = target.packet.miner();
        var info = ((WorldRendererAccessor) client.worldRenderer).slabee$getBlockBreakingInfos().get(miner);
        if (info != null && info.getPos().equals(target.packet.pos())) {
            client.worldRenderer.setBlockBreakingInfo(miner, info.getPos(), -1);
        }
    }

    private static void receive(MinecraftClient client, BreakOverlay packet) {
        if (client.world == null) return;
        if (packet.side() == BreakOverlay.Side.END) {
            Target old = REMOTE.get(packet.miner());
            if (old != null && old.packet.pos().equals(packet.pos())) {
                REMOTE.remove(packet.miner());
                clearProgress(client, old);
            }
            return;
        }
        REMOTE.remove(packet.miner());
        if (packet.stage() < 0 || packet.stage() > 9 || !client.world.isChunkLoaded(packet.pos())) return;
        var snapshot = BreakOverlayTarget.capture(client.world, packet.pos(), client.world.getBlockState(packet.pos()));
        if (snapshot == null) return;
        client.worldRenderer.setBlockBreakingInfo(packet.miner(), packet.pos(), packet.stage());
        REMOTE.put(packet.miner(), new Target(packet, snapshot));
    }

    public static BreakOverlay.Side side(MinecraftClient client, BlockBreakingInfo info, ComponentContainer cell) {
        if (client.player != null && info.getActorId() == client.player.getId()) {
            if (enabledConnection != null && enabledConnection == client.getNetworkHandler()
                    && client.interactionManager != null && client.interactionManager.isBreakingBlock()
                    && info.getPos().equals(((ClientPlayerInteractionManagerAccessor) client.interactionManager).getCurrentBreakingPos())) {
                return BreakOverlay.Side.of(client.player, cell);
            }
            return BreakOverlay.Side.WHOLE;
        }
        Target target = REMOTE.get(info.getActorId());
        return target != null && target.packet.pos().equals(info.getPos()) && target.snapshot.valid()
                ? target.packet.side() : BreakOverlay.Side.WHOLE;
    }
}
