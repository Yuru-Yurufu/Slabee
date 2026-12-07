package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.*;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.entity.ItemEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.tick.ChunkTickScheduler;

import java.util.List;

public class AquaticGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(2, 5, 2);
    private static final List<Block> LIVE = List.of(Blocks.TUBE_CORAL_BLOCK, Blocks.BRAIN_CORAL_BLOCK, Blocks.BUBBLE_CORAL_BLOCK,
            Blocks.FIRE_CORAL_BLOCK, Blocks.HORN_CORAL_BLOCK);
    private static final List<Block> DEAD = List.of(Blocks.DEAD_TUBE_CORAL_BLOCK, Blocks.DEAD_BRAIN_CORAL_BLOCK, Blocks.DEAD_BUBBLE_CORAL_BLOCK,
            Blocks.DEAD_FIRE_CORAL_BLOCK, Blocks.DEAD_HORN_CORAL_BLOCK);

    private static BlockState half(Block material, Direction side) {
        Block block = side.getAxis().isVertical() ? ModBlockMap.toSlab(material) : ModBlockMap.toVerticalSlab(material);
        return ComponentGeometry.normalizeDoubleState(block.getDefaultState(), side);
    }

    private static BlockState partner(Direction side) {
        Block block = side.getAxis().isVertical() ? ForeignSlabs.HORIZONTAL : ForeignSlabs.VERTICAL;
        return ComponentGeometry.normalizeDoubleState(block.getDefaultState().withIfExists(Properties.DISTANCE_1_7, 7).withIfExists(Properties.PERSISTENT, true), side.getOpposite());
    }

    // 保存済み建築と同じ初期状態を作り、設置・隣更新の起点はテスト側で選ぶ。
    private static void pair(ServerWorld world, BlockPos pos, Direction side, BlockState subject, BlockState partner) {
        boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
        BlockState outer = side.getAxis().isVertical() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                        side.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
        var first = positive ? subject : partner;
        var second = positive ? partner : subject;
        var summary = SlabeeUtils.getAbstractState(first, second, outer);
        world.setBlockState(pos, summary, Block.FORCE_STATE);
        var entity = (AbstractDoubleSlabBlockEntity)world.getBlockEntity(pos);
        entity.replaceSlabStates(world, first, second, summary);
    }

    private static ComponentRef get(ServerWorld world, BlockPos pos, Direction side) {
        var cell = ComponentLookup.resolve(world, pos).orElseThrow(() -> new IllegalStateException("セルがない " + pos + world.getBlockState(pos)));
        return cell.components().stream().filter(ref -> ref.side() == side).findFirst().orElseThrow(() -> new IllegalStateException("向き " + side + cell));
    }

    private static void quiet(ServerWorld world, BlockPos pos, Block block) {
        world.setBlockState(pos, block.getDefaultState(), Block.FORCE_STATE);
    }

    private static void update(ServerWorld world, BlockPos pos) {
        world.updateNeighbor(pos, Blocks.WATER, pos.up());
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void spongeSnapshotAndPublication(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var events = SlabeeTestUtil.listen(ctx, POS);
        for (var side : Direction.values()) {
            var shared = side.getAxis().isHorizontal() ? Direction.UP : Direction.EAST;
            for (int mode = 0; mode < 4; mode++) {
                boolean first = mode != 0;
                boolean second = mode >= 2;
                var firstWater = pos.offset(mode == 3 ? shared : side);
                var otherWater = pos.offset(side.getOpposite());
                pair(world, pos, side, half(Blocks.SPONGE, side), half(Blocks.SPONGE, side.getOpposite()));
                if (first) quiet(world, firstWater, Blocks.WATER);
                if (mode == 2) quiet(world, otherWater, Blocks.WATER);
                events.clear();
                try (var water = new ReplacementProbe(world, firstWater, () -> {});
                     var probe = new ReplacementProbe(world, pos, () -> {
                         ctx.assertTrue(world.getFluidState(firstWater).isEmpty() && world.getFluidState(otherWater).isEmpty(), "通知前に水を除去");
                         ctx.assertTrue(get(world, pos, side).sourceBlock() == Blocks.WET_SPONGE
                                 && get(world, pos, side.getOpposite()).sourceBlock() == (second ? Blocks.WET_SPONGE : Blocks.SPONGE), "通知時の両側");
                     })) {
                    update(world, pos);
                    update(world, pos);
                    int count = first ? 1 : 0;
                    ctx.assertTrue(probe.dirty == count && probe.listeners == count && probe.neighbors == count
                            && probe.absorbSounds == count && water.writes == count, "吸水回数 " + side + "/" + mode);
                    ctx.assertTrue(events.equals(!first ? List.of() : second ? List.of(GameEvent.BLOCK_CHANGE, GameEvent.BLOCK_CHANGE)
                            : List.of(GameEvent.BLOCK_CHANGE)), "ハーフごとの効果 " + events);
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void spongeDistanceCountAndPlants(TestContext ctx) {
        var world = ctx.getWorld();
        // 通常ブロックと同じ球で、消えた各水セルの座標まで比較する。
        var pos = ctx.getAbsolutePos(POS.up(24));
        var vanilla = pos.up(20);
        // 最初の接点を東の1セルに揃える。
        for (var origin : List.of(pos, vanilla)) {
            quiet(world, origin, Blocks.AIR);
            for (var at : BlockPos.iterate(origin.add(-4, -4, -4), origin.add(4, 4, 4))) {
                if (!at.equals(origin)) quiet(world, at, Blocks.WATER);
            }
            for (var dir : Direction.values()) if (dir != Direction.EAST) quiet(world, origin.offset(dir), Blocks.STONE);
        }
        quiet(world, vanilla, Blocks.SPONGE);
        world.setBlockState(pos, half(Blocks.SPONGE, Direction.EAST), Block.FORCE_STATE);
        int removed = 0;
        for (var at : BlockPos.iterate(pos.add(-4, -4, -4), pos.add(4, 4, 4))) {
            if (at.equals(pos)) continue;
            var control = vanilla.add(at.subtract(pos));
            ctx.assertTrue(world.getBlockState(at) == world.getBlockState(control), "バニラの吸水範囲 " + at);
            if (world.getBlockState(at).isAir()) removed++;
        }
        ctx.assertTrue(removed == 64, "1ハーフの上限 " + removed);

        var line = pos.up(40);
        for (int i = 1; i <= 7; i++) quiet(world, line.east(i), Blocks.WATER);
        world.setBlockState(line.east(2), Blocks.WATER.getDefaultState().with(FluidBlock.LEVEL, 3), Block.FORCE_STATE);
        world.setBlockState(line.east(3), Blocks.OAK_SLAB.getDefaultState().with(Properties.WATERLOGGED, true), Block.FORCE_STATE);
        quiet(world, line.east(4), Blocks.KELP);
        quiet(world, line.east(5), Blocks.SEAGRASS);
        quiet(world, line.east(6), Blocks.BUBBLE_COLUMN);
        world.setBlockState(line, half(Blocks.SPONGE, Direction.EAST), Block.FORCE_STATE);
        for (int i = 1; i <= 6; i++) ctx.assertTrue(world.getFluidState(line.east(i)).isEmpty(), "距離 " + i);
        ctx.assertTrue(world.getFluidState(line.east(7)).isIn(FluidTags.WATER) && world.getBlockState(line.east(3)).isOf(Blocks.OAK_SLAB),
                "距離7と水没ブロックを保持");
        var drops = world.getEntitiesByClass(ItemEntity.class, new Box(line.east(4)).expand(2), e -> true);
        ctx.assertTrue(drops.stream().filter(e -> e.getStack().isOf(Items.KELP)).mapToInt(e -> e.getStack().getCount()).sum() == 1
                && drops.stream().noneMatch(e -> e.getStack().isOf(Items.SEAGRASS)), "昆布と海草のドロップ");
        for (var origin : List.of(pos, vanilla)) {
            for (var at : BlockPos.iterate(origin.add(-4, -4, -4), origin.add(4, 4, 4))) quiet(world, at, Blocks.AIR);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void heldWaterAndShieldedFaces(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        for (var side : Direction.values()) {
            var sponge = half(Blocks.SPONGE, side);
            quiet(world, pos, Blocks.AIR);
            world.setBlockState(pos, sponge.with(Properties.WATERLOGGED, true));
            ctx.assertTrue(world.getBlockState(pos) == half(Blocks.WET_SPONGE, side), "設置時の水没を吸収 " + side);
            world.setBlockState(pos, sponge);
            ((Waterloggable)sponge.getBlock()).tryFillWithFluid(world, pos, sponge, Fluids.WATER.getStill(false));
            ctx.assertTrue(world.getBlockState(pos) == half(Blocks.WET_SPONGE, side), "バケツの水没を吸収 " + side);
            for (Direction water : Direction.values()) {
                world.setBlockState(pos, sponge, Block.FORCE_STATE);
                world.setBlockState(pos.offset(water), Blocks.WATER.getDefaultState());
                var expected = water == side.getOpposite() ? Blocks.SPONGE : Blocks.WET_SPONGE;
                ctx.assertTrue(world.getBlockState(pos) == half(expected, side), "単体の接触面 " + side + water);
                quiet(world, pos.offset(water), Blocks.AIR);
                var other = partner(side);
                pair(world, pos, side, sponge, other);
                world.setBlockState(pos.offset(water), Blocks.WATER.getDefaultState());
                ctx.assertTrue(get(world, pos, side).sourceBlock() == (water == side.getOpposite() ? Blocks.SPONGE : Blocks.WET_SPONGE)
                        && get(world, pos, side.getOpposite()).state() == other, "相方・面 " + side + water);
                quiet(world, pos.offset(water), Blocks.AIR);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void wetPlacementInBothDimensions(TestContext ctx) {
        for (var world : List.of(ctx.getWorld(), ctx.getWorld().getServer().getWorld(World.NETHER))) {
            var pos = ctx.getAbsolutePos(POS).up(80);
            boolean hot = world.getDimension().ultrawarm();
            Block want = hot ? Blocks.SPONGE : Blocks.WET_SPONGE;
            for (var side : Direction.values()) {
                quiet(world, pos, Blocks.AIR);
                try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                    world.setBlockState(pos, half(Blocks.WET_SPONGE, side));
                    ctx.assertTrue(world.getBlockState(pos) == half(want, side) && probe.drySounds == (hot ? 1 : 0)
                            && probe.dryEffects == probe.drySounds, "単体の乾燥 " + side + hot);
                }
                for (var other : List.of(partner(side), half(Blocks.WET_SPONGE, side.getOpposite()))) {
                    pair(world, pos, side, half(Blocks.STONE, side), other);
                    try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                        ComponentMutations.replaceComponent(world, get(world, pos, side), Blocks.WET_SPONGE, MutationCause.natural());
                        update(world, pos);
                        ctx.assertTrue(get(world, pos, side).sourceBlock() == want && get(world, pos, side.getOpposite()).state() == other
                                && probe.drySounds == (hot ? 1 : 0) && probe.dryEffects == probe.drySounds, "置換側だけ乾燥 " + side + hot);
                    }
                }
            }
            pair(world, pos, Direction.EAST, half(Blocks.DIRT, Direction.EAST), half(Blocks.DIRT, Direction.WEST));
            var replacements = ComponentLookup.resolve(world, pos).orElseThrow().components().stream()
                    .map(ref -> new ComponentReplacement(ref, Blocks.WET_SPONGE)).toList();
            try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                ComponentMutations.replaceComponents(world, pos, replacements, MutationCause.natural());
                ctx.assertTrue(probe.drySounds == (hot ? 1 : 0) && probe.dryEffects == probe.drySounds
                        && ComponentLookup.resolve(world, pos).orElseThrow().components().stream().allMatch(r -> r.sourceBlock() == want),
                        "両側の乾燥効果は1回");
            }
            quiet(world, pos, Blocks.AIR);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic", tickLimit = 140)
    public void scheduledCoralFacesAndColors(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(POS.up(120));
        int index = 0;
        for (var side : Direction.values()) {
            for (var dir : Direction.values()) {
                int color = index % LIVE.size();
                var pos = base.add(5 * (index % 3), 5 * (index / 3), 0);
                for (Direction around : Direction.values()) {
                    var wall = pos.offset(dir).offset(around);
                    if (!wall.equals(pos)) quiet(world, wall, Blocks.STONE);
                }
                index++;
                pair(world, pos, side, half(LIVE.get(color), side), partner(side));
                world.setBlockState(pos.offset(dir), Blocks.WATER.getDefaultState(), Block.FORCE_STATE);
                update(world, pos);
                // 流体がほかの面に回り込まない固定の水没ブロック。
                world.setBlockState(pos.offset(dir), Blocks.OAK_SLAB.getDefaultState().with(Properties.WATERLOGGED, true), Block.FORCE_STATE);
                boolean dies = dir == side.getOpposite();
                ctx.waitAndRun(59, () -> ctx.assertTrue(get(world, pos, side).sourceBlock() == LIVE.get(color), "早すぎる死滅 " + side + dir));
                ctx.waitAndRun(101, () -> ctx.assertTrue(get(world, pos, side).sourceBlock() == (dies ? DEAD.get(color) : LIVE.get(color))
                        && get(world, pos, side.getOpposite()).state() == partner(side), "色・接触面・相方 " + side + dir + " " + get(world, pos, side).state() + get(world, pos, side.getOpposite()).state()));
            }
        }
        ctx.waitAndRun(102, ctx::complete);
    }
    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void disjointPoolsHaveIndependentBudgets(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(160));
        for (int y = -3; y <= 3; y++) {
            if (y == 0) continue;
            for (var at : BlockPos.iterate(pos.add(-5, y, -5), pos.add(5, y, 5))) quiet(world, at, Blocks.WATER);
        }
        pair(world, pos, Direction.UP, half(Blocks.SPONGE, Direction.UP), half(Blocks.SPONGE, Direction.DOWN));
        update(world, pos);
        for (int sign : List.of(1, -1)) {
            int drained = 0;
            for (int d = 1; d <= 3; d++) {
                for (var at : BlockPos.iterate(pos.add(-5, sign * d, -5), pos.add(5, sign * d, 5))) {
                    if (world.getBlockState(at).isAir()) drained++;
                }
            }
            ctx.assertTrue(drained == 64, "独立した水槽の吸水数 " + sign + "/" + drained);
        }
        for (var at : BlockPos.iterate(pos.add(-5, -3, -5), pos.add(5, 3, 5))) quiet(world, at, Blocks.AIR);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic", tickLimit = 130)
    public void coralRechecksWaterAtDeadline(TestContext ctx) {
        var world = ctx.getWorld();
        var base = ctx.getAbsolutePos(POS.up(175));
        for (Direction side : Direction.values()) {
            var at = base.up(3 * side.ordinal());
            for (var face : Direction.values()) quiet(world, at.offset(face), Blocks.STONE);
            var state = half(Blocks.BRAIN_CORAL_BLOCK, side).with(Properties.WATERLOGGED, true);
            world.setBlockState(at, state);
            ctx.assertFalse(world.getBlockTickScheduler().isQueued(at, state.getBlock()), "水没した単体の初期予約");
            ((Waterloggable)state.getBlock()).tryDrainFluid(null, world, at, state);
            ctx.assertTrue(world.getBlockTickScheduler().isQueued(at, state.getBlock()), "排水後の予約");
            boolean restore = side.getDirection() == Direction.AxisDirection.POSITIVE;
            if (restore) ((Waterloggable)state.getBlock()).tryFillWithFluid(world, at, world.getBlockState(at), Fluids.WATER.getStill(false));
            ctx.waitAndRun(101, () -> ctx.assertTrue(world.getBlockState(at) == (restore ? state : half(Blocks.DEAD_BRAIN_CORAL_BLOCK, side)),
                    "単体の期限と水没 " + side + world.getBlockState(at)));
        }
        var at = base.north(3);
        var cover = at.up();
        var dry = half(Blocks.BUBBLE_CORAL_BLOCK, Direction.NORTH);
        pair(world, at, Direction.NORTH, dry, half(Blocks.DIRT_PATH, Direction.SOUTH));
        world.setBlockState(cover, Blocks.STONE.getDefaultState());
        var rescued = base.south(3);
        pair(world, rescued, Direction.UP, half(Blocks.FIRE_CORAL_BLOCK, Direction.UP), half(Blocks.HORN_CORAL_BLOCK, Direction.DOWN));
        update(world, rescued);
        // 下側だけを救い、予定時刻に両側を再判定する。
        world.setBlockState(rescued.down(), Blocks.OAK_SLAB.getDefaultState().with(Properties.WATERLOGGED, true), Block.FORCE_STATE);
        ctx.waitAndRun(3, () -> ctx.assertTrue(get(world, at, Direction.NORTH).state() == dry
                && get(world, at, Direction.SOUTH).sourceBlock() == Blocks.DIRT, "道の tick でサンゴが死んだ"));
        ctx.waitAndRun(101, () -> ctx.assertTrue(get(world, at, Direction.NORTH).sourceBlock() == Blocks.DEAD_BUBBLE_CORAL_BLOCK
                && get(world, rescued, Direction.UP).sourceBlock() == Blocks.DEAD_FIRE_CORAL_BLOCK
                && get(world, rescued, Direction.DOWN).sourceBlock() == Blocks.HORN_CORAL_BLOCK, "予約の再判定"));
        ctx.waitAndRun(102, ctx::complete);
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void reloadOnlyResumesScheduledCoral(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.east(2048)));
        var scheduled = chunk.getBlockPos(4, 120, 4);
        var untouched = scheduled.east(5);
        var soaked = scheduled.south(5);
        var passive = scheduled.east(5).south(5);
        pair(world, scheduled, Direction.SOUTH, half(Blocks.TUBE_CORAL_BLOCK, Direction.SOUTH), partner(Direction.SOUTH));
        update(world, scheduled);
        var tickKey = ModBlocks.DEAD_TUBE_CORAL_VERTICAL_SLAB;
        var ticks = (ChunkTickScheduler<Block>)world.getWorldChunk(scheduled).getBlockTickScheduler();
        long delay = ticks.getQueueAsStream().filter(t -> t.pos().equals(scheduled) && t.type() == tickKey)
                .findFirst().orElseThrow().triggerTick() - world.getTime();
        ctx.assertTrue(delay >= 60 && delay <= 99, "バニラの遅延 " + delay);
        pair(world, untouched, Direction.UP, half(Blocks.BRAIN_CORAL_BLOCK, Direction.UP), partner(Direction.UP));
        pair(world, passive, Direction.WEST, half(Blocks.SPONGE, Direction.WEST), partner(Direction.WEST));
        world.setBlockState(passive.west(), Blocks.OAK_SLAB.getDefaultState().with(Properties.WATERLOGGED, true), Block.FORCE_STATE);
        pair(world, soaked, Direction.DOWN, half(Blocks.SPONGE, Direction.DOWN), partner(Direction.DOWN));
        world.setBlockState(soaked.down(), Blocks.WATER.getDefaultState());
        var original = world.getBlockEntity(scheduled);
        var probe = new ReplacementProbe(world, scheduled, () -> {});
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(scheduled), "実アンロード待ち");
        }).createAndAddReported(() -> {
            world.setChunkForced(chunk.x, chunk.z, true);
            ctx.assertTrue(world.getBlockEntity(scheduled) != original && world.getBlockTickScheduler().isQueued(scheduled, tickKey), "保存済みの予約");
        }).createAndAdd(() -> {
            ctx.assertTrue(ComponentLookup.resolve(world, scheduled).isPresent()
                    && get(world, scheduled, Direction.SOUTH).sourceBlock() == Blocks.DEAD_TUBE_CORAL_BLOCK, "再読込後の期限待ち");
        }).createAndAddReported(() -> {
            try (probe) {
                ctx.assertTrue(get(world, untouched, Direction.UP).sourceBlock() == Blocks.BRAIN_CORAL_BLOCK
                        && !world.getBlockTickScheduler().isQueued(untouched, ModBlocks.DEAD_TUBE_CORAL_SLAB), "ロードだけで死滅を予約した");
                ctx.assertTrue(get(world, soaked, Direction.DOWN).sourceBlock() == Blocks.WET_SPONGE
                        && get(world, soaked, Direction.UP).state() == partner(Direction.DOWN), "吸水後の素材と相方の保存");
                ctx.assertTrue(get(world, passive, Direction.WEST).sourceBlock() == Blocks.SPONGE
                        && world.getFluidState(passive.west()).isIn(FluidTags.WATER), "ロードだけで吸水した");
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void neighborUpdateAtUnloadedEdge(TestContext ctx) {
        var world = ctx.getWorld();
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.north(2048)));
        var pos = chunk.getBlockPos(14, 140, 8);
        var east = pos.east(2);
        world.getWorldChunk(pos);
        // 起点の通常通知は同じチャンク内、水の除去通知は東隣に届く。
        pair(world, pos, Direction.EAST, half(Blocks.SPONGE, Direction.EAST), half(Blocks.FIRE_CORAL_BLOCK, Direction.WEST));
        quiet(world, pos.east(), Blocks.WATER);
        try (var probe = new ReplacementProbe(world, east, () -> {})) {
            ctx.assertFalse(world.isChunkLoaded(east), "東隣は未ロード");
            update(world, pos);
            ctx.assertTrue(probe.chunkLoads == 0 && !world.isChunkLoaded(east)
                    && get(world, pos, Direction.EAST).sourceBlock() == Blocks.SPONGE, "隣更新で境界をロードした");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic", tickLimit = SlabeeTestUtil.CHUNK_RELOAD_TICKS)
    public void netherStackAndReload(TestContext ctx) {
        var world = ctx.getWorld().getServer().getWorld(World.NETHER);
        var chunk = new ChunkPos(ctx.getAbsolutePos(POS.south(2048)));
        var pos = chunk.getBlockPos(7, 180, 7);
        // 既存建築の濡れた単体を残し、その上へ実際のアイテム経路で重ねる。
        AquaticComponents.installRemaining(world, pos, half(Blocks.WET_SPONGE, Direction.DOWN));
        var item = new ItemStack(ModBlocks.WET_SPONGE_SLAB);
        var probe = new ReplacementProbe(world, pos, () -> {});
        var hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
        var placement = new ItemUsageContext(world, null, Hand.MAIN_HAND, item, hit) {};
        ctx.assertTrue(item.useOnBlock(placement).isAccepted(), "ネザーでの重ね置き");
        ctx.assertTrue(get(world, pos, Direction.UP).sourceBlock() == Blocks.SPONGE
                && get(world, pos, Direction.DOWN).sourceBlock() == Blocks.WET_SPONGE
                && probe.dryEffects == 1 && probe.drySounds == 1, "追加した側だけ乾燥");
        var original = world.getBlockEntity(pos);
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(probe.chunkUnloads > 0 && !world.isChunkLoaded(pos), "ネザーのアンロード待ち");
        }).createAndAddReported(() -> {
            world.setChunkForced(chunk.x, chunk.z, true);
            ctx.assertTrue(world.getBlockEntity(pos) != original, "保存済み BE を再読込");
        }).createAndAdd(() -> {
            ctx.assertTrue(ComponentLookup.resolve(world, pos).isPresent(), "ネザーの再読込待ち");
        }).createAndAddReported(() -> {
            try (probe) {
                ctx.assertTrue(world.getBlockEntity(pos) != original && get(world, pos, Direction.UP).sourceBlock() == Blocks.SPONGE
                        && get(world, pos, Direction.DOWN).sourceBlock() == Blocks.WET_SPONGE
                        && probe.dryEffects == 1 && probe.drySounds == 1, "再読込で相方が乾いた");
            } finally {
                world.setChunkForced(chunk.x, chunk.z, false);
            }
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void failedWettingLeavesWaterAlone(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(9));
        var sponge = half(Blocks.SPONGE, Direction.NORTH);
        world.setBlockState(pos, sponge);
        quiet(world, pos.north(), Blocks.WATER);
        try (var failed = new ReplacementProbe(world, pos, () -> {});
             var water = new ReplacementProbe(world, pos.north(), () -> {})) {
            failed.rejectWrite = true;
            update(world, pos);
            ctx.assertTrue(world.getBlockState(pos) == sponge && world.getFluidState(pos.north()).isIn(FluidTags.WATER)
                    && water.writes == 0 && failed.absorbSounds == 0 && failed.listeners == 0, "置換失敗で水や効果が変わった");
            failed.rejectWrite = false;
            update(world, pos);
            ctx.assertTrue(world.getBlockState(pos) == half(Blocks.WET_SPONGE, Direction.NORTH)
                    && water.writes == 1 && failed.absorbSounds == 1, "次の隣更新で再試行");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void coralBatchKeepsColorsAndPublishesOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var events = SlabeeTestUtil.listen(ctx, POS);
        for (var side : Direction.values()) {
            for (int i = 0; i < LIVE.size(); i++) {
                int other = (i + 1) % LIVE.size();
                pair(world, pos, side, half(LIVE.get(i), side), half(LIVE.get(other), side.getOpposite()));
                events.clear();
                try (var probe = new ReplacementProbe(world, pos, () -> {})) {
                    var block = (AbstractDoubleSlabBlock)world.getBlockState(pos).getBlock();
                    block.scheduledCoralTick(world, pos);
                    ctx.assertTrue(get(world, pos, side).state() == half(DEAD.get(i), side)
                            && get(world, pos, side.getOpposite()).state() == half(DEAD.get(other), side.getOpposite())
                            && probe.dirty == 1 && probe.listeners == 1 && probe.neighbors == 1
                            && events.equals(List.of(GameEvent.BLOCK_CHANGE, GameEvent.BLOCK_CHANGE)), "2色を一緒に死滅 " + side + i);
                }
                var single = half(LIVE.get(i), side);
                world.setBlockState(pos, single, Block.FORCE_STATE);
                single.scheduledTick(world, pos, net.minecraft.util.math.random.Random.create(8));
                ctx.assertTrue(world.getBlockState(pos) == half(DEAD.get(i), side), "単体の色と向き " + side + i);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, batchId = "aquatic")
    public void tallSeagrassAndKelpMatchVanilla(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS.up(80));
        for (boolean vanilla : List.of(false, true)) {
            var origin = vanilla ? pos.up(12) : pos;
            var kelp = origin.east();
            var grass = origin.west();
            quiet(world, kelp.down(), Blocks.STONE);
            quiet(world, grass.down(), Blocks.STONE);
            quiet(world, kelp, Blocks.KELP_PLANT);
            quiet(world, kelp.up(), Blocks.KELP);
            world.setBlockState(grass, Blocks.TALL_SEAGRASS.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), Block.FORCE_STATE);
            world.setBlockState(grass.up(), Blocks.TALL_SEAGRASS.getDefaultState().with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), Block.FORCE_STATE);
            world.setBlockState(origin, vanilla ? Blocks.SPONGE.getDefaultState() : half(Blocks.SPONGE, Direction.UP), Block.FORCE_STATE);
            for (var water : List.of(kelp, kelp.up(), grass, grass.up())) ctx.assertTrue(world.getBlockState(water).isAir(), "水草の上下を吸水 " + water);
            var drops = world.getEntitiesByClass(ItemEntity.class, new Box(origin).expand(3), e -> true);
            ctx.assertTrue(drops.stream().allMatch(e -> e.getStack().isOf(Items.KELP))
                    && drops.stream().mapToInt(e -> e.getStack().getCount()).sum() == 2, "上下の昆布のドロップ " + vanilla + drops);
        }
        ctx.complete();
    }

}
