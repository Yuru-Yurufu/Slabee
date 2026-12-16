package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.event.GameEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * ハーフの削除と置き換え。セル単位で確定してから、変更したハーフごとの効果を出す。
 */
public final class ComponentMutations {
    private ComponentMutations() {}

    public static MutationResult replaceComponent(ServerWorld world, ComponentRef ref, Block material, MutationCause cause) {
        return replaceComponents(world, ref.pos(), List.of(new ComponentReplacement(ref, material)), cause);
    }

    public static MutationResult replaceComponent(ServerWorld world, ComponentRef ref, BlockState target, MutationCause cause) {
        return replaceComponents(world, ref.pos(), List.of(new ComponentReplacement(ref, target)), cause);
    }

    /** 同じセルの変更をすべて検証してから、スロット順にまとめて反映する。 */
    public static MutationResult replaceComponents(ServerWorld world, BlockPos pos, List<ComponentReplacement> requests, MutationCause cause) {
        return replaceComponents(world, pos, requests, cause, null);
    }

    private static boolean moistureChange(ComponentRef before, BlockState after) {
        return FarmlandComponents.farmland(after) && before.block() == after.getBlock()
                && before.state().with(Properties.MOISTURE, after.get(Properties.MOISTURE)) == after;
    }

    /** 自身の水没を解消し、吸水先を更新してから濡れた状態を通知する。 */
    static MutationResult wetSponges(ServerWorld world, BlockPos pos, List<ComponentReplacement> requests, Runnable drain) {
        return replaceComponents(world, pos, requests, MutationCause.natural(), drain);
    }

    private static MutationResult replaceComponents(ServerWorld world, BlockPos pos, List<ComponentReplacement> requests,
                                                     MutationCause cause, Runnable drain) {
        Objects.requireNonNull(cause, "cause");
        BlockState current = world.getBlockState(pos);
        ComponentContainer container = ComponentLookup.resolveHalves(world, pos, current).orElse(null);
        if (container == null || requests.isEmpty() || requests.size() > container.components().size()) {
            return MutationResult.noChange(cause, current);
        }
        var targets = new EnumMap<ComponentLocation, BlockState>(ComponentLocation.class);
        for (ComponentReplacement request : requests) {
            ComponentRef ref = request.ref();
            if (!container.components().contains(ref) || targets.containsKey(ref.location())) {
                return MutationResult.noChange(cause, current);
            }
            BlockState target = request.resolve(world);
            if (target == null) {
                return MutationResult.noChange(cause, current);
            }
            if (drain != null && ref.isSingle()) target = target.with(Properties.WATERLOGGED, false);
            targets.put(ref.location(), target);
        }
        boolean moistureOnly = true;
        List<ComponentRef> changed = new ArrayList<>();
        for (ComponentRef ref : container.components()) {
            BlockState target = targets.get(ref.location());
            if (target != null && target != ref.state()) {
                moistureOnly &= moistureChange(ref, target);
                changed.add(new ComponentRef(pos, ref.kind(), ref.location(), ref.axis(), ref.side(), target));
            } else {
                targets.remove(ref.location());
            }
        }
        if (changed.isEmpty()) {
            return MutationResult.noChange(cause, current);
        }
        BlockState result;
        if (VanillaDoubleSlabs.contains(current)) {
            var positive = targets.getOrDefault(ComponentLocation.POSITIVE, container.components().getFirst().state());
            var negative = targets.getOrDefault(ComponentLocation.NEGATIVE, container.components().getLast().state());
            if (VanillaDoubleSlabs.canCombine(positive, negative)) {
                result = positive.with(SlabBlock.TYPE, SlabType.DOUBLE);
                if (!world.setBlockState(pos, result, Block.NOTIFY_ALL)) return MutationResult.noChange(cause, current);
            } else {
                result = SlabeeUtils.getAbstractState(positive, negative, ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState());
                if (!world.setBlockState(pos, result, Block.FORCE_STATE)) return MutationResult.noChange(cause, current);
                if (!(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity)
                        || !entity.replaceSlabStates(world, positive, negative, result, drain)) {
                    world.setBlockState(pos, current, Block.FORCE_STATE);
                    return MutationResult.noChange(cause, current);
                }
            }
        } else if (container.isDouble()) {
            if (!(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity)) {
                return MutationResult.noChange(cause, current);
            }
            BlockState positive = targets.getOrDefault(ComponentLocation.POSITIVE, entity.getPositiveSlabState());
            BlockState negative = targets.getOrDefault(ComponentLocation.NEGATIVE, entity.getNegativeSlabState());
            result = SlabeeUtils.getAbstractState(positive, negative, current);
            boolean committed = moistureOnly
                    ? result == current && entity.syncComponentProperties(world, positive, negative)
                    : entity.replaceSlabStates(world, positive, negative, result, drain);
            if (!committed) {
                return MutationResult.noChange(cause, current);
            }
        } else {
            result = changed.getFirst().state();
            int flags = moistureOnly ? Block.FORCE_STATE | Block.NOTIFY_LISTENERS : Block.NOTIFY_ALL;
            if (drain != null) flags = Block.FORCE_STATE;
            if (!world.setBlockState(pos, result, flags)) {
                return MutationResult.noChange(cause, current);
            }
            if (drain != null) {
                drain.run();
                world.updateListeners(pos, current, result, Block.NOTIFY_ALL);
                world.updateNeighbors(pos, result.getBlock());
                result.updateNeighbors(world, pos, Block.NOTIFY_LISTENERS);
            }
        }
        for (ComponentRef ref : changed) {
            if (cause.kind() != MutationCause.Kind.POUR_WATER && !moistureChange(container.get(ref.location()).orElseThrow(), ref.state())) {
                world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(cause.entity(), ref.state()));
            }
        }
        if (drain == null && changed.stream().anyMatch(ref -> AquaticComponents.reactive(ref.block()))) {
            if (container.isDouble()) {
                AquaticComponents.placed(world, pos, targets.containsKey(ComponentLocation.POSITIVE), targets.containsKey(ComponentLocation.NEGATIVE));
            }
            // 吸水・超高温での乾燥が続いた場合も、確定後の参照を返す。
            var actual = ComponentLookup.resolve(world, pos);
            if (actual.isPresent() && actual.get().kind() == container.kind()) {
                changed = actual.get().components().stream().filter(ref -> targets.containsKey(ref.location())).toList();
                result = world.getBlockState(pos);
            }
        }
        return new MutationResult(MutationResult.Outcome.REPLACED, cause, List.of(), changed, null, result, List.of());
    }

    /**
     * {@code ref} のハーフだけを取り除く。
     * {@code ref} が今のセルと一致しない（取ってから world が変わった）ときは何もせず {@code NO_CHANGE} を返す。
     */
    public static MutationResult removeComponent(ServerWorld world, ComponentRef ref, MutationCause cause) {
        BlockState current = world.getBlockState(ref.pos());
        Optional<ComponentContainer> found = ComponentLookup.resolveHalves(world, ref.pos(), current);
        if (found.isEmpty() || !found.get().get(ref.location()).map(ref::equals).orElse(false)) {
            return MutationResult.noChange(cause, current);
        }
        ComponentContainer container = found.get();
        Optional<ComponentRef> partner = container.partnerOf(ref);

        BlockState finalState = stateAfterRemoval(world, container, ref);
        if (!AquaticComponents.installRemaining(world, ref.pos(), finalState)) {
            return MutationResult.noChange(cause, current);
        }

        List<ItemStack> drops = new ArrayList<>();
        emitRemoved(world, ref, cause, drops, true);

        if (partner.isPresent()) {
            if (AquaticComponents.reactive(finalState.getBlock())) {
                AquaticComponents.neighborChanged(world, ref.pos());
                finalState = world.getBlockState(ref.pos());
            }
            ComponentRef remaining = singleRef(partner.get(), finalState);
            return new MutationResult(MutationResult.Outcome.SINGLEIZED, cause, List.of(ref), remaining, finalState, drops);
        }
        MutationResult.Outcome outcome = finalState.getFluidState().isEmpty()
                ? MutationResult.Outcome.CELL_CLEARED : MutationResult.Outcome.FLUID_RESTORED;
        return new MutationResult(outcome, cause, List.of(ref), null, finalState, drops);
    }

    /**
     * セルのハーフをすべて（ダブルハーフなら両側を）1回の書き込みで取り除く。
     * ドロップとゲームイベントは、ハーフごとに1回ずつ出す（POSITIVE、NEGATIVE の順）。
     * 音・パーティクルは、両側が同じ素材ならバニラのダブルハーフとして1回、違えばハーフごとに1回。
     */
    public static MutationResult removeAll(ServerWorld world, BlockPos pos, MutationCause cause) {
        BlockState current = world.getBlockState(pos);
        Optional<ComponentContainer> found = ComponentLookup.resolveHalves(world, pos, current);
        if (found.isEmpty()) {
            return MutationResult.noChange(cause, current);
        }
        ComponentContainer container = found.get();
        if (!container.isDouble()) {
            return removeComponent(world, container.single(), cause);
        }

        return removeDouble(world, container, cause, Blocks.AIR.getDefaultState());
    }

    /** 燃えた2枚がまだ同じセルにあることを確認し、確定した火または空気へ直接移す。 */
    static MutationResult burnBoth(ServerWorld world, BlockPos pos, List<ComponentRef> removed, BlockState finalState) {
        var cause = MutationCause.combustion();
        var current = world.getBlockState(pos);
        var cell = ComponentLookup.resolveHalves(world, pos, current).orElse(null);
        if ((!finalState.isAir() && !finalState.isOf(Blocks.FIRE) && !finalState.isOf(Blocks.SOUL_FIRE))
                || cell == null || !cell.isDouble() || removed.size() != 2 || !removed.containsAll(cell.components())) {
            return MutationResult.noChange(cause, current);
        }
        return removeDouble(world, cell, cause, finalState);
    }

    private static MutationResult removeDouble(ServerWorld world, ComponentContainer container, MutationCause cause, BlockState finalState) {
        BlockPos pos = container.pos();
        if (!world.setBlockState(pos, finalState, Block.NOTIFY_ALL)) {
            return MutationResult.noChange(cause, world.getBlockState(pos));
        }
        List<ItemStack> drops = new ArrayList<>();
        Optional<BlockState> combined = combinedBreakState(container);
        if (combined.isPresent() && cause.kind().breakEffects()) {
            world.syncWorldEvent(2001, pos, Block.getRawIdFromState(combined.get()));
        }
        for (ComponentRef ref : container.components()) {
            emitRemoved(world, ref, cause, drops, combined.isEmpty());
        }
        var outcome = finalState.isAir() ? MutationResult.Outcome.CELL_CLEARED : MutationResult.Outcome.IGNITED;
        return new MutationResult(outcome, cause, container.components(), null, finalState, drops);
    }

    /**
     * {@code ref} を取り除いた後のセルの BlockState。world は変えない。
     * クライアントの先読み（壊した直後の見た目）でも、サーバーと同じ結果を出すために使う。
     */
    public static BlockState stateAfterRemoval(WorldAccess world, ComponentContainer container, ComponentRef ref) {
        Optional<ComponentRef> partner = container.partnerOf(ref);
        if (partner.isPresent()) {
            // ref の state は、スロットの TYPE／FACING が入り、WATERLOGGED=false になっている
            BlockState survivor = partner.get().state();
            // Its six faces are history, including any exposed seam from this removal.
            if (MushroomFaces.isHalf(survivor.getBlock())) return survivor;
            return Block.postProcessState(survivor, world, container.pos());
        }
        FluidState fluid = ref.state().getFluidState();
        return fluid.isEmpty() ? Blocks.AIR.getDefaultState() : fluid.getBlockState();
    }

    private static ComponentRef singleRef(ComponentRef former, BlockState state) {
        ContainerKind kind = former.shape() == ComponentShape.HORIZONTAL ? ContainerKind.SLAB : ContainerKind.VERTICAL_SLAB;
        return new ComponentRef(former.pos(), kind, ComponentLocation.SINGLE, former.axis(), former.side(), state);
    }

    /**
     * 両側が同じ素材のダブルハーフを丸ごと壊すときの、音・パーティクル用の state（バニラのダブルハーフ）。
     * 2回鳴らすと音が重なって大きくなるので、バニラのダブルハーフと同じく1回にまとめる。素材が違えば空。
     */
    private static Optional<BlockState> combinedBreakState(ComponentContainer container) {
        ComponentRef positive = container.components().get(0);
        ComponentRef negative = container.components().get(1);
        if (positive.block() != negative.block()) {
            return Optional.empty();
        }
        BlockState state = positive.state();
        if (state.contains(SlabBlock.TYPE)) {
            return Optional.of(state.with(SlabBlock.TYPE, SlabType.DOUBLE));
        }
        if (state.contains(VerticalSlabBlock.IS_DOUBLE)) {
            return Optional.of(state.with(VerticalSlabBlock.IS_DOUBLE, true));
        }
        return Optional.empty();
    }

    /**
     * 取り除いた1つのハーフの、音・パーティクル・ゲームイベントとドロップ。
     * {@code worldEvent} が false なら、音・パーティクル（2001）は呼び出し側がまとめて出している。
     */
    private static void emitRemoved(ServerWorld world, ComponentRef ref, MutationCause cause, List<ItemStack> drops,
                                    boolean worldEvent) {
        BlockPos pos = ref.pos();
        BlockState state = ref.state();
        if (worldEvent && cause.kind().breakEffects()) {
            world.syncWorldEvent(2001, pos, Block.getRawIdFromState(state));
        }
        if (cause.kind().breakEffects() || cause.kind() == MutationCause.Kind.COMBUSTION) {
            world.emitGameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Emitter.of(cause.entity(), state));
        }
        if (cause.dropsLootFor(state)) {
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
