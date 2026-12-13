package com.forestotzka.yurufu.slabee.devclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.GlDebugInfo;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.GraphicsMode;
import net.minecraft.client.option.ParticlesMode;
import net.minecraft.entity.Entity;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.DataPackSettings;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * B4 の重さの測定（開発専用。{@code -Dslabee.b4=true} のときだけ動く。./gradlew runB4）。
 * 1回の起動（新しい JVM）で、1つの場面（scenario）を1回分（1試行）測って終了する。
 * 繰り返しと環境の記録は tools/b4_run.sh が行う。手順は docs/perf/b4-procedure.md。
 *
 * 設定（環境変数）：
 * - SLABEE_B4_SCENARIO … idle（置いておくだけ）/ render（描画）/ save（保存と読み直し）/ bubble（泡の柱）/ fire（燃焼）
 * - SLABEE_B4_TRIAL … 試行の番号（1から）。fixture を測る順番を試行ごとにずらす
 * - SLABEE_B4_WARMUP_SEC / SLABEE_B4_SETTLE_SEC / SLABEE_B4_MEASURE_SEC … 慣らし・待ち・測定の秒数
 * - SLABEE_B4_MAX_FPS … フレーム数の上限（idle は 60、render・bubble は 260＝上限なし が既定）
 *
 * 出力：実行フォルダの b4/result.json
 */
public class B4Perf implements ClientModInitializer {
    static final int PROCEDURE_VERSION = 4;
    private static final Logger LOGGER = LoggerFactory.getLogger("SlabeeB4");

    private enum Scenario { IDLE, RENDER, SAVE, BUBBLE, FIRE, RANDOM, BURST, SPONGE, FALLING }

    private enum Phase {
        WAIT_TITLE, WAIT_WORLD, WARMUP, SETTLE, MEASURE,
        SAVE_SETTLE, SAVE_QUIT, SAVE_REOPEN, SAVE_WAIT_LOADED, SAVE_NEXT,
        FINISH, DONE
    }

    private Scenario scenario;
    private B4Bubbles bubbles;
    private B4Fire fire;
    private B4Work work;
    private int trial;
    private int warmupTicks;
    private int settleTicks;
    private int measureTicks;
    private Phase phase = Phase.WAIT_TITLE;
    private int phaseTicks = 0;
    private int totalTicks = 0;
    private int baseY;

    private List<B4Fixtures.Fixture> order;
    private int index = 0;
    private String worldName;

    // 移動して落ち着くまでの判定
    private boolean teleported = false;
    private int stableTicks = 0;
    private int lastCompletedChunks = -1;
    private int lastLoadedChunks = -1;

    // 測定中のクライアント側の値
    private boolean frameRecording = false;
    private long lastFrameNanos = 0;
    private long[] frameNanos = new long[1 << 16];
    private int frames = 0;
    private float yawStart;
    private long serverAllocStart, clientAllocStart, gcCountStart, gcTimeStart, measureStartNanos;

    // 保存の場面
    private Map<BlockPos, String> expected;
    private JsonObject saveResult;
    private long reopenStart;
    private long joinedNanos;

    private final JsonArray results = new JsonArray();
    private final long launchedNanos = System.nanoTime();
    private Path outDir;

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean("slabee.b4")) return;
        scenario = Scenario.valueOf(setting("SLABEE_B4_SCENARIO", "idle").toUpperCase());
        trial = Integer.parseInt(setting("SLABEE_B4_TRIAL", "1"));
        warmupTicks = 20 * Integer.parseInt(setting("SLABEE_B4_WARMUP_SEC", "600"));
        settleTicks = 20 * Integer.parseInt(setting("SLABEE_B4_SETTLE_SEC", "30"));
        measureTicks = 20 * Integer.parseInt(setting("SLABEE_B4_MEASURE_SEC", scenario == Scenario.IDLE || scenario == Scenario.SAVE ? "300" : "180"));
        List<B4Fixtures.Fixture> fixtures = scenario == Scenario.SAVE ? B4Fixtures.SAVE_FIXTURES : B4Fixtures.GRID_FIXTURES;
        if (scenario == Scenario.BUBBLE) {
            bubbles = new B4Bubbles();
            fixtures = B4Bubbles.FIXTURES;
            ServerTickEvents.START_SERVER_TICK.register(server -> bubbles.startTick(server.getOverworld()));
            ServerTickEvents.END_SERVER_TICK.register(server -> bubbles.endTick());
        }
        if (scenario == Scenario.FIRE) {
            fire = new B4Fire();
            fixtures = B4Fire.FIXTURES;
        }
        work = switch (scenario) {
            case RANDOM -> new B4Random();
            case BURST -> new B4Burst();
            case SPONGE -> new B4Sponge();
            case FALLING -> new B4Falling();
            default -> null;
        };
        if (work != null) fixtures = B4Work.FIXTURES;
        order = rotate(fixtures, trial - 1);
        B4Probe.enabled = true;
        LOGGER.info("Slabee B4 measurement: scenario={} trial={} order={}", scenario, trial, order.stream().map(B4Fixtures.Fixture::name).toList());

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        WorldRenderEvents.END.register(context -> onFrame());
        ServerTickEvents.START_SERVER_TICK.register(server -> B4Probe.onServerTickStart());
        if (work != null) {
            ServerTickEvents.START_SERVER_TICK.register(server -> work.startTick(server.getOverworld()));
            ServerTickEvents.END_SERVER_TICK.register(server -> work.endTick(server.getOverworld()));
        }
        ServerTickEvents.END_SERVER_TICK.register(server -> B4Probe.onServerTickEnd());
        if (work != null) ServerTickEvents.END_SERVER_TICK.register(server -> work.closeWindow());
    }

    private static <T> List<T> rotate(List<T> list, int by) {
        List<T> result = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            result.add(list.get(Math.floorMod(i + by, list.size())));
        }
        return result;
    }

    private static String setting(String env, String fallback) {
        String value = System.getenv(env);
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private void setPhase(Phase next) {
        LOGGER.info("B4 phase: {} -> {} (fixture {}/{})", phase, next, index + 1, order.size());
        phase = next;
        phaseTicks = 0;
        teleported = false;
        stableTicks = 0;
    }

    private void tick(MinecraftClient client) {
        totalTicks++;
        phaseTicks++;
        // どこかで止まっても朝まで動き続けないように、試行ごとに上限を設ける
        long limitTicks = (long) warmupTicks + (long) order.size() * (settleTicks + measureTicks + 20 * 60 * 3) + 20 * 60 * 5;
        if (totalTicks > limitTicks && phase != Phase.FINISH && phase != Phase.DONE) {
            LOGGER.error("B4 trial timed out in phase {}", phase);
            JsonObject error = new JsonObject();
            error.addProperty("error", "timeout in " + phase);
            results.add(error);
            setPhase(Phase.FINISH);
        }

        switch (phase) {
            case WAIT_TITLE -> {
                if (client.world == null && client.getOverlay() == null && client.currentScreen != null && phaseTicks > 40) {
                    client.options.onboardAccessibility = false;
                    configureOptions(client.options);
                    outDir = client.runDirectory.toPath().resolve("b4");
                    deleteRecursively(outDir);
                    try {
                        Files.createDirectories(outDir);
                    } catch (IOException e) {
                        LOGGER.error("Could not create {}", outDir, e);
                    }
                    startWorld(client);
                }
            }
            case WAIT_WORLD -> {
                if (inWorld(client) && phaseTicks > 40) {
                    buildFixtures(client.getServer());
                    if (scenario == Scenario.SAVE) {
                        setPhase(Phase.SAVE_SETTLE);
                    } else {
                        setPhase(Phase.WARMUP);
                    }
                }
            }
            case WARMUP -> {
                B4Fixtures.Fixture warm = switch (scenario) {
                    case BUBBLE -> B4Bubbles.MIXED;
                    case FIRE -> B4Fire.HORIZONTAL;
                    case RANDOM, BURST, SPONGE, FALLING -> B4Work.WARMUP;
                    default -> B4Fixtures.WARMUP;
                };
                if (!teleported) {
                    teleport(client, warm);
                    yawStart = yawFor(warm);
                }
                camera(client, phaseTicks);
                if ((bubbles != null && !bubbles.ready) || (fire != null && !fire.ready)) phaseTicks = 0;
                if (work == null ? phaseTicks >= warmupTicks : work.done) setPhase(Phase.SETTLE);
            }
            case SETTLE -> {
                B4Fixtures.Fixture fixture = order.get(index);
                if (!teleported) {
                    teleport(client, fixture);
                    yawStart = yawFor(fixture);
                }
                camera(client, 0);
                if (settled(client) && phaseTicks >= settleTicks && (bubbles == null || bubbles.ready)) {
                    beginMeasure(client);
                    setPhase(Phase.MEASURE);
                    teleported = true;
                } else if (phaseTicks > settleTicks + 20 * 60 * 3) {
                    if (work != null || bubbles != null || fire != null) {
                        JsonObject error = new JsonObject();
                        error.addProperty("error", fixture.name() + (work != null ? " did not settle" : fire == null ? " did not settle with all items ticking" : " did not settle with all fires ticking"));
                        results.add(error);
                        setPhase(Phase.FINISH);
                        return;
                    }
                    LOGGER.warn("Fixture {} did not settle; measuring anyway", fixture.name());
                    beginMeasure(client);
                    setPhase(Phase.MEASURE);
                    teleported = true;
                }
            }
            case MEASURE -> {
                camera(client, phaseTicks);
                if (work == null ? phaseTicks >= measureTicks : work.done) {
                    results.add(endMeasure(client, order.get(index)));
                    index++;
                    setPhase(index >= order.size() ? Phase.FINISH : Phase.SETTLE);
                }
            }
            case SAVE_SETTLE -> stepSaveSettle(client);
            case SAVE_QUIT -> {
                if (phaseTicks == 1) quit(client);
                if (client.world == null && client.getServer() == null && client.currentScreen != null && phaseTicks > 60) {
                    setPhase(Phase.SAVE_REOPEN);
                }
            }
            case SAVE_REOPEN -> {
                if (phaseTicks == 1) {
                    reopenStart = System.nanoTime();
                    joinedNanos = 0;
                    client.createIntegratedServerLoader().start(worldName, () -> LOGGER.error("Reopening {} was cancelled", worldName));
                    setPhase(Phase.SAVE_WAIT_LOADED);
                }
            }
            case SAVE_WAIT_LOADED -> stepSaveLoaded(client);
            case SAVE_NEXT -> {
                if (phaseTicks == 1) quit(client);
                if (client.world == null && client.getServer() == null && client.currentScreen != null && phaseTicks > 60) {
                    index++;
                    if (index >= order.size()) {
                        setPhase(Phase.FINISH);
                    } else {
                        startWorld(client);
                    }
                }
            }
            case FINISH -> {
                if (phaseTicks == 1) writeResults(client);
                if (phaseTicks > 40) {
                    setPhase(Phase.DONE);
                    client.scheduleStop();
                }
            }
            case DONE -> {}
        }
    }

    private static boolean inWorld(MinecraftClient client) {
        return client.world != null && client.player != null && client.getServer() != null && client.currentScreen == null;
    }

    // ---- ワールドと fixture ----

    private void startWorld(MinecraftClient client) {
        worldName = scenario == Scenario.SAVE ? "slabee-b4-save-" + order.get(index).name() : "slabee-b4-" + scenario.name().toLowerCase();
        deleteRecursively(client.runDirectory.toPath().resolve("saves").resolve(worldName));
        GameRules rules = gameRules();
        DataConfiguration data = new DataConfiguration(
                new DataPackSettings(List.of("vanilla", "fabric"), List.of()),
                FeatureFlags.DEFAULT_ENABLED_FEATURES);
        LevelInfo info = new LevelInfo(worldName, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, rules, data);
        GeneratorOptions generator = new GeneratorOptions(SEED, false, false);
        client.createIntegratedServerLoader().createAndStart(worldName, info, generator,
                registries -> registries.get(RegistryKeys.WORLD_PRESET).entryOf(WorldPresets.FLAT).value().createDimensionsRegistryHolder(),
                client.currentScreen);
        setPhase(Phase.WAIT_WORLD);
    }

    static final long SEED = 0L;

    /** 測定のワールドのゲームルール（結果にも記録する） */
    private GameRules gameRules() {
        GameRules rules = new GameRules();
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, null);
        rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
        rules.get(GameRules.DO_FIRE_TICK).set(scenario == Scenario.FIRE, null);
        if (scenario == Scenario.RANDOM) rules.get(GameRules.DO_TILE_DROPS).set(false, null);
        rules.get(GameRules.RANDOM_TICK_SPEED).set(0, null);
        // スポーン地点のチャンクを常に読み込まないようにし、測る fixture のまわりだけを読み込む
        rules.get(GameRules.SPAWN_CHUNK_RADIUS).set(0, null);
        return rules;
    }

    private void buildFixtures(IntegratedServer server) {
        server.submitAndJoin(() -> {
            ServerWorld world = server.getOverworld();
            world.setTimeOfDay(6000);
            world.setWeather(1000000, 0, false, false);
            baseY = world.getTopY(Heightmap.Type.MOTION_BLOCKING, 0, 0);
            List<B4Fixtures.Fixture> toBuild = scenario == Scenario.SAVE ? List.of(order.get(index)) : order;
            if (work != null) work.build(world, B4Work.WARMUP, baseY);
            for (B4Fixtures.Fixture fixture : toBuild) {
                long start = System.nanoTime();
                int placed = work != null ? work.build(world, fixture, baseY) : B4Fixtures.build(world, baseY, fixture, B4Fixtures.originX(fixture), B4Fixtures.ORIGIN_Z);
                LOGGER.info("Built fixture {} ({} blocks) in {} ms", fixture.name(), placed, (System.nanoTime() - start) / 1_000_000);
            }
        });
    }

    private double centerX(B4Fixtures.Fixture f) {
        return B4Fixtures.originX(f) + f.width() / 2.0;
    }

    private double centerZ(B4Fixtures.Fixture f) {
        return B4Fixtures.ORIGIN_Z + f.depth() / 2.0;
    }

    private float yawFor(B4Fixtures.Fixture fixture) {
        return 0f;
    }

    /**
     * 視点。idle は fixture の手前上空から見下ろして固定。
     * render は fixture の中心の上空で、60秒で1周する一定の速さで向きを回す（決まった視点の道筋）。
     */
    private void camera(MinecraftClient client, int ticks) {
        if (client.player == null) return;
        if (scenario == Scenario.RENDER) {
            client.player.setYaw(yawStart + 360f * (ticks % 1200) / 1200f);
            client.player.setPitch(35f);
        } else {
            client.player.setYaw(0f);
            client.player.setPitch(bubbles == null ? 55f : 0f);
        }
    }

    private void teleport(MinecraftClient client, B4Fixtures.Fixture fixture) {
        IntegratedServer server = client.getServer();
        if (server == null) return;
        double x = centerX(fixture);
        double z = scenario == Scenario.RENDER ? centerZ(fixture) : B4Fixtures.ORIGIN_Z - 10;
        double y = baseY + (scenario == Scenario.RENDER ? 20 : 30);
        float pitch = scenario == Scenario.RENDER ? 35f : bubbles == null ? 55f : 0f;
        Runnable move = () -> {
            ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
            player.getAbilities().flying = true;
            player.sendAbilitiesUpdate();
            player.networkHandler.requestTeleport(x, y, z, 0f, pitch);
            if (work != null && phase == Phase.WARMUP) work.start(server.getOverworld(), fixture, baseY, warmupTicks, false);
            if (fire != null) fire.activate(server.getOverworld(), fixture, baseY);
            if (bubbles != null) bubbles.activate(fixture, baseY);
        };
        if (bubbles == null && fire == null && work == null) server.execute(move);
        else server.submitAndJoin(move);
        teleported = true;
        stableTicks = 0;
        lastCompletedChunks = -1;
        lastLoadedChunks = -1;
    }

    /** 描画するチャンクの組み立てと光の計算が終わり、読み込まれたチャンクの数も変わらなくなったら true */
    private boolean settled(MinecraftClient client) {
        if (client.world == null || client.getServer() == null) return false;
        ServerWorld world = client.getServer().getOverworld();
        int completed = client.worldRenderer.getCompletedChunkCount();
        int loaded = world.getChunkManager().getLoadedChunkCount();
        // Burning and restoring wool continuously dirties render sections.
        if (fire != null || work != null) {
            stableTicks = loaded == lastLoadedChunks && fixtureChunksLoaded(client, order.get(index)) && (work != null || fire.ready)
                    ? stableTicks + 1 : 0;
            lastLoadedChunks = loaded;
            return stableTicks >= 40;
        }
        boolean lightQuiet = !client.world.getLightingProvider().hasUpdates() && !world.getLightingProvider().hasUpdates();
        if (lightQuiet && client.worldRenderer.isTerrainRenderComplete() && completed == lastCompletedChunks && loaded == lastLoadedChunks) {
            stableTicks++;
        } else {
            stableTicks = 0;
        }
        lastCompletedChunks = completed;
        lastLoadedChunks = loaded;
        return stableTicks >= 40;
    }

    // ---- 測定 ----

    private void beginMeasure(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        serverAllocStart = server == null ? 0 : allocatedBytes(server.getThread());
        clientAllocStart = allocatedBytes(Thread.currentThread());
        gcCountStart = gcCount();
        gcTimeStart = gcTime();
        frames = 0;
        lastFrameNanos = 0;
        frameRecording = true;
        measureStartNanos = System.nanoTime();
        if (work != null) {
            server.submitAndJoin(() -> work.start(server.getOverworld(), order.get(index), baseY, measureTicks, true));
        } else if (fire != null) {
            server.submitAndJoin(() -> {
                fire.begin(server.getOverworld());
                B4Probe.start();
            });
        } else if (bubbles == null) {
            B4Probe.start();
        } else {
            server.submitAndJoin(() -> {
                B4Probe.start();
                bubbles.begin();
            });
        }
        LOGGER.info("Measuring fixture {}", order.get(index).name());
    }

    private JsonObject endMeasure(MinecraftClient client, B4Fixtures.Fixture fixture) {
        IntegratedServer server = client.getServer();
        JsonObject o = new JsonObject();
        B4Probe.Sample sample;
        if (work != null) {
            sample = work.sample;
            o.add("work", work.results());
        } else if (fire != null) {
            sample = server.submit(() -> {
                B4Probe.Sample stopped = B4Probe.stop();
                o.add("fire", fire.finish(server.getOverworld()));
                return stopped;
            }).join();
        } else if (bubbles != null) {
            sample = server.submit(() -> {
                o.add("bubble", bubbles.finish());
                return B4Probe.stop();
            }).join();
        } else {
            sample = B4Probe.stop();
        }
        frameRecording = false;
        long elapsed = System.nanoTime() - measureStartNanos;
        o.addProperty("fixture", fixture.name());
        o.addProperty("note", fixture.note());
        o.addProperty("components", fixture.count());
        o.addProperty("measuredSeconds", elapsed / 1e9);
        o.addProperty("serverAllocatedBytes", server == null ? 0 : allocatedBytes(server.getThread()) - serverAllocStart);
        o.addProperty("clientAllocatedBytes", allocatedBytes(Thread.currentThread()) - clientAllocStart);
        o.addProperty("gcCount", gcCount() - gcCountStart);
        o.addProperty("gcMillis", gcTime() - gcTimeStart);
        o.addProperty("completedChunks", client.worldRenderer.getCompletedChunkCount());
        if (server != null) {
            Runnable countWorld = () -> {
                ServerWorld world = server.getOverworld();
                o.addProperty("loadedChunks", world.getChunkManager().getLoadedChunkCount());
                int entities = 0;
                for (Entity ignored : world.iterateEntities()) entities++;
                o.addProperty("entities", entities);
            };
            if (bubbles == null && fire == null && work == null) countWorld.run();
            else server.submitAndJoin(countWorld);
        }
        // 生データ（マイクロ秒）。集計は tools/b4_report.py
        o.add("serverTickMicros", micros(sample.tickNanos()));
        o.add("blockEntityTickMicros", micros(sample.blockEntityNanos()));
        int maxTickers = 0;
        for (int t : sample.blockEntityTickers()) maxTickers = Math.max(maxTickers, t);
        o.addProperty("blockEntityTickersMax", maxTickers);
        o.add("frameMicros", micros(java.util.Arrays.copyOf(frameNanos, frames)));
        LOGGER.info("Measured {}: {} ticks, {} frames, {} block entity tickers", fixture.name(), sample.tickNanos().length, frames, maxTickers);
        return o;
    }

    static JsonArray micros(long[] nanos) {
        JsonArray array = new JsonArray(nanos.length);
        for (long n : nanos) array.add(Math.round(n / 1000.0));
        return array;
    }

    private void onFrame() {
        if (!frameRecording) return;
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            if (frames == frameNanos.length) frameNanos = java.util.Arrays.copyOf(frameNanos, frames * 2);
            frameNanos[frames++] = now - lastFrameNanos;
        }
        lastFrameNanos = now;
    }

    private static long allocatedBytes(Thread thread) {
        if (thread == null) return 0;
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean) {
            return bean.getThreadAllocatedBytes(thread.threadId());
        }
        return 0;
    }

    private static long gcCount() {
        long total = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) total += Math.max(0, bean.getCollectionCount());
        return total;
    }

    private static long gcTime() {
        long total = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) total += Math.max(0, bean.getCollectionTime());
        return total;
    }

    // ---- 保存と読み直し ----

    private void stepSaveSettle(MinecraftClient client) {
        B4Fixtures.Fixture fixture = order.get(index);
        if (!teleported) teleport(client, fixture);
        camera(client, 0);
        if (!(settled(client) && phaseTicks >= settleTicks) && phaseTicks < settleTicks + 20 * 60 * 3) return;

        IntegratedServer server = client.getServer();
        saveResult = new JsonObject();
        saveResult.addProperty("fixture", fixture.name());
        saveResult.addProperty("note", fixture.note());
        saveResult.addProperty("components", fixture.count());
        server.submitAndJoin(() -> {
            ServerWorld world = server.getOverworld();
            expected = B4Fixtures.snapshot(world, baseY, fixture, B4Fixtures.originX(fixture), B4Fixtures.ORIGIN_Z);
            long start = System.nanoTime();
            server.saveAll(true, true, true);
            saveResult.addProperty("saveMillis", (System.nanoTime() - start) / 1e6);
        });
        Path worldDir = client.runDirectory.toPath().resolve("saves").resolve(worldName);
        saveResult.addProperty("regionBytes", directoryBytes(worldDir.resolve("region")));
        saveResult.addProperty("worldBytes", directoryBytes(worldDir));
        setPhase(Phase.SAVE_QUIT);
    }

    private void stepSaveLoaded(MinecraftClient client) {
        if (joinedNanos == 0 && inWorld(client)) {
            joinedNanos = System.nanoTime();
            saveResult.addProperty("joinMillis", (joinedNanos - reopenStart) / 1e6);
        }
        if (joinedNanos == 0) {
            if (phaseTicks > 20 * 120) {
                saveResult.addProperty("error", "world did not open");
                results.add(saveResult);
                setPhase(Phase.SAVE_NEXT);
            }
            return;
        }
        B4Fixtures.Fixture fixture = order.get(index);
        boolean chunksLoaded = fixtureChunksLoaded(client, fixture);
        if (chunksLoaded && client.worldRenderer.isTerrainRenderComplete() && !saveResult.has("readyMillis")) {
            saveResult.addProperty("readyMillis", (System.nanoTime() - reopenStart) / 1e6);
        }
        if (!saveResult.has("readyMillis")) {
            if (phaseTicks > 20 * 180) {
                saveResult.addProperty("error", "fixture did not load");
                results.add(saveResult);
                setPhase(Phase.SAVE_NEXT);
            }
            return;
        }
        IntegratedServer server = client.getServer();
        int[] mismatches = {0};
        List<String> examples = new ArrayList<>();
        server.submitAndJoin(() -> {
            ServerWorld world = server.getOverworld();
            for (Map.Entry<BlockPos, String> entry : expected.entrySet()) {
                String actual = B4Fixtures.signature(world, entry.getKey());
                if (!actual.equals(entry.getValue())) {
                    mismatches[0]++;
                    if (examples.size() < 5) examples.add(entry.getKey().toShortString() + ": " + entry.getValue() + " -> " + actual);
                }
            }
        });
        saveResult.addProperty("checkedCells", expected.size());
        saveResult.addProperty("stateMismatches", mismatches[0]);
        JsonArray ex = new JsonArray();
        examples.forEach(ex::add);
        saveResult.add("mismatchExamples", ex);
        // 移行の診断は、保存形式を変える Stage 6 から数える（今の main には移行がない）
        saveResult.addProperty("migrationDiagnostics", "not applicable before Stage 6");
        LOGGER.info("Save/reload {}: {}", fixture.name(), saveResult);
        results.add(saveResult);
        setPhase(Phase.SAVE_NEXT);
    }

    private boolean fixtureChunksLoaded(MinecraftClient client, B4Fixtures.Fixture fixture) {
        if (client.world == null || client.getServer() == null) return false;
        if (fixture.count() == 0) return true;
        int x0 = B4Fixtures.originX(fixture);
        int z0 = B4Fixtures.ORIGIN_Z;
        ChunkPos min = new ChunkPos(new BlockPos(x0, 0, z0));
        ChunkPos max = new ChunkPos(new BlockPos(x0 + fixture.width() - 1, 0, z0 + fixture.depth() - 1));
        for (int cx = min.x; cx <= max.x; cx++) {
            for (int cz = min.z; cz <= max.z; cz++) {
                if (!client.world.getChunkManager().isChunkLoaded(cx, cz)) return false;
            }
        }
        return true;
    }

    private void quit(MinecraftClient client) {
        if (client.world != null) client.world.disconnect();
        client.disconnect(new MessageScreen(Text.literal("Slabee B4: saving")));
    }

    private static long directoryBytes(Path dir) {
        if (!Files.exists(dir)) return 0;
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    // ---- 結果 ----

    private void configureOptions(GameOptions options) {
        options.hudHidden = true;
        options.pauseOnLostFocus = false;
        options.getViewDistance().setValue(8);
        options.getSimulationDistance().setValue(8);
        options.getMaxFps().setValue(maxFps());
        options.getEnableVsync().setValue(false);
        options.getCloudRenderMode().setValue(CloudRenderMode.OFF);
        options.getBobView().setValue(false);
        options.getParticles().setValue(bubbles == null ? ParticlesMode.MINIMAL : ParticlesMode.ALL);
        options.getFov().setValue(70);
        options.getGraphicsMode().setValue(GraphicsMode.FANCY);
        options.getAo().setValue(true);
        options.getEntityShadows().setValue(true);
    }

    private int maxFps() {
        boolean uncapped = scenario == Scenario.RENDER || scenario == Scenario.BUBBLE;
        return Integer.parseInt(setting("SLABEE_B4_MAX_FPS", uncapped ? "260" : "60"));
    }

    private void writeResults(MinecraftClient client) {
        if (outDir == null) outDir = client.runDirectory.toPath().resolve("b4");
        JsonObject root = new JsonObject();
        root.addProperty("procedureVersion", PROCEDURE_VERSION);
        root.addProperty("scenario", scenario.name().toLowerCase());
        root.addProperty("trial", trial);
        root.addProperty("finishedAt", OffsetDateTime.now().toString());
        root.addProperty("trialSeconds", (System.nanoTime() - launchedNanos) / 1e9);
        root.addProperty("warmupSeconds", warmupTicks / 20);
        root.addProperty("settleSeconds", settleTicks / 20);
        root.addProperty("measureSeconds", measureTicks / 20);
        root.add("environment", environment(client));
        root.add("results", results);
        Gson gson = new GsonBuilder().disableHtmlEscaping().create();
        try {
            Files.createDirectories(outDir);
            Files.writeString(outDir.resolve("result.json"), gson.toJson(root), StandardCharsets.UTF_8);
            LOGGER.info("Wrote B4 results to {}", outDir.resolve("result.json"));
        } catch (IOException e) {
            LOGGER.error("Failed to write B4 results", e);
        }
    }

    private JsonObject environment(MinecraftClient client) {
        JsonObject env = new JsonObject();
        env.addProperty("minecraft", SharedConstants.getGameVersion().getName());
        JsonObject mods = new JsonObject();
        for (String id : List.of("fabricloader", "fabric-api", "slabee", "java")) {
            FabricLoader.getInstance().getModContainer(id).map(ModContainer::getMetadata)
                    .ifPresent(m -> mods.addProperty(id, m.getVersion().getFriendlyString()));
        }
        env.add("mods", mods);
        env.addProperty("javaVersion", System.getProperty("java.version"));
        env.addProperty("javaVm", System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version"));
        env.addProperty("os", System.getProperty("os.name") + " " + System.getProperty("os.version") + " " + System.getProperty("os.arch"));
        env.addProperty("availableProcessors", Runtime.getRuntime().availableProcessors());
        env.addProperty("maxHeapBytes", Runtime.getRuntime().maxMemory());
        JsonArray args = new JsonArray();
        ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(a -> a.startsWith("-X") || a.startsWith("-XX") || a.startsWith("-Dslabee"))
                .forEach(args::add);
        env.add("jvmArgs", args);
        env.addProperty("glRenderer", GlDebugInfo.getRenderer());
        env.addProperty("glVersion", GlDebugInfo.getVersion());
        env.addProperty("window", client.getWindow().getFramebufferWidth() + "x" + client.getWindow().getFramebufferHeight());
        env.addProperty("worldSeed", SEED);
        env.addProperty("worldPreset", "minecraft:flat");
        env.addProperty("baseY", baseY);
        JsonObject rules = new JsonObject();
        GameRules gameRules = gameRules();
        gameRules.accept(new GameRules.Visitor() {
            @Override
            public <T extends GameRules.Rule<T>> void visit(GameRules.Key<T> key, GameRules.Type<T> type) {
                rules.addProperty(key.getName(), gameRules.get(key).serialize());
            }
        });
        env.add("gameRules", rules);
        GameOptions o = client.options;
        JsonObject graphics = new JsonObject();
        graphics.addProperty("viewDistance", o.getViewDistance().getValue());
        graphics.addProperty("simulationDistance", o.getSimulationDistance().getValue());
        graphics.addProperty("maxFps", o.getMaxFps().getValue());
        graphics.addProperty("vsync", o.getEnableVsync().getValue());
        graphics.addProperty("graphicsMode", o.getGraphicsMode().getValue().toString());
        graphics.addProperty("ao", o.getAo().getValue());
        graphics.addProperty("clouds", o.getCloudRenderMode().getValue().toString());
        graphics.addProperty("particles", o.getParticles().getValue().toString());
        graphics.addProperty("fov", o.getFov().getValue());
        env.add("graphics", graphics);
        return env;
    }

    private static void deleteRecursively(Path path) {
        if (!Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException e) {
                    LOGGER.warn("Could not delete {}", p);
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Could not clean {}", path);
        }
    }
}
