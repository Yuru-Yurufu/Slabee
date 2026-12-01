package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.event.GameEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * ハーフを取り除く操作（beta.4 Stage 4）。
 *
 * <p>1回の操作（トランザクション）では、world への書き込み・Block Entity の片付け・クライアントへの同期・隣への通知を
 * {@code setBlockState} 1回でまとめて行う。ドロップと音・パーティクル・ゲームイベントは、取り除いたハーフごとに1回ずつ、
 * {@link MutationCause} に従って出す。
 *
 * <ul>
 *   <li>ダブルハーフの片側 → 残った側を、元のスロットの TYPE／FACING を持つ単体のハーフにする（{@code SINGLEIZED}）。
 *       周りから決まる状態（雪の SNOWY など）は計算し直す。ダブルハーフは水を持たないので、単体は水なしになる</li>
 *   <li>単体のハーフ → 空気にする（{@code CELL_CLEARED}）。水入りなら、バニラの破壊と同じく水を戻す（{@code FLUID_RESTORED}）</li>
 * </ul>
 *
 * <p>どの結果でも、ダブルハーフのブロックと Block Entity は残らない（外側のブロックが変わると Block Entity も消える）。
 */
public final class ComponentMutations {
    private ComponentMutations() {}

    /**
     * {@code ref} のハーフだけを取り除く。
     * {@code ref} が今のセルと一致しない（取ってから world が変わった）ときは何もせず {@code NO_CHANGE} を返す。
     */
    public static MutationResult removeComponent(ServerWorld world, ComponentRef ref, MutationCause cause) {
        BlockState current = world.getBlockState(ref.pos());
        Optional<ComponentContainer> found = ComponentLookup.resolve(world, ref.pos(), current);
        if (found.isEmpty() || !found.get().get(ref.location()).map(ref::equals).orElse(false)) {
            return MutationResult.noChange(cause, current);
        }
        ComponentContainer container = found.get();
        Optional<ComponentRef> partner = container.partnerOf(ref);

        BlockState finalState = stateAfterRemoval(world, container, ref);
        if (!world.setBlockState(ref.pos(), finalState, Block.NOTIFY_ALL)) {
            return MutationResult.noChange(cause, current);
        }

        List<ItemStack> drops = new ArrayList<>();
        emitRemoved(world, ref, cause, drops);

        if (partner.isPresent()) {
            ComponentRef remaining = singleRef(partner.get(), finalState);
            return new MutationResult(MutationResult.Outcome.SINGLEIZED, cause, List.of(ref), remaining, finalState, drops);
        }
        MutationResult.Outcome outcome = finalState.getFluidState().isEmpty()
                ? MutationResult.Outcome.CELL_CLEARED : MutationResult.Outcome.FLUID_RESTORED;
        return new MutationResult(outcome, cause, List.of(ref), null, finalState, drops);
    }

    /**
     * セルのハーフをすべて（ダブルハーフなら両側を）1回の書き込みで取り除く。
     * ドロップと効果は、ハーフごとに1回ずつ出す（POSITIVE、NEGATIVE の順）。
     */
    public static MutationResult removeAll(ServerWorld world, BlockPos pos, MutationCause cause) {
        BlockState current = world.getBlockState(pos);
        Optional<ComponentContainer> found = ComponentLookup.resolve(world, pos, current);
        if (found.isEmpty()) {
            return MutationResult.noChange(cause, current);
        }
        ComponentContainer container = found.get();
        if (!container.isDouble()) {
            return removeComponent(world, container.single(), cause);
        }

        BlockState finalState = Blocks.AIR.getDefaultState();
        if (!world.setBlockState(pos, finalState, Block.NOTIFY_ALL)) {
            return MutationResult.noChange(cause, current);
        }
        List<ItemStack> drops = new ArrayList<>();
        for (ComponentRef ref : container.components()) {
            emitRemoved(world, ref, cause, drops);
        }
        return new MutationResult(MutationResult.Outcome.CELL_CLEARED, cause, container.components(), null, finalState, drops);
    }

    /**
     * {@code ref} を取り除いた後のセルの BlockState。world は変えない。
     * クライアントの先読み（壊した直後の見た目）でも、サーバーと同じ結果を出すために使う。
     */
    public static BlockState stateAfterRemoval(WorldAccess world, ComponentContainer container, ComponentRef ref) {
        Optional<ComponentRef> partner = container.partnerOf(ref);
        if (partner.isPresent()) {
            // ref の state は、スロットの TYPE／FACING が入り、WATERLOGGED=false になっている
            return Block.postProcessState(partner.get().state(), world, container.pos());
        }
        FluidState fluid = ref.state().getFluidState();
        return fluid.isEmpty() ? Blocks.AIR.getDefaultState() : fluid.getBlockState();
    }

    private static ComponentRef singleRef(ComponentRef former, BlockState state) {
        ContainerKind kind = former.shape() == ComponentShape.HORIZONTAL ? ContainerKind.SLAB : ContainerKind.VERTICAL_SLAB;
        return new ComponentRef(former.pos(), kind, ComponentLocation.SINGLE, former.axis(), former.side(), state);
    }

    /** 取り除いた1つのハーフの、音・パーティクル・ゲームイベントとドロップ */
    private static void emitRemoved(ServerWorld world, ComponentRef ref, MutationCause cause, List<ItemStack> drops) {
        BlockPos pos = ref.pos();
        BlockState state = ref.state();
        if (cause.kind().breakEffects()) {
            world.syncWorldEvent(2001, pos, Block.getRawIdFromState(state));
            world.emitGameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Emitter.of(cause.entity(), state));
        }
        if (cause.kind().dropsLoot()) {
            List<ItemStack> stacks = Block.getDroppedStacks(state, world, pos, null, cause.entity(), cause.tool());
            for (ItemStack stack : stacks) {
                drops.add(stack.copy());
                dropInSlot(world, ref, stack);
            }
            state.onStacksDropped(world, pos, cause.tool(), true);
        }
    }

    /**
     * ドロップを、取り除いたハーフの範囲の中から出す。単体はバニラと同じくセル全体から出す。
     */
    private static void dropInSlot(ServerWorld world, ComponentRef ref, ItemStack stack) {
        if (ref.isSingle()) {
            Block.dropStack(world, ref.pos(), stack);
            return;
        }
        if (stack.isEmpty() || !world.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)) {
            return;
        }
        Direction side = ref.side();
        Vec3d offset = Vec3d.of(side.getVector()).multiply(0.25);
        double half = EntityType.ITEM.getHeight() / 2.0;
        double x = ref.pos().getX() + 0.5 + offset.x + jitter(world, offset.x);
        double y = ref.pos().getY() + 0.5 + offset.y + jitter(world, offset.y) - half;
        double z = ref.pos().getZ() + 0.5 + offset.z + jitter(world, offset.z);
        ItemEntity entity = new ItemEntity(world, x, y, z, stack);
        entity.setToDefaultPickupDelay();
        world.spawnEntity(entity);
    }

    /** スロットの軸の方向は範囲の半分（±0.125）、それ以外はバニラと同じ ±0.25 */
    private static double jitter(ServerWorld world, double offset) {
        double range = offset == 0.0 ? 0.25 : 0.125;
        return MathHelper.nextDouble(world.random, -range, range);
    }
}
