package com.forestotzka.yurufu.slabee.gametest;

import com.mojang.authlib.GameProfile;
import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.ComponentGeometry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.network.ClientConnection;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.world.GameMode;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.event.BlockPositionSource;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.event.PositionSource;
import net.minecraft.world.event.listener.GameEventListener;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * テスト共通の操作。実際のプレイヤー操作と同じ経路（アイテムをブロックに使う）でブロックを置く。
 */
public final class SlabeeTestUtil {
    /** チャンクの読み込みは裏のスレッドで進む。テストの tick は実時間より速いので、遅い機械でも終わるだけ待つ。 */
    static final int CHUNK_RELOAD_TICKS = 20000;

    static CheckedRandom rolls(int... values) {
        return new CheckedRandom(0) {
            int index;
            @Override public int nextInt(int bound) {
                int value = values[index++];
                if (value < 0 || value >= bound) throw new AssertionError("抽選範囲 " + value + "/" + bound);
                return value;
            }
        };
    }

    public static BlockState half(Block material, Direction side) {
        Block block = side.getAxis().isVertical() ? ModBlockMap.toSlab(material) : ModBlockMap.toVerticalSlab(material);
        return ComponentGeometry.normalizeDoubleState(block.getDefaultState(), side);
    }

    // 保存済み建築と同じ初期状態を作り、設置・隣更新の起点はテスト側で選ぶ。
    public static void pair(ServerWorld world, BlockPos pos, Direction side, BlockState subject, BlockState partner) {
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

    static ServerPlayerEntity connectPlayer(TestContext ctx, ClientConnection connection, String name) {
        var world = ctx.getWorld();
        var data = ConnectedClientData.createDefault(new GameProfile(UUID.randomUUID(), name), false);
        var player = new ServerPlayerEntity(world.getServer(), world, data.gameProfile(), data.syncedOptions());
        world.getServer().getPlayerManager().onPlayerConnect(connection, player, data);
        return player;
    }

    private SlabeeTestUtil() {}

    /**
     * プレイヤーが {@code block} のアイテムを持って、{@code relPos} のブロックの {@code side} 面の
     * {@code hitOffset}（ブロック内の相対座標 0〜1）をクリックしたときと同じ設置処理を行う。
     */
    static void placeItemOn(TestContext context, Block block, BlockPos relPos, Direction side, Vec3d hitOffset) {
        placeItemOn(context, new ItemStack(block.asItem()), relPos, side, hitOffset);
    }

    static void placeItemOn(TestContext context, ItemStack stack, BlockPos relPos, Direction side, Vec3d hitOffset) {
        PlayerEntity player = context.createMockPlayer(GameMode.CREATIVE);
        player.setStackInHand(Hand.MAIN_HAND, stack);

        BlockPos absPos = context.getAbsolutePos(relPos);
        Vec3d hit = Vec3d.of(absPos).add(hitOffset);
        BlockHitResult hitResult = new BlockHitResult(hit, side, absPos, false);

        stack.useOnBlock(new ItemUsageContext(player, Hand.MAIN_HAND, hitResult));
    }

    /** 重ね置きと同じ手順で、ダブルハーフ（横）を直接置く */
    static void placeDouble(TestContext context, BlockPos relPos, Block top, Block bottom) {
        BlockPos abs = context.getAbsolutePos(relPos);
        BlockState state = com.forestotzka.yurufu.slabee.SlabeeUtils.getAbstractState(top, bottom,
                com.forestotzka.yurufu.slabee.block.ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState());
        context.getWorld().setBlockState(abs, state, 3);
        if (context.getWorld().getBlockEntity(abs) instanceof AbstractDoubleSlabBlockEntity entity) {
            entity.setPositiveSlabId(Registries.BLOCK.getId(top));
            entity.setNegativeSlabId(Registries.BLOCK.getId(bottom));
        }
    }

    static AbstractDoubleSlabBlockEntity expectDouble(TestContext context, BlockPos relPos, Block expectedOuter) {
        context.expectBlock(expectedOuter, relPos);
        BlockEntity blockEntity = context.getBlockEntity(relPos);
        if (!(blockEntity instanceof AbstractDoubleSlabBlockEntity entity)) {
            throw new GameTestException("ダブルハーフのBlock Entityがない: " + blockEntity);
        }
        return entity;
    }

    static void expectHalves(TestContext context, AbstractDoubleSlabBlockEntity entity, Block expectedPositive, Block expectedNegative) {
        Block positive = entity.getPositiveSlabState().getBlock();
        Block negative = entity.getNegativeSlabState().getBlock();
        context.assertTrue(positive == expectedPositive,
                "positive側が違う: 期待=" + id(expectedPositive) + " 実際=" + id(positive));
        context.assertTrue(negative == expectedNegative,
                "negative側が違う: 期待=" + id(expectedNegative) + " 実際=" + id(negative));
    }

    static void expectState(TestContext context, BlockPos relPos, BlockState expected) {
        BlockState actual = context.getBlockState(relPos);
        context.assertTrue(actual.equals(expected), "ブロックの状態が違う: 期待=" + expected + " 実際=" + actual);
    }

    /** {@code rel} のセルで出たゲームイベントを記録する（ほかのセルのイベントは数えない） */
    static List<RegistryEntry<GameEvent>> listen(TestContext context, BlockPos rel) {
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

    static String id(Block block) {
        return Registries.BLOCK.getId(block).toString();
    }
}
