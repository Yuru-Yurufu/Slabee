package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.ComponentGeometry;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.state.property.Properties;
import net.minecraft.client.MinecraftClient;
import com.mojang.blaze3d.platform.GlDebugInfo;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.GraphicsMode;
import net.minecraft.client.option.ParticlesMode;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.item.BoneMealItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.resource.DataPackSettings;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 開発用：クライアントを自動操作して、テスト用ワールドの撮影と重さの測定を行い、終了する。
 * {@code -Dslabee.scene=true} のときだけ動く（./gradlew runScene）。
 *
 * 出力（実行フォルダ build/scene の下）：
 * - slabee-scene/screenshots/*.png … 決まった視点からのスクリーンショット
 * - slabee-scene/results.json … 撮影した内容と、重さの測定結果
 *
 * 他の MOD のブロックも撮るとき（./gradlew runSceneCompat）：
 * - 環境変数 SLABEE_SCENE_COMPAT_BLOCKS（または -Dslabee.scene.compatBlocks）に、ブロック ID をカンマ区切りで渡す
 * - 環境変数 SLABEE_SCENE_ONLY=compat（または -Dslabee.scene.only=compat）で、その撮影だけにする（全種類の撮影と重さの測定を省く）
 */
public class SceneCapture implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("SlabeeScene");
    private static final boolean FALLING = "falling".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private static final boolean COVERS = "covers".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private static final boolean CROPS = "crops".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private static final boolean SOIL = "soil".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private static final boolean PARTICLES = "particles".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private static final String WORLD_NAME = SOIL ? "slabee-soil-scene" : PARTICLES ? "slabee-particles-scene" : CROPS ? "slabee-crops-scene" : COVERS ? "slabee-covers-scene" : FALLING ? "slabee-b1-scene" : "slabee-scene";
    private static final int GROUP_SIZE = 6;
    private static final int MAX_TOTAL_TICKS = 20 * 60 * 45;

    private enum Phase { WAIT_TITLE, WAIT_WORLD, SHOTS, PERF, FINISH, DONE }

    private record View(String name, double x, double y, double z, float yaw, float pitch, String note) {}

    private Phase phase = Phase.WAIT_TITLE;
    private int totalTicks = 0;
    private int phaseTicks = 0;
    private int baseY;
    private final boolean mushroomOnly = "mushroom".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
    private java.util.concurrent.CompletableFuture<Void> mushroomReload;

    private final List<View> shots = new ArrayList<>();
    private final List<View> perfStages = new ArrayList<>();
    /** 撮影名ごとの、ヒビ（破壊中の表示）を出しておくブロックの位置 */
    private final Map<String, List<BlockPos>> cracks = new HashMap<>();
    private int index = 0;
    private int stepTicks = 0;
    private int stableTicks = 0;
    private boolean teleported = false;
    private int lastCompletedChunks = -1;

    private boolean recording = false;
    private long lastFrameNanos = 0;
    private final List<Long> frameNanos = new ArrayList<>();
    private int warmupFrames = 0;

    private final JsonArray shotResults = new JsonArray();
    private final JsonArray perfResults = new JsonArray();
    private File outDir;

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean("slabee.scene")) return;
        LOGGER.info("Slabee scene capture is enabled");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        WorldRenderEvents.END.register(context -> onFrame());
    }

    private void tick(MinecraftClient client) {
        totalTicks++;
        phaseTicks++;
        if (totalTicks > MAX_TOTAL_TICKS && phase != Phase.DONE && phase != Phase.FINISH) {
            LOGGER.error("Scene capture timed out in phase {}", phase);
            setPhase(Phase.FINISH);
        }

        switch (phase) {
            case WAIT_TITLE -> {
                // 初回起動時はタイトル画面の前にアクセシビリティの案内画面が出るので、
                // 画面の種類ではなく「読み込みが終わってワールドに入っていない」ことで判断する
                if (client.world == null && client.getOverlay() == null && client.currentScreen != null && phaseTicks > 40) {
                    client.options.onboardAccessibility = false;
                    configureOptions(client.options);
                    outDir = new File(client.runDirectory, WORLD_NAME);
                    deleteRecursively(outDir.toPath());
                    deleteRecursively(client.runDirectory.toPath().resolve("saves").resolve(WORLD_NAME));
                    try {
                        Files.createDirectories(outDir.toPath().resolve("screenshots"));
                    } catch (IOException e) {
                        LOGGER.error("Could not create screenshot directory", e);
                    }
                    createWorld(client);
                    setPhase(Phase.WAIT_WORLD);
                }
            }
            case WAIT_WORLD -> {
                if (client.world != null && client.player != null && client.getServer() != null && client.currentScreen == null) {
                    if (phaseTicks > 40) {
                        if (mushroomOnly) {
                            if (mushroomReload == null) {
                                MushroomScene.verifyModels(client);
                                mushroomReload = client.reloadResources();
                                return;
                            }
                            if (!mushroomReload.isDone()) return;
                            mushroomReload.join();
                            MushroomScene.verifyModels(client);
                        }
                        buildScene(client.getServer());
                        setPhase(Phase.SHOTS);
                    }
                }
            }
            case SHOTS -> stepShot(client);
            case PERF -> stepPerf(client);
            case FINISH -> {
                if (phaseTicks == 1) writeResults(client);
                if (phaseTicks > 60) {
                    setPhase(Phase.DONE);
                    client.scheduleStop();
                }
            }
            case DONE -> {}
        }
    }

    private void setPhase(Phase next) {
        LOGGER.info("Scene capture phase: {} -> {}", phase, next);
        phase = next;
        phaseTicks = 0;
        index = 0;
        stepTicks = 0;
        stableTicks = 0;
        teleported = false;
    }

    private static void configureOptions(GameOptions options) {
        options.hudHidden = true;
        options.pauseOnLostFocus = false;
        options.getViewDistance().setValue(8);
        options.getSimulationDistance().setValue(8);
        // 環境変数 SLABEE_SCENE_MAX_FPS=60（または -Dslabee.scene.maxFps=60）で、フレーム数の上限を固定して測れる
        // （描画が速くなるとフレーム数が増えてCPUを多く使い、同じマシンのサーバー側の測定に影響するため）
        options.getMaxFps().setValue(maxFps());
        options.getEnableVsync().setValue(false);
        options.getCloudRenderMode().setValue(CloudRenderMode.OFF);
        options.getBobView().setValue(false);
        options.getParticles().setValue(CROPS || PARTICLES ? ParticlesMode.ALL : ParticlesMode.MINIMAL);
        options.getFov().setValue(70);
        options.getGraphicsMode().setValue(GraphicsMode.FANCY);
        options.getAo().setValue(true);
    }

    private static int maxFps() {
        String env = System.getenv("SLABEE_SCENE_MAX_FPS");
        if (env != null) {
            try {
                return Integer.parseInt(env.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return Integer.getInteger("slabee.scene.maxFps", 260);
    }

    private static void createWorld(MinecraftClient client) {
        GameRules rules = new GameRules();
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, null);
        rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
        rules.get(GameRules.DO_FIRE_TICK).set(false, null);
        rules.get(GameRules.RANDOM_TICK_SPEED).set(0, null);

        DataConfiguration data = new DataConfiguration(
                new DataPackSettings(List.of("vanilla", "fabric"), List.of()),
                FeatureFlags.DEFAULT_ENABLED_FEATURES);
        LevelInfo info = new LevelInfo(WORLD_NAME, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, rules, data);
        GeneratorOptions generator = new GeneratorOptions(0L, false, false);

        client.createIntegratedServerLoader().createAndStart(WORLD_NAME, info, generator,
                registries -> registries.get(RegistryKeys.WORLD_PRESET).entryOf(WorldPresets.FLAT).value().createDimensionsRegistryHolder(),
                client.currentScreen);
    }

    private void buildScene(IntegratedServer server) {
        server.submitAndJoin(() -> {
            ServerWorld world = server.getOverworld();
            world.setTimeOfDay(6000);
            world.setWeather(1000000, 0, false, false);
            baseY = world.getTopY(Heightmap.Type.MOTION_BLOCKING, 0, 0);

            if (SOIL) {
                server.getPlayerManager().getPlayerList().getFirst().changeGameMode(GameMode.SPECTATOR);
                buildSoil(world);
                return;
            }
            if (PARTICLES) {
                server.getPlayerManager().getPlayerList().getFirst().changeGameMode(GameMode.SPECTATOR);
                int y = baseY + 3;
                world.setBlockState(new BlockPos(-3, y, 0), Blocks.CRYING_OBSIDIAN.getDefaultState());
                world.setBlockState(new BlockPos(-1, y, 0), ModBlocks.CRYING_OBSIDIAN_SLAB.getDefaultState());
                SceneBuilder.placeDouble(world, new BlockPos(1, y, 0), ModBlocks.CRYING_OBSIDIAN_SLAB, Blocks.QUARTZ_SLAB);
                SceneBuilder.placeDoubleVertical(world, new BlockPos(3, y, 0), "x", ModBlocks.QUARTZ_VERTICAL_SLAB, ModBlocks.CRYING_OBSIDIAN_VERTICAL_SLAB);
                world.setBlockState(new BlockPos(-3, y, 10), ModBlocks.MYCELIUM_SLAB.getDefaultState());
                world.setBlockState(new BlockPos(-1, y, 10), ModBlocks.CHERRY_LEAF_SLAB.getDefaultState());
                SceneBuilder.placeDouble(world, new BlockPos(1, y, 10), Blocks.QUARTZ_SLAB, ModBlocks.WET_SPONGE_SLAB);
                SceneBuilder.placeDoubleVertical(world, new BlockPos(3, y, 10), "x", ModBlocks.CHERRY_LEAF_VERTICAL_SLAB, ModBlocks.WET_SPONGE_VERTICAL_SLAB);
                shots.add(new View("obsidian_tears", 0.5, y - 0.8, 6, 180, 3, "左からバニラ、下付き、上側、縦の片側"));
                shots.add(new View("spores_petals_water", 0.5, y - 0.8, 16, 180, 3, "菌糸、桜、濡れたスポンジ、桜とスポンジ"));
                return;
            }
            if (CROPS) {
                server.getPlayerManager().getPlayerList().getFirst().changeGameMode(GameMode.SPECTATOR);
                buildCrops(world);
                return;
            }
            if (COVERS) {
                server.getPlayerManager().getPlayerList().getFirst().changeGameMode(GameMode.SPECTATOR);
                buildCovers(world);
                return;
            }
            if (mushroomOnly) {
                MushroomScene.build(world, baseY);
                shots.add(new View("mushroom_above", 5.5, baseY + 14, -7, 0, 42, "茶・赤・柄の単体と異素材のDouble"));
                shots.add(new View("mushroom_below", 5.5, baseY, -5, 0, -16, "下面と中央の切り口"));
                shots.add(new View("mushroom_seams", 1.5, baseY + 6, -8, 0, 44, "赤に重ねた赤（内側）と柄（外側）を外した直後"));
                shots.add(new View("mushroom_gap", 6.5, baseY + 5, 5.5, 35, 22, "西半分の柄と石の隙間"));
                return;
            }
            if (FALLING) {
                // Freeze real vanilla carriers in mid-air so every capture uses the same orientation.
                var states = List.of(ComponentGeometry.normalizeDoubleState(ModBlocks.SAND_SLAB.getDefaultState(), Direction.UP),
                        ComponentGeometry.normalizeDoubleState(ModBlocks.RED_SAND_VERTICAL_SLAB.getDefaultState(), Direction.EAST),
                        ComponentGeometry.normalizeDoubleState(ModBlocks.GRAVEL_VERTICAL_SLAB.getDefaultState(), Direction.NORTH),
                        ComponentGeometry.normalizeDoubleState(ModBlocks.WHITE_CONCRETE_POWDER_SLAB.getDefaultState(), Direction.DOWN));
                for (int i = 0; i < states.size(); i++) {
                    var entity = FallingBlockEntity.spawnFromBlock(world, new BlockPos(i * 2, baseY + 3, 0), states.get(i));
                    entity.setNoGravity(true);
                }
                shots.add(new View("b1_falling", 5, baseY + 5, 7, 168f, 20f, "Sand top, red sand east, gravel north, white powder bottom"));
                return;
            }
            boolean compatOnly = "compat".equals(setting("SLABEE_SCENE_ONLY", "slabee.scene.only"));
            List<Block> slabs = compatOnly ? List.of() : SceneBuilder.allSlabs();
            List<Block> glass = SceneBuilder.glassSlabs(slabs);
            List<Block> compat = compatBlocks();
            long start = System.nanoTime();
            if (!compatOnly) {
                SceneBuilder.buildCatalog(world, baseY, slabs);
                SceneBuilder.buildAdjacent(world, baseY, glass);
                SceneBuilder.buildReference(world, baseY, glass);
                SceneBuilder.buildPairs(world, baseY);
                SceneBuilder.buildSlabeeField(world, baseY);
                SceneBuilder.buildVanillaField(world, baseY);
            }
            SceneBuilder.buildCompat(world, baseY, compat);
            LOGGER.info("Built scene with {} slab types ({} glass) and {} compat blocks at y={} in {} ms",
                    slabs.size(), glass.size(), compat.size(), baseY, (System.nanoTime() - start) / 1_000_000);

            planViews(slabs, glass, compat, !compatOnly);
        });
    }

    private static String setting(String env, String property) {
        String value = System.getenv(env);
        if (value == null || value.isBlank()) value = System.getProperty(property);
        return value == null ? null : value.trim();
    }

    /** 他の MOD のブロック（ID のカンマ区切り）。登録されていない ID は飛ばす */
    private static List<Block> compatBlocks() {
        List<Block> blocks = new ArrayList<>();
        String ids = setting("SLABEE_SCENE_COMPAT_BLOCKS", "slabee.scene.compatBlocks");
        if (ids == null) return blocks;
        for (String raw : ids.split(",")) {
            String id = raw.trim();
            if (id.isEmpty()) continue;
            Identifier identifier = Identifier.tryParse(id);
            if (identifier == null || !Registries.BLOCK.containsId(identifier)) {
                LOGGER.warn("Compat block {} is not registered; skipping", id);
                continue;
            }
            blocks.add(Registries.BLOCK.get(identifier));
        }
        return blocks;
    }

    private void planViews(List<Block> slabs, List<Block> glass, List<Block> compat, boolean full) {
        int rowsDepth = (SceneBuilder.ROWS.length - 1) * SceneBuilder.ROW_STEP;
        int groups = (slabs.size() + GROUP_SIZE - 1) / GROUP_SIZE;
        for (int g = 0; g < groups; g++) {
            int first = g * GROUP_SIZE;
            int last = Math.min(slabs.size(), first + GROUP_SIZE) - 1;
            double centerX = (first + last) / 2.0 * SceneBuilder.COLUMN_STEP + 0.5;
            String note = idsOf(slabs.subList(first, last + 1));
            shots.add(new View(String.format("catalog_%02d_south", g), centerX, baseY + 7, -5, 0f, 42f, note));
            shots.add(new View(String.format("catalog_%02d_north", g), centerX, baseY + 7, rowsDepth + 6, 180f, 42f, note));
        }

        int glassGroup = 4;
        for (int g = 0; g * glassGroup < glass.size(); g++) {
            int first = g * glassGroup;
            int last = Math.min(glass.size(), first + glassGroup) - 1;
            double centerX = (first * 5 + last * 5 + 2) / 2.0 + 0.5;
            String note = idsOf(glass.subList(first, last + 1));
            shots.add(new View(String.format("adjacent_%02d_south", g), centerX, baseY + 5, SceneBuilder.ADJACENT_Z - 8, 0f, 22f, note));
            shots.add(new View(String.format("adjacent_%02d_top", g), centerX, baseY + 14, SceneBuilder.ADJACENT_Z + 4, 0f, 89f, note));
        }

        for (int k = 0; k < glass.size(); k++) {
            double centerX = k * 10 + 4.5;
            String note = Registries.BLOCK.getId(glass.get(k)).toString() + "：左=通常ブロック（下から石・ガラス・石・ガラス）、右=ダブルハーフ（上=ガラス・下=石）×2段";
            shots.add(new View(String.format("reference_%02d", k), centerX, baseY + 3.5, SceneBuilder.REFERENCE_Z - 6, 0f, 18f, note));
        }

        for (int k = 0; full && k < SceneBuilder.PAIRS.length; k++) {
            double centerX = k * 8 + 3.0;
            String note = "上=" + SceneBuilder.PAIRS[k][0] + "、下=" + SceneBuilder.PAIRS[k][1] + "：左=通常ブロック（2段）、右=ダブルハーフ";
            shots.add(new View(String.format("pair_%02d", k), centerX, baseY + 4.5, SceneBuilder.PAIR_Z - 3, 0f, 40f, note));
        }

        // 破壊中のヒビ：通常ブロックの上段1つと、ダブルハーフ1つにヒビを出して撮る
        for (int k = 0; full && k < SceneBuilder.PAIRS.length; k++) {
            String name = String.format("crack_%02d", k);
            String note = "上=" + SceneBuilder.PAIRS[k][0] + "、下=" + SceneBuilder.PAIRS[k][1] + "：左の通常ブロック（上段）と右のダブルハーフに、破壊中のヒビ";
            shots.add(new View(name + "_none", k * 8 + 3.0, baseY + 3.5, SceneBuilder.PAIR_Z - 2.5, 0f, 35f, "ヒビなし（比較用）"));
            shots.add(new View(name, k * 8 + 3.0, baseY + 3.5, SceneBuilder.PAIR_Z - 2.5, 0f, 35f, note));
            cracks.put(name, List.of(new BlockPos(k * 8 + 1, baseY + 1, SceneBuilder.PAIR_Z),
                    new BlockPos(k * 8 + 4, baseY, SceneBuilder.PAIR_Z)));
        }

        for (int k = 0; k < compat.size(); k++) {
            double centerX = k * SceneBuilder.COMPAT_STEP + 1.5;
            String note = Registries.BLOCK.getId(compat.get(k)).toString()
                    + "：手前から 単体、3x2 の壁、Slabee のガラスのダブルハーフとの間（左=横、右=縦、上=上下に挟む）";
            shots.add(new View(String.format("compat_%02d_south", k), centerX, baseY + 4, SceneBuilder.COMPAT_Z - 4, 0f, 30f, note));
            shots.add(new View(String.format("compat_%02d_north", k), centerX, baseY + 4, SceneBuilder.COMPAT_Z + 10, 180f, 30f, note));
        }

        if (!full) return;
        double fieldCenterX = SceneBuilder.FIELD_SIZE / 2.0;
        perfStages.add(new View("empty", fieldCenterX, baseY + 25, SceneBuilder.EMPTY_Z - 15, 0f, 40f, "何も置いていない場所"));
        perfStages.add(new View("slabee_field", fieldCenterX, baseY + 25, SceneBuilder.SLABEE_FIELD_Z - 15, 0f, 40f,
                "Slabeeのダブルハーフ（オーク/石）100x100 = 10,000個"));
        perfStages.add(new View("vanilla_field", fieldCenterX, baseY + 25, SceneBuilder.VANILLA_FIELD_Z - 15, 0f, 40f,
                "バニラのダブルハーフ（オーク/石）100x100 = 10,000個"));
    }

    private void buildSoil(ServerWorld world) {
        var start = new BlockPos(0, baseY + 1, 0);
        for (int x = 0; x < 5; x++) world.setBlockState(start.east(x).down(), Blocks.SMOOTH_STONE.getDefaultState());
        world.setBlockState(start, ModBlocks.MUD_SLAB.getDefaultState());
        world.setBlockState(start.up(), Blocks.SNOW.getDefaultState());
        world.setBlockState(start.east(), ModBlocks.MUD_SLAB.getDefaultState());
        world.setBlockState(start.east(2), ModBlocks.MUD_SLAB.getDefaultState().with(Properties.SLAB_TYPE, SlabType.TOP));
        SceneBuilder.placeDoubleVertical(world, start.east(3), "x", ModBlocks.DIRT_PATH_VERTICAL_SLAB, ModBlocks.MUD_VERTICAL_SLAB);
        SceneBuilder.placeDouble(world, start.east(4), ModBlocks.MUD_SLAB, Blocks.STONE_SLAB);
        world.setBlockState(start.east(4).up(), Blocks.SNOW.getDefaultState());
        BlockPos plot = start.south(8);
        for (int x = 0; x < 6; x++) {
            var bed = plot.east(x);
            world.setBlockState(bed.down(), Blocks.SMOOTH_STONE.getDefaultState());
            var block = x < 2 ? ModBlocks.CRIMSON_NYLIUM_SLAB : x < 4 ? ModBlocks.WARPED_NYLIUM_SLAB : ModBlocks.MOSS_SLAB;
            var floor = block.getDefaultState().with(Properties.SLAB_TYPE, x % 2 == 0 ? SlabType.BOTTOM : SlabType.TOP);
            world.setBlockState(bed, floor);
        }
        for (int x = 0; x < 6; x++) {
            var bed = plot.east(x);
            var floor = world.getBlockState(bed);
            for (int attempt = 0; attempt < 20 && world.isAir(bed.up()); attempt++) {
                ((net.minecraft.block.Fertilizable)floor.getBlock()).grow(world, net.minecraft.util.math.random.Random.create(400 + attempt), bed, floor);
            }
        }
        var roots = plot.east(6).up(2);
        world.setBlockState(roots, ModBlocks.ROOTED_DIRT_SLAB.getDefaultState());
        var rooted = world.getBlockState(roots);
        ((net.minecraft.block.Fertilizable)rooted.getBlock()).grow(world, world.random, roots, rooted);
        // A fixed row keeps all five root positions visible from one camera, independent of the bone-meal roll.
        var comparison = plot.east(22);
        var beds = List.of(ModBlocks.GRASS_SLAB, ModBlocks.MOSS_SLAB, ModBlocks.CRIMSON_NYLIUM_SLAB,
                ModBlocks.WARPED_NYLIUM_SLAB, ModBlocks.WARPED_NYLIUM_SLAB);
        var plants = List.of(Blocks.POPPY, Blocks.POPPY, Blocks.CRIMSON_ROOTS, Blocks.WARPED_ROOTS, Blocks.NETHER_SPROUTS);
        for (int x = 0; x < beds.size(); x++) {
            BlockPos bed = comparison.east(x);
            world.setBlockState(bed.down(), Blocks.SMOOTH_STONE.getDefaultState());
            world.setBlockState(bed, beds.get(x).getDefaultState().with(Properties.SLAB_TYPE, SlabType.BOTTOM));
            world.setBlockState(bed.up(), plants.get(x).getDefaultState());
        }
        shots.add(new View("lowered_soil_plants", comparison.getX() + 2.5, comparison.getY() + .1,
                comparison.getZ() + 3.5, 180, 17, "下付きハーフに並べた草と苔のポピー、真紅の根、歪んだ根、ネザースプラウト"));
        shots.add(new View("soil_vegetation", 4.4, baseY + 2.25, 14, 172, 17, "両色のナイリウムと苔を下付き・上付きで比較、右に垂れ根"));
        shots.add(new View("mud_surfaces", 3.6, baseY + 1.45, 4.8, 168, 17, "積雪・下付き・上付き・道との縦ペア・石との横ペア"));
    }

    private void buildCrops(ServerWorld world) {
        for (int z : List.of(0, 7)) {
            for (int x = 0; x < 4; x++) {
                BlockPos floor = new BlockPos(x, baseY + 1, z);
                world.setBlockState(floor.down(), Blocks.SMOOTH_STONE.getDefaultState());
                if (x == 2) {
                    SceneBuilder.placeDoubleVertical(world, floor, "x", ModBlocks.FARMLAND_VERTICAL_SLAB, ModBlocks.FARMLAND_VERTICAL_SLAB);
                } else if (x == 3) {
                    world.setBlockState(floor, Blocks.FARMLAND.getDefaultState());
                } else {
                    world.setBlockState(floor, ModBlocks.FARMLAND_SLAB.getDefaultState()
                            .with(Properties.SLAB_TYPE, x == 0 ? SlabType.BOTTOM : SlabType.TOP));
                }
                if (z == 0) {
                    world.setBlockState(floor.up(), Blocks.WHEAT.getDefaultState().with(Properties.AGE_7, 7));
                } else {
                    var root = Blocks.PITCHER_CROP.getDefaultState().with(Properties.AGE_4, 4);
                    world.setBlockState(floor.up(), root);
                    world.setBlockState(floor.up(2), root.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
                }
            }
        }
        shots.add(new View("wheat_beds", 3, baseY + 1.6, 4.3, 166, 16, "成熟小麦。左から下付き、上付き、縦両側、バニラ"));
        shots.add(new View("pitcher_beds", 3.1, baseY + 2.1, 11.8, 166, 15, "同じ4面のウツボカズラ。上下段と根元"));
        shots.add(new View("crop_effects", 2.3, baseY + 1.5, 10.6, 158, 12, "下付きウツボカズラの上段のヒビと、根元の骨粉"));
        cracks.put("crop_effects", List.of(new BlockPos(0, baseY + 3, 7)));
    }

    private void buildCovers(ServerWorld world) {
        var layers = List.of(1, 4, 5, 8);
        var carpets = List.of(Blocks.RED_CARPET, Blocks.MOSS_CARPET, Blocks.BLUE_CARPET);
        var floors = List.of(Blocks.STONE_SLAB, ModBlocks.DIRT_PATH_SLAB, ModBlocks.FARMLAND_SLAB);
        for (int x = 0; x < 4; x++) {
            var floor = new BlockPos(x, baseY + 1, 0);
            world.setBlockState(floor.down(), Blocks.SMOOTH_STONE.getDefaultState());
            world.setBlockState(floor, Blocks.STONE_SLAB.getDefaultState());
            world.setBlockState(floor.up(), Blocks.SNOW.getDefaultState().with(SnowBlock.LAYERS, layers.get(x)));
        }
        for (int x = 0; x < 5; x++) {
            var floor = new BlockPos(x, baseY + 1, 6);
            world.setBlockState(floor.down(), Blocks.SMOOTH_STONE.getDefaultState());
            var base = x < 3 ? floors.get(x) : x == 3 ? ModBlocks.GRASS_SLAB : ModBlocks.NETHERRACK_SLAB;
            var top = x < 3 ? carpets.get(x) : x == 3 ? Blocks.POPPY : Blocks.FIRE;
            world.setBlockState(floor, base.getDefaultState());
            world.setBlockState(floor.up(), top.getDefaultState());
        }
        shots.add(new View("snow_layers", 3, baseY + 1.4, 4.2, 166, 18, "下付きの雪。左から1・4・5・8層"));
        shots.add(new View("carpets_flower_fire", 3.4, baseY + 1.4, 10.5, 169, 17, "石・道・畑のカーペット、草花、床火"));
        shots.add(new View("snow_cracks", 3, baseY + 1.4, 4.2, 166, 18, "4層と8層のヒビ"));
        shots.add(new View("cover_particles", 3.4, baseY + 1.4, 10.5, 169, 17, "赤と青のカーペット側面を掘る粒子"));
        cracks.put("snow_cracks", List.of(new BlockPos(1, baseY + 2, 0), new BlockPos(3, baseY + 2, 0)));
    }

    private static String idsOf(List<Block> blocks) {
        List<String> ids = new ArrayList<>();
        for (Block b : blocks) ids.add(Registries.BLOCK.getId(b).toString());
        return String.join(", ", ids);
    }

    /** テレポートして、描画が落ち着くまで待つ。true なら準備完了。 */
    private boolean moveAndSettle(MinecraftClient client, View view, int minTicks) {
        stepTicks++;
        if (!teleported) {
            IntegratedServer server = client.getServer();
            if (server == null) return false;
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
                player.getAbilities().flying = true;
                player.sendAbilitiesUpdate();
                player.networkHandler.requestTeleport(view.x(), view.y(), view.z(), view.yaw(), view.pitch());
            });
            teleported = true;
            stableTicks = 0;
            return false;
        }
        boolean arrived = client.player != null
                && client.player.squaredDistanceTo(view.x(), view.y(), view.z()) < 0.25;
        // 描画範囲のチャンクが読み込み・組み立てを終えて、完成数が増えなくなるまで待つ
        // （実機では遠くの地形が読み込み途中のまま測ってしまうことがあったため）
        int completed = client.worldRenderer.getCompletedChunkCount();
        // 光の計算も終わるまで待つ（ブロックを置いたあと遅れて進むため、終わる前に撮ると地面の陰影が毎回ずれる）
        boolean lightQuiet = client.world != null && !client.world.getLightingProvider().hasUpdates()
                && (client.getServer() == null || !client.getServer().getOverworld().getLightingProvider().hasUpdates());
        if (arrived && lightQuiet && client.worldRenderer.isTerrainRenderComplete() && completed == lastCompletedChunks) {
            stableTicks++;
        } else {
            stableTicks = 0;
        }
        lastCompletedChunks = completed;
        if (stepTicks > 20 * 60) {
            LOGGER.warn("View {} did not settle in time; continuing anyway", view.name());
            return true;
        }
        return stepTicks >= minTicks && stableTicks >= 40;
    }

    private void nextStep() {
        index++;
        stepTicks = 0;
        stableTicks = 0;
        teleported = false;
    }

    private void stepShot(MinecraftClient client) {
        if (index >= shots.size()) {
            setPhase(Phase.PERF);
            return;
        }
        View view = shots.get(index);
        List<BlockPos> crackPositions = cracks.getOrDefault(view.name(), List.of());
        if (client.world != null) {
            for (int i = 0; i < crackPositions.size(); i++) {
                client.world.setBlockBreakingInfo(-1000 - i, crackPositions.get(i), 9);
            }
        }
        if (client.world != null && view.name().equals("crop_effects") && stepTicks % 5 == 0) {
            BoneMealItem.createParticles(client.world, new BlockPos(0, baseY + 2, 7), 6);
        }
        if (PARTICLES && client.world != null) {
            // 撮影中だけ表示 tick を増やし、実際の粒子を静止画に収める。
            int z = view.name().equals("obsidian_tears") ? 0 : 10;
            var random = net.minecraft.util.math.random.Random.create(747L + stepTicks);
            for (int x = -3; x <= 3; x += 2) {
                var pos = new BlockPos(x, baseY + 3, z);
                var state = client.world.getBlockState(pos);
                state.getBlock().randomDisplayTick(state, client.world, pos, random);
            }
        }
        if (client.world != null && view.name().equals("cover_particles")) {
            for (int x : List.of(0, 2)) {
                client.particleManager.addBlockBreakingParticles(new BlockPos(x, baseY + 2, 6), Direction.SOUTH);
            }
        }
        if (!moveAndSettle(client, view, 40)) return;

        ScreenshotRecorder.saveScreenshot(outDir, view.name() + ".png", client.getFramebuffer(), message -> {});
        if (client.world != null) {
            for (int i = 0; i < crackPositions.size(); i++) {
                client.world.setBlockBreakingInfo(-1000 - i, crackPositions.get(i), -1);
            }
        }
        JsonObject result = viewJson(view);
        result.addProperty("file", "screenshots/" + view.name() + ".png");
        shotResults.add(result);
        LOGGER.info("Captured {} ({}/{})", view.name(), index + 1, shots.size());
        nextStep();
    }

    private void stepPerf(MinecraftClient client) {
        if (index >= perfStages.size()) {
            setPhase(Phase.FINISH);
            return;
        }
        View stage = perfStages.get(index);
        if (!recording) {
            if (!moveAndSettle(client, stage, 100)) return;
            frameNanos.clear();
            lastFrameNanos = 0;
            warmupFrames = 30;
            recording = true;
            ScreenshotRecorder.saveScreenshot(outDir, "perf_" + stage.name() + ".png", client.getFramebuffer(), message -> {});
            return;
        }
        if (frameNanos.size() < 300 && stepTicks < 20 * 60 * 3) {
            stepTicks++;
            return;
        }
        recording = false;

        JsonObject result = viewJson(stage);
        long[] sorted = frameNanos.stream().mapToLong(Long::longValue).sorted().toArray();
        double avg = Arrays.stream(sorted).average().orElse(0) / 1e6;
        result.addProperty("frames", sorted.length);
        result.addProperty("completedChunks", client.worldRenderer.getCompletedChunkCount());
        result.addProperty("frameMsAvg", round(avg));
        result.addProperty("frameMsP50", round(percentile(sorted, 0.50) / 1e6));
        result.addProperty("frameMsP95", round(percentile(sorted, 0.95) / 1e6));
        result.addProperty("frameMsMax", round((sorted.length == 0 ? 0 : sorted[sorted.length - 1]) / 1e6));
        IntegratedServer server = client.getServer();
        if (server != null) {
            result.addProperty("serverTickMsAvg", round(server.getAverageNanosPerTick() / 1e6));
        }
        perfResults.add(result);
        LOGGER.info("Perf {}: {}", stage.name(), result);
        nextStep();
    }

    private void onFrame() {
        if (!recording) return;
        long now = System.nanoTime();
        if (lastFrameNanos != 0) {
            if (warmupFrames > 0) {
                warmupFrames--;
            } else {
                frameNanos.add(now - lastFrameNanos);
            }
        }
        lastFrameNanos = now;
    }

    private void writeResults(MinecraftClient client) {
        if (outDir == null) outDir = new File(client.runDirectory, WORLD_NAME);
        JsonObject root = new JsonObject();
        root.addProperty("capturedAt", OffsetDateTime.now().toString());
        root.addProperty("glRenderer", GlDebugInfo.getRenderer());
        root.addProperty("glVersion", GlDebugInfo.getVersion());
        root.addProperty("window", client.getWindow().getFramebufferWidth() + "x" + client.getWindow().getFramebufferHeight());
        root.addProperty("baseY", baseY);
        root.addProperty("maxFps", client.options.getMaxFps().getValue());
        root.add("shots", shotResults);
        root.add("perf", perfResults);
        Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
        try {
            Files.createDirectories(outDir.toPath());
            Files.writeString(outDir.toPath().resolve("results.json"), gson.toJson(root), StandardCharsets.UTF_8);
            LOGGER.info("Wrote scene results to {}", outDir.toPath().resolve("results.json"));
        } catch (IOException e) {
            LOGGER.error("Failed to write scene results", e);
        }
    }

    private static JsonObject viewJson(View view) {
        JsonObject o = new JsonObject();
        o.addProperty("name", view.name());
        o.addProperty("x", view.x());
        o.addProperty("y", view.y());
        o.addProperty("z", view.z());
        o.addProperty("yaw", view.yaw());
        o.addProperty("pitch", view.pitch());
        o.addProperty("note", view.note());
        return o;
    }

    private static double percentile(long[] sorted, double p) {
        if (sorted.length == 0) return 0;
        int i = (int) Math.min(sorted.length - 1, Math.floor(p * (sorted.length - 1)));
        return sorted[i];
    }

    private static double round(double v) {
        return Math.round(v * 1000.0) / 1000.0;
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
