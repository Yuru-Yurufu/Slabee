package com.forestotzka.yurufu.slabee.devclient;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import com.google.gson.JsonObject;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** 泡の計測用水槽。器具の設置と計測は統合サーバーで行う。 */
final class B4Bubbles {
    private static final int WIDTH = 16;
    private static final int HEIGHT = 40;
    private static final int ITEMS = WIDTH * WIDTH * 2;

    private static B4Fixtures.Fixture fixture(String name, String note) {
        return new B4Fixtures.Fixture(name, B4Fixtures.Kind.BUBBLE, WIDTH, WIDTH, note);
    }

    static final B4Fixtures.Fixture VANILLA = fixture("vanilla", "ソウルサンド／マグマのフルブロック");
    static final B4Fixtures.Fixture SINGLE = fixture("single", "上付きの単体ハーフ");
    static final B4Fixtures.Fixture HORIZONTAL = fixture("horizontal", "上が発生源、下が石のダブル");
    static final B4Fixtures.Fixture MIXED = fixture("mixed", "正側がソウルサンド、負側がマグマの縦ダブル");
    static final List<B4Fixtures.Fixture> FIXTURES = List.of(VANILLA, SINGLE, HORIZONTAL, MIXED);

    static int build(ServerWorld world, int y, B4Fixtures.Fixture fixture, int x, int z) {
        for (int dx = -1; dx <= WIDTH; dx++) {
            for (int dz = -1; dz <= WIDTH; dz++) {
                BlockPos root = new BlockPos(x + dx, y, z + dz);
                if (dx < 0 || dz < 0 || dx == WIDTH || dz == WIDTH) {
                    for (int h = 0; h <= HEIGHT; h++) {
                        world.setBlockState(root.up(h), Blocks.GLASS.getDefaultState(), Block.NOTIFY_LISTENERS);
                    }
                    continue;
                }
                boolean even = (dx + dz) % 2 == 0;
                Block slab = even ? ModBlocks.SOUL_SAND_SLAB : ModBlocks.MAGMA_BLOCK_SLAB;
                if (fixture == VANILLA) {
                    world.setBlockState(root, (even ? Blocks.SOUL_SAND : Blocks.MAGMA_BLOCK).getDefaultState());
                } else if (fixture == SINGLE) {
                    world.setBlockState(root, slab.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
                } else if (fixture == HORIZONTAL) {
                    SceneBuilder.placeDouble(world, root, slab, Blocks.STONE_SLAB);
                } else {
                    SceneBuilder.placeDoubleVertical(world, root, even ? "x" : "z",
                            ModBlocks.SOUL_SAND_VERTICAL_SLAB, ModBlocks.MAGMA_BLOCK_VERTICAL_SLAB);
                }
                for (int h = 1; h <= HEIGHT; h++) {
                    world.setBlockState(root.up(h), Blocks.WATER.getDefaultState(), Block.NOTIFY_LISTENERS);
                }
                BubbleColumnBlock.update(world, root.up(), world.getBlockState(root));
            }
        }
        return WIDTH * WIDTH;
    }

    private final List<TrackedItem> items = new ArrayList<>(ITEMS);
    private B4Fixtures.Fixture active;
    private int baseY;
    private boolean recording, samplingTick;
    volatile boolean ready;
    private final LongArrayList itemTimes = new LongArrayList();
    private int tickItems, badTicks, minItems, maxItems;
    private boolean incomplete;
    private long tickNanos, checks, mismatches;
    private double rise, fall;

    void activate(B4Fixtures.Fixture fixture, int y) {
        items.forEach(ItemEntity::discard);
        items.clear();
        active = fixture;
        baseY = y;
        ready = false;
    }

    void startTick(ServerWorld world) {
        samplingTick = recording;
        incomplete = false;
        tickItems = 0;
        tickNanos = 0;
        if (active == null || !items.isEmpty()) return;
        int x = B4Fixtures.originX(active);
        int z = B4Fixtures.ORIGIN_Z;
        if (!world.shouldTickEntity(new BlockPos(x, baseY, z))
                || !world.shouldTickEntity(new BlockPos(x + WIDTH - 1, baseY, z + WIDTH - 1))) return;
        for (int i = 0; i < ITEMS; i++) {
            int dx = i / 2 / WIDTH, dz = i / 2 % WIDTH;
            boolean even = (dx + dz) % 2 == 0;
            double offset = (i % 2 == 0) ? .25 : .75;
            boolean up = active == MIXED ? offset > .5 : even;
            double strength = active == SINGLE || active == HORIZONTAL ? .5 : 1;
            var item = new TrackedItem(world, x + dx + (even ? offset : .5),
                    baseY + 3.5 + (i * 13) % (HEIGHT - 6), z + dz + (even ? .5 : offset),
                    up ? strength : -strength);
            items.add(item);
            world.spawnEntity(item);
        }
    }

    void endTick() {
        ready = tickItems == ITEMS;
        if (!samplingTick) return;
        itemTimes.add(tickNanos);
        minItems = Math.min(minItems, tickItems);
        maxItems = Math.max(maxItems, tickItems);
        if (!ready || incomplete) badTicks++;
    }

    void begin() {
        itemTimes.clear();
        checks = mismatches = badTicks = 0;
        rise = fall = 0;
        minItems = ITEMS;
        maxItems = 0;
        recording = true;
    }

    JsonObject finish() {
        recording = samplingTick = false;
        JsonObject o = new JsonObject();
        o.addProperty("columns", WIDTH * WIDTH);
        o.addProperty("height", HEIGHT);
        o.addProperty("expectedItems", ITEMS);
        o.addProperty("minTickingItems", minItems);
        o.addProperty("maxTickingItems", maxItems);
        o.addProperty("incompleteTicks", badTicks);
        o.addProperty("forceChecks", checks);
        o.addProperty("forceMismatches", mismatches);
        o.addProperty("riseBlocks", rise);
        o.addProperty("fallBlocks", fall);
        o.add("itemTickMicros", B4Perf.micros(itemTimes.toLongArray()));
        return o;
    }

    private final class TrackedItem extends ItemEntity {
        private final double strength;
        private int collisions;

        TrackedItem(ServerWorld world, double x, double y, double z, double strength) {
            super(world, x, y, z, new ItemStack(Items.WOODEN_SHOVEL), 0, 0, 0);
            this.strength = strength;
            setNeverDespawn();
            setPickupDelayInfinite();
        }

        @Override
        public void tick() {
            // 水面・底に着く前に同じ柱の反対端に戻す。移送距離は移動の集計から除く。
            if (getY() >= baseY + HEIGHT - 1 || getY() <= baseY + 2) {
                setPosition(getX(), baseY + (strength > 0 ? 3 : HEIGHT - 2), getZ());
                setVelocity(Vec3d.ZERO);
            }
            double y = getY();
            collisions = 0;
            long start = samplingTick ? System.nanoTime() : 0;
            super.tick();
            if (samplingTick) {
                tickNanos += System.nanoTime() - start;
                if (collisions != 1) incomplete = true;
                if (strength > 0) rise += getY() - y;
                else fall += y - getY();
            }
            tickItems++;
        }

        @Override
        protected void checkBlockCollision() {
            double expected = getVelocity().y;
            super.checkBlockCollision();
            if (!samplingTick) return;
            // 水中の各接触セルで、既知の器具の強さを用いて速度を独立に検算する。
            var box = getBoundingBox();
            int top = MathHelper.floor(box.maxY - 1e-7);
            for (int h = MathHelper.floor(box.minY + 1e-7); h <= top; h++) {
                expected = strength > 0 ? Math.min(.7 * strength, expected + .06 * strength)
                        : Math.max(.3 * strength, expected + .03 * strength);
            }
            collisions++;
            checks++;
            if (Math.abs(getVelocity().y - expected) > 1e-6) mismatches++;
        }
    }
}
