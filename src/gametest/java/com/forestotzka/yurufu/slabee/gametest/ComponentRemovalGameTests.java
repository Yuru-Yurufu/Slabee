package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.SnowySlabBlock;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.ComponentContainer;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.ComponentRef;
import com.forestotzka.yurufu.slabee.component.ContainerKind;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import com.forestotzka.yurufu.slabee.component.MutationResult;
import com.forestotzka.yurufu.slabee.component.MutationResult.Outcome;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.ChunkSerializer;
import net.minecraft.world.GameMode;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.storage.StorageKey;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.event.PositionSource;
import net.minecraft.world.event.BlockPositionSource;
import net.minecraft.world.event.listener.GameEventListener;

import java.util.ArrayList;
import java.util.List;

import static com.forestotzka.yurufu.slabee.gametest.ComponentRefGameTests.placeVerticalDouble;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

/**
 * beta.4 Stage 4：ハーフを取り除く操作（{@link ComponentMutations}）と {@link MutationResult}。
 * 全スロット・軸、水あり・なしの単体、理由ごとのドロップと BLOCK_DESTROY の数、Block Entity が残らないこと、保存。
 */
public class ComponentRemovalGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    // ---- 単体化（全スロット・軸） ----

    /** 横・縦X・縦Z の両スロットを取り除くと、相方が元のスロットの TYPE／FACING を持つ単体になる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleizeEverySlotAndAxis(TestContext context) {
        int x = 0;
        for (ComponentLocation removed : new ComponentLocation[]{ComponentLocation.POSITIVE, ComponentLocation.NEGATIVE}) {
            boolean removePositive = removed == ComponentLocation.POSITIVE;

            BlockPos h = new BlockPos(x, 1, 0);
            placeDouble(context, h, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
            expectSingleized(context, h, removed, removePositive
                    ? Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM)
                    : Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP), ContainerKind.SLAB);

            BlockPos vx = new BlockPos(x, 1, 2);
            placeVerticalDouble(context, vx, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.X);
            expectSingleized(context, vx, removed, removePositive
                    ? ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.WEST)
                    : ModBlocks.OAK_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST), ContainerKind.VERTICAL_SLAB);

            BlockPos vz = new BlockPos(x, 1, 4);
            placeVerticalDouble(context, vz, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.Z);
            expectSingleized(context, vz, removed, removePositive
                    ? ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH)
                    : ModBlocks.OAK_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.SOUTH), ContainerKind.VERTICAL_SLAB);
            x += 2;
        }
        context.complete();
    }

    /** 同じ素材のダブルハーフでも、片側だけが消えて単体になる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleizeSameMaterial(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.STONE_SLAB);
        expectSingleized(context, POS, ComponentLocation.NEGATIVE,
                Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP), ContainerKind.SLAB);
        context.complete();
    }

    /** 残った側の周りから決まる状態（SNOWY）は計算し直す。上に雪ブロックがあれば草のハーフは SNOWY=true になる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleizeRecalculatesSnowy(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, ModBlocks.GRASS_SLAB);
        // 雪の層は下のハーフの上に残れないので、消えない雪ブロックを使う
        context.setBlockState(POS.up(), Blocks.SNOW_BLOCK.getDefaultState());
        MutationResult result = remove(context, POS, ComponentLocation.POSITIVE, MutationCause.natural());

        BlockState expected = ModBlocks.GRASS_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM).with(SnowySlabBlock.SNOWY, true);
        expect(context, result.outcome() == Outcome.SINGLEIZED, "結果", result);
        expectState(context, POS, expected);
        context.complete();
    }

    // ---- 単体を取り除く ----

    /** 水なしの単体（横・縦）は空気になる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void removeDrySingle(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        context.setBlockState(POS.east(2), ModBlocks.OAK_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH));
        for (BlockPos rel : new BlockPos[]{POS, POS.east(2)}) {
            MutationResult result = remove(context, rel, ComponentLocation.SINGLE, MutationCause.natural());
            expect(context, result.outcome() == Outcome.CELL_CLEARED, "結果", result);
            expect(context, result.remaining() == null && result.removed().size() == 1, "取り除いたハーフ", result);
            expect(context, result.finalState().isAir() && result.finalFluid().isEmpty(), "最後の状態", result.finalState());
            expectState(context, rel, Blocks.AIR.getDefaultState());
        }
        context.complete();
    }

    /** 水入りの単体（横・縦）は、バニラの破壊と同じく水源に戻る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void removeWaterloggedSingle(TestContext context) {
        context.setBlockState(POS, Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM).with(Properties.WATERLOGGED, true));
        context.setBlockState(POS.east(2), ModBlocks.STONE_VERTICAL_SLAB.getDefaultState()
                .with(VerticalSlabBlock.FACING, Direction.EAST).with(Properties.WATERLOGGED, true));
        for (BlockPos rel : new BlockPos[]{POS, POS.east(2)}) {
            MutationResult result = remove(context, rel, ComponentLocation.SINGLE, MutationCause.natural());
            expect(context, result.outcome() == Outcome.FLUID_RESTORED, "結果", result);
            expect(context, result.finalFluid().getFluid() == Fluids.WATER && result.finalFluid().isStill(), "戻った液体", result.finalFluid());
            expectState(context, rel, Blocks.WATER.getDefaultState());
        }
        context.complete();
    }

    /** ダブルハーフは水を持たないので、近くに水があっても単体化した側は水なしになる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleizedIsNotWaterlogged(TestContext context) {
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        context.setBlockState(POS.east(), Blocks.WATER.getDefaultState());
        MutationResult result = remove(context, POS, ComponentLocation.POSITIVE, MutationCause.natural());
        expect(context, !result.finalState().get(Properties.WATERLOGGED), "単体化した側が水入りになった", result.finalState());
        context.complete();
    }

    // ---- 理由ごとのドロップと効果 ----

    /** サバイバルだけが、取り除いたハーフ1つ分をドロップする。BLOCK_DESTROY はプレイヤーの破壊だけ、1回 */
    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 100)
    public void causesSelectLootAndEffects(TestContext context) {
        PlayerEntity survival = context.createMockPlayer(GameMode.SURVIVAL);
        PlayerEntity creative = context.createMockPlayer(GameMode.CREATIVE);
        record Case(MutationCause cause, int drops, int destroyEvents) {}
        List<Case> cases = List.of(
                new Case(MutationCause.survivalBreak(survival, ItemStack.EMPTY), 1, 1),
                new Case(MutationCause.playerBreak(creative, new ItemStack(Items.DIAMOND_AXE)), 0, 1),
                new Case(MutationCause.natural(), 0, 0),
                new Case(MutationCause.combustion(), 0, 0),
                new Case(MutationCause.fallingTransfer(), 0, 0));

        int x = 0;
        for (Case c : cases) {
            BlockPos rel = new BlockPos(x, 1, 1);
            placeDouble(context, rel, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
            List<RegistryEntry<GameEvent>> events = listen(context, rel);

            MutationResult result = remove(context, rel, ComponentLocation.POSITIVE, c.cause());

            expect(context, result.outcome() == Outcome.SINGLEIZED && result.cause() == c.cause(), c.cause().kind() + " 結果", result);
            expect(context, countStacks(result.drops(), Items.OAK_SLAB) == c.drops() && result.drops().size() == c.drops(),
                    c.cause().kind() + " ドロップ", result.drops());
            expect(context, itemCount(context, rel) == c.drops(), c.cause().kind() + " 落ちたアイテム", itemCount(context, rel));
            expect(context, countEvent(events, GameEvent.BLOCK_DESTROY) == c.destroyEvents(), c.cause().kind() + " BLOCK_DESTROY", events);
            x += 2;
        }
        context.complete();
    }

    /** ドロップは取り除いたハーフの範囲の中に出る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void dropsSpawnInRemovedSlot(TestContext context) {
        PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        remove(context, POS, ComponentLocation.POSITIVE, MutationCause.survivalBreak(player, ItemStack.EMPTY));
        List<ItemEntity> items = items(context, POS);
        expect(context, items.size() == 1, "アイテムの数", items);
        double localY = items.get(0).getY() - context.getAbsolutePos(POS).getY() + items.get(0).getHeight() / 2.0;
        expect(context, localY >= 0.5 && localY <= 1.0, "上のスロットから出ていない", localY);
        context.complete();
    }

    /** セル全体を取り除くと、1回の書き込みで空気になり、ハーフごとにドロップと BLOCK_DESTROY が1回ずつ出る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void removeAllDropsEachComponentOnce(TestContext context) {
        PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        List<RegistryEntry<GameEvent>> events = listen(context, POS);

        MutationResult result = ComponentMutations.removeAll(context.getWorld(), context.getAbsolutePos(POS),
                MutationCause.survivalBreak(player, new ItemStack(Items.DIAMOND_PICKAXE)));

        expect(context, result.outcome() == Outcome.CELL_CLEARED && result.removed().size() == 2, "結果", result);
        expect(context, countStacks(result.drops(), Items.OAK_SLAB) == 1 && countStacks(result.drops(), Items.STONE_SLAB) == 1
                && result.drops().size() == 2, "ドロップ", result.drops());
        expect(context, itemCount(context, POS) == 2, "落ちたアイテム", itemCount(context, POS));
        expect(context, countEvent(events, GameEvent.BLOCK_DESTROY) == 2, "BLOCK_DESTROY", events);
        expectState(context, POS, Blocks.AIR.getDefaultState());
        expect(context, context.getWorld().getBlockEntity(context.getAbsolutePos(POS)) == null, "Block Entity が残った", POS);
        context.complete();
    }

    // ---- 何もしない場合 ----

    /** 参照を取った後にセルが変わっていたら、何もせず NO_CHANGE を返す（ドロップ・効果なし） */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void staleReferenceIsNoChange(TestContext context) {
        PlayerEntity player = context.createMockPlayer(GameMode.SURVIVAL);
        placeDouble(context, POS, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        ComponentRef stale = ref(context, POS, ComponentLocation.POSITIVE);
        placeDouble(context, POS, Blocks.BIRCH_SLAB, Blocks.STONE_SLAB);
        List<RegistryEntry<GameEvent>> events = listen(context, POS);

        MutationResult result = ComponentMutations.removeComponent(context.getWorld(), stale, MutationCause.survivalBreak(player, ItemStack.EMPTY));

        expect(context, result.outcome() == Outcome.NO_CHANGE && !result.changed(), "結果", result);
        expect(context, result.removed().isEmpty() && result.drops().isEmpty(), "取り除いたもの", result);
        expect(context, itemCount(context, POS) == 0 && events.isEmpty(), "効果が出た", events);
        expect(context, ComponentLookup.resolve(context.getWorld(), context.getAbsolutePos(POS)).orElseThrow().components().size() == 2,
                "ダブルハーフが変わった", context.getBlockState(POS));

        context.setBlockState(POS.east(2), Blocks.STONE.getDefaultState());
        ComponentRef single = new ComponentRef(context.getAbsolutePos(POS.east(2)), ContainerKind.SLAB, ComponentLocation.SINGLE,
                Direction.Axis.Y, Direction.DOWN, Blocks.STONE_SLAB.getDefaultState());
        expect(context, ComponentMutations.removeComponent(context.getWorld(), single, MutationCause.natural()).outcome() == Outcome.NO_CHANGE,
                "ハーフでないセル", context.getBlockState(POS.east(2)));
        context.complete();
    }

    // ---- 保存 ----

    /** 単体化したセルを保存して読み直しても、単体のハーフのままで、Block Entity の保存データがない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleizedSurvivesSaveAndReload(TestContext context) {
        placeVerticalDouble(context, POS, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB, VerticalSlabAxis.Z);
        MutationResult result = remove(context, POS, ComponentLocation.NEGATIVE, MutationCause.natural());

        ServerWorld world = context.getWorld();
        BlockPos abs = context.getAbsolutePos(POS);
        WorldChunk chunk = world.getWorldChunk(abs);
        NbtCompound saved = ChunkSerializer.serialize(world, chunk);
        ProtoChunk reloaded = ChunkSerializer.deserialize(world, world.getPointOfInterestStorage(),
                new StorageKey("slabee_gametest", world.getRegistryKey(), "chunk"), new ChunkPos(abs), saved);

        expect(context, reloaded.getBlockState(abs).equals(result.finalState()), "読み直した状態", reloaded.getBlockState(abs));
        expect(context, reloaded.getBlockEntityNbt(abs) == null, "Block Entity の保存データが残った", reloaded.getBlockEntityNbt(abs));
        context.complete();
    }

    // ---- 補助 ----

    private static void expectSingleized(TestContext context, BlockPos rel, ComponentLocation removed, BlockState expected, ContainerKind kind) {
        ComponentRef target = ref(context, rel, removed);
        ComponentRef partner = ref(context, rel, removed.partner());
        MutationResult result = remove(context, rel, removed, MutationCause.natural());

        String where = rel + " " + removed;
        expect(context, result.outcome() == Outcome.SINGLEIZED, where + " 結果", result);
        expect(context, result.removed().equals(List.of(target)), where + " 取り除いたハーフ", result.removed());
        expect(context, result.finalState().equals(expected), where + " 最後の状態 期待=" + expected, result.finalState());
        expectState(context, rel, expected);
        expect(context, context.getWorld().getBlockEntity(context.getAbsolutePos(rel)) == null, where + " Block Entity が残った", rel);

        ComponentRef remaining = result.remaining();
        ComponentRef reread = ComponentLookup.resolve(context.getWorld(), context.getAbsolutePos(rel)).orElseThrow().single();
        expect(context, remaining != null && remaining.equals(reread), where + " 残ったハーフの参照", remaining);
        expect(context, remaining.kind() == kind && remaining.side() == partner.side() && remaining.block() == partner.block(),
                where + " 残ったハーフ", remaining);
    }

    private static ComponentRef ref(TestContext context, BlockPos rel, ComponentLocation location) {
        return ComponentLookup.get(context.getWorld(), context.getAbsolutePos(rel), location)
                .orElseThrow(() -> new GameTestException(location + " が読めない: " + context.getBlockState(rel)));
    }

    private static MutationResult remove(TestContext context, BlockPos rel, ComponentLocation location, MutationCause cause) {
        return ComponentMutations.removeComponent(context.getWorld(), ref(context, rel, location), cause);
    }

    private static List<ItemEntity> items(TestContext context, BlockPos rel) {
        Box box = new Box(context.getAbsolutePos(rel)).expand(0.5);
        return context.getWorld().getEntitiesByClass(ItemEntity.class, box, e -> true);
    }

    private static int itemCount(TestContext context, BlockPos rel) {
        return items(context, rel).stream().mapToInt(e -> e.getStack().getCount()).sum();
    }

    private static int countStacks(List<ItemStack> stacks, net.minecraft.item.Item item) {
        return stacks.stream().filter(s -> s.isOf(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static int countEvent(List<RegistryEntry<GameEvent>> events, RegistryEntry<GameEvent> event) {
        return (int) events.stream().filter(e -> e.equals(event)).count();
    }

    /** {@code rel} のセルで出たゲームイベントを記録する（ほかのセルのイベントは数えない） */
    private static List<RegistryEntry<GameEvent>> listen(TestContext context, BlockPos rel) {
        BlockPos abs = context.getAbsolutePos(rel);
        List<RegistryEntry<GameEvent>> events = new ArrayList<>();
        GameEventListener listener = new GameEventListener() {
            @Override
            public PositionSource getPositionSource() {
                return new BlockPositionSource(abs);
            }

            @Override
            public int getRange() {
                return 1;
            }

            @Override
            public boolean listen(ServerWorld world, RegistryEntry<GameEvent> event, GameEvent.Emitter emitter, Vec3d emitterPos) {
                if (BlockPos.ofFloored(emitterPos).equals(abs)) {
                    events.add(event);
                }
                return false;
            }
        };
        WorldChunk chunk = context.getWorld().getWorldChunk(abs);
        chunk.getGameEventDispatcher(abs.getY() >> 4).addListener(listener);
        return events;
    }

    private static void expect(TestContext context, boolean condition, String what, Object actual) {
        context.assertTrue(condition, what + "：実際=" + actual);
    }
}
