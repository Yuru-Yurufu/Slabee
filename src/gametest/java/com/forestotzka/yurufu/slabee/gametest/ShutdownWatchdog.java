package com.forestotzka.yurufu.slabee.gametest;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkTicketManager;
import net.minecraft.server.world.ServerChunkLoadingManager;
import net.minecraft.util.math.ChunkPos;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * テスト後にサーバーが閉じないとき、終了を待たせているチャンクとスタックを出して失敗させる。
 * バニラは全チャンクのアンロードを無期限に待つので、そのままでは CI が止まったままになる。
 */
public class ShutdownWatchdog implements ModInitializer {
    private static final int LIMIT_SECONDS = 60;

    @Override
    public void onInitialize() {
        var stopped = new CountDownLatch(1);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> stopped.countDown());
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Thread thread = new Thread(() -> watch(server, stopped), "Shutdown watchdog");
            thread.setDaemon(true);
            thread.start();
        });
    }

    private static void watch(MinecraftServer server, CountDownLatch stopped) {
        try {
            if (stopped.await(LIMIT_SECONDS, TimeUnit.SECONDS)) return;
        } catch (InterruptedException e) {
            return;
        }
        try {
            System.err.println("[watchdog] server did not stop within " + LIMIT_SECONDS + " s");
            for (int i = 0; i < 3; i++) {
                for (var element : server.getThread().getStackTrace()) System.err.println("    at " + element);
                System.err.println();
                Thread.sleep(200);
            }
            for (var world : server.getWorlds()) {
                var manager = world.getChunkManager().chunkLoadingManager;
                System.err.println("[watchdog] " + world.getRegistryKey().getValue() + " delay=" + manager.shouldDelayShutdown()
                        + " light=" + world.getChunkManager().getLightingProvider().hasUpdates()
                        + " tickets=" + ((Map<?, ?>)field(ChunkTicketManager.class, "ticketsByPosition", manager.getTicketManager()))
                        + " unloadTasks=" + ((Collection<?>)field(ServerChunkLoadingManager.class, "unloadTaskQueue", manager)).size()
                        + " unloaded=" + field(ServerChunkLoadingManager.class, "unloadedChunks", manager));
                for (String name : new String[]{"currentChunkHolders", "chunksToUnload"}) {
                    for (Object value : ((Map<?, ?>)field(ServerChunkLoadingManager.class, name, manager)).values()) {
                        describe(name, (ChunkHolder)value);
                    }
                }
            }
        } catch (Throwable e) {
            e.printStackTrace();
        } finally {
            System.err.flush();
            Runtime.getRuntime().halt(1);
        }
    }

    private static void describe(String list, ChunkHolder holder) throws ReflectiveOperationException {
        ChunkPos pos = holder.getPos();
        var refs = net.minecraft.world.chunk.AbstractChunkHolder.class.getDeclaredMethod("getRefCount");
        refs.setAccessible(true);
        System.err.println("[watchdog]   " + list + " " + pos + " level=" + holder.getLevel() + " refs=" + refs.invoke(holder)
                + " status=" + holder.getLatestStatus() + " saving=" + holder.getSavingFuture());
    }

    private static Object field(Class<?> owner, String name, Object target) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
