package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.DoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;

import java.util.List;
import java.util.Optional;

/**
 * セルのハーフを読み取る入口（beta.4 Stage 3）。
 * 読むだけで、world・Block Entity の変更や dirty 化はしない。ダブルハーフの中身は描画データ
 * （{@link BlockView#getBlockEntityRenderData}）から読むので、チャンクの組み立て中でも Block Entity に直接触らない。
 *
 * <p>ハーフとして扱わないもの（空を返す）：ハーフ以外のブロック、バニラの TYPE=DOUBLE と縦の IS_DOUBLE=true
 * （対象素材の横ダブルは resolveHalves で読む）、Block Entity が読めないダブルハーフ、
 * 中身が形の系統と合わないダブルハーフ（例：横のダブルハーフに縦のハーフ）。修復は Stage 6 の保存・移行で扱う。
 */
public final class ComponentLookup {
    private ComponentLookup() {}

    public static Optional<ComponentContainer> resolve(BlockView world, BlockPos pos) {
        return resolve(world, pos, world.getBlockState(pos));
    }

    /** すでに読んだ {@code state} を使う版。{@code state} は {@code pos} の今の状態であること */
    public static Optional<ComponentContainer> resolve(BlockView world, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof DoubleSlabBlock) {
            return resolveDouble(world, pos, ContainerKind.DOUBLE_SLAB, Direction.Axis.Y);
        }
        if (block instanceof DoubleVerticalSlabBlock) {
            Direction.Axis axis = state.get(DoubleVerticalSlabBlock.AXIS) == VerticalSlabAxis.Z ? Direction.Axis.Z : Direction.Axis.X;
            return resolveDouble(world, pos, ContainerKind.DOUBLE_VERTICAL_SLAB, axis);
        }
        if (block instanceof SlabBlock && state.contains(Properties.SLAB_TYPE)) {
            SlabType type = state.get(Properties.SLAB_TYPE);
            if (type == SlabType.DOUBLE) {
                return Optional.empty();
            }
            Direction side = type == SlabType.TOP ? Direction.UP : Direction.DOWN;
            return Optional.of(single(pos, ContainerKind.SLAB, side, state));
        }
        if (block instanceof VerticalSlabBlock) {
            if (state.get(VerticalSlabBlock.IS_DOUBLE)) {
                return Optional.empty();
            }
            return Optional.of(single(pos, ContainerKind.VERTICAL_SLAB, state.get(VerticalSlabBlock.FACING), state));
        }
        return Optional.empty();
    }

    /** Include vanilla pairs only for operations that act on individual halves. */
    public static Optional<ComponentContainer> resolveHalves(BlockView world, BlockPos pos, BlockState state) {
        if (!VanillaDoubleSlabs.contains(state)) return resolve(world, pos, state);
        var kind = ContainerKind.DOUBLE_SLAB;
        var axis = Direction.Axis.Y;
        var top = doubleComponent(pos, kind, axis, ComponentLocation.POSITIVE, state).orElseThrow();
        var bottom = doubleComponent(pos, kind, axis, ComponentLocation.NEGATIVE, state).orElseThrow();
        return Optional.of(new ComponentContainer(pos, kind, axis, List.of(top, bottom)));
    }

    /** {@code location} のハーフ。単体には {@link ComponentLocation#SINGLE}、ダブルハーフには POSITIVE／NEGATIVE だけがある */
    public static Optional<ComponentRef> get(BlockView world, BlockPos pos, ComponentLocation location) {
        return resolve(world, pos).flatMap(container -> container.get(location));
    }

    /** クリックの結果からハーフを選ぶ（{@link ComponentContainer#selectByHit(BlockHitResult)}） */
    public static Optional<ComponentRef> atHit(BlockView world, BlockHitResult hit) {
        return resolve(world, hit.getBlockPos()).map(container -> container.selectByHit(hit));
    }

    private static ComponentContainer single(BlockPos pos, ContainerKind kind, Direction side, BlockState state) {
        ComponentRef ref = new ComponentRef(pos, kind, ComponentLocation.SINGLE, side.getAxis(), side, state);
        return new ComponentContainer(pos, kind, side.getAxis(), List.of(ref));
    }

    private static Optional<ComponentContainer> resolveDouble(BlockView world, BlockPos pos, ContainerKind kind, Direction.Axis axis) {
        if (!(world.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData data)) {
            return Optional.empty();
        }
        Optional<ComponentRef> positive = doubleComponent(pos, kind, axis, ComponentLocation.POSITIVE, data.positive());
        Optional<ComponentRef> negative = doubleComponent(pos, kind, axis, ComponentLocation.NEGATIVE, data.negative());
        if (positive.isEmpty() || negative.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ComponentContainer(pos, kind, axis, List.of(positive.get(), negative.get())));
    }

    private static Optional<ComponentRef> doubleComponent(BlockPos pos, ContainerKind kind, Direction.Axis axis,
                                                          ComponentLocation location, BlockState stored) {
        if (stored == null || !matchesShape(stored.getBlock(), kind.shape())) {
            return Optional.empty();
        }
        Direction side = ComponentGeometry.doubleSide(axis, location);
        BlockState state = ComponentGeometry.normalizeDoubleState(stored, side);
        return Optional.of(new ComponentRef(pos, kind, location, axis, side, state));
    }

    private static boolean matchesShape(Block block, ComponentShape shape) {
        return shape == ComponentShape.HORIZONTAL ? block instanceof SlabBlock : block instanceof VerticalSlabBlock;
    }
}
