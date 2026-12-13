package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.AquaticComponents;
import com.forestotzka.yurufu.slabee.component.ComponentReplacement;
import com.forestotzka.yurufu.slabee.component.LeafDistance;
import com.forestotzka.yurufu.slabee.component.MushroomFaces;
import com.forestotzka.yurufu.slabee.component.persistence.ComponentStateCodec.*;
import com.forestotzka.yurufu.slabee.component.persistence.ComponentStateCodec;
import com.forestotzka.yurufu.slabee.component.persistence.Diagnostics;
import com.forestotzka.yurufu.slabee.falling.ConcretePowderHardening;
import com.forestotzka.yurufu.slabee.falling.FallingTransfer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;

import static com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock.LIGHT_LEVEL;

public abstract class AbstractDoubleSlabBlockEntity extends BlockEntity {
    public static ToIntFunction<BlockState> LUMINANCE = state -> state.get(LIGHT_LEVEL);
    private static final Diagnostics DIAGNOSTICS = new Diagnostics(System::currentTimeMillis, 8, 60_000, Slabee.LOGGER::warn);
    private final Family family;
    private record ShapePair(VoxelShape positive, VoxelShape negative, VoxelShape combined) {}
    private volatile ShapePair collision;
    private volatile ShapePair outline;

    protected BlockState positiveSlabState;
    protected BlockState negativeSlabState;
    private Direction legacyPositiveFacing = Direction.SOUTH;
    private Direction legacyNegativeFacing = Direction.SOUTH;

    // 移行確定前にチャンクが保存されても、元の入力をそのまま次回に渡す。
    private record PendingRead(Decoded decoded, NbtCompound input, boolean publish, Block oldPositive, Block oldNegative) {
        boolean positivePlaced(BlockState state) {
            return publish && state.getBlock() != oldPositive && AquaticComponents.reactive(state.getBlock());
        }
        boolean negativePlaced(BlockState state) {
            return publish && state.getBlock() != oldNegative && AquaticComponents.reactive(state.getBlock());
        }
    }
    private @Nullable PendingRead pendingRead;
    private boolean installed;

    void setInstalled(boolean installed) {
        this.installed = installed;
    }

    protected AbstractDoubleSlabBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Family family,
                                            Block defaultPositive, Block defaultNegative) {
        super(type, pos, state);
        this.family = family;
        positiveSlabState = inPair(defaultPositive.getDefaultState(), Side.POSITIVE, axis());
        negativeSlabState = inPair(defaultNegative.getDefaultState(), Side.NEGATIVE, axis());
    }

    private @Nullable VerticalSlabAxis axis() {
        return family == Family.VERTICAL ? getCachedState().getOrEmpty(DoubleVerticalSlabBlock.AXIS).orElse(VerticalSlabAxis.X) : null;
    }

    private @Nullable VerticalSlabAxis restoreAxis() {
        if (pendingRead != null && !pendingRead.input.contains(ComponentStateCodec.COMPONENTS_KEY)
                && pendingRead.input.contains(ComponentStateCodec.AXIS_KEY) && !pendingRead.decoded.has(Issue.INVALID_AXIS)) {
            return pendingRead.decoded.axis();
        }
        return axis();
    }

    private BlockState inPair(BlockState state, Side side, @Nullable VerticalSlabAxis axis) {
        if (side == Side.NEGATIVE && state.isOf(ModBlocks.FARMLAND_SLAB)) {
            state = ModBlocks.DIRT_SLAB.getDefaultState();
        }
        return inSlot(state, side, axis);
    }

    private BlockState inSlot(BlockState state, Side side, @Nullable VerticalSlabAxis axis) {
        if (side == Side.NEGATIVE && state.isOf(ModBlocks.DIRT_PATH_SLAB)) state = ModBlocks.DIRT_SLAB.getDefaultState();
        return ComponentStateCodec.applySlot(state, family, side, axis);
    }

    VoxelShape collisionShape(BlockView view, BlockPos pos, ShapeContext context) {
        VoxelShape positive = positiveSlabState.getCollisionShape(view, pos, context);
        VoxelShape negative = negativeSlabState.isOf(ModBlocks.MUD_SLAB) ? getNegativeOutlineShape()
                : negativeSlabState.getCollisionShape(view, pos, context);
        ShapePair last = collision;
        if (last != null && last.positive == positive && last.negative == negative) return last.combined;
        VoxelShape combined = VoxelShapes.union(positive, negative);
        collision = new ShapePair(positive, negative, combined);
        return combined;
    }

    VoxelShape outlineShape() {
        VoxelShape positive = getPositiveOutlineShape();
        VoxelShape negative = getNegativeOutlineShape();
        ShapePair last = outline;
        if (last == null || last.positive != positive || last.negative != negative) {
            outline = last = new ShapePair(positive, negative, VoxelShapes.union(positive, negative));
        }
        return last.combined;
    }

    public Identifier getPositiveSlabId() {
        return Registries.BLOCK.getId(positiveSlabState.getBlock());
    }

    public void setPositiveSlabId(Identifier id) {
        BlockState partner = pendingRead == null ? negativeSlabState : pendingRead.decoded.negative().orElse(null);
        if (partner != null) setSlabs(Registries.BLOCK.get(id).getDefaultState(), partner);
    }

    public Identifier getNegativeSlabId() {
        return Registries.BLOCK.getId(negativeSlabState.getBlock());
    }

    public void setNegativeSlabId(Identifier id) {
        BlockState partner = pendingRead == null ? positiveSlabState : pendingRead.decoded.positive().orElse(null);
        if (partner != null) setSlabs(partner, Registries.BLOCK.get(id).getDefaultState());
    }

    /** 重ね置きでは既存のハーフの固有状態も引き継ぎ、両側を一緒に確定する。 */
    public boolean setSlabs(BlockState positive, BlockState negative) {
        return setSlabs(positive, negative, positive.getBlock() != positiveSlabState.getBlock(),
                negative.getBlock() != negativeSlabState.getBlock());
    }

    boolean setSlabs(BlockState positive, BlockState negative, boolean positivePlaced, boolean negativePlaced) {
        VerticalSlabAxis axis = restoreAxis();
        positive = inPair(positive, Side.POSITIVE, axis);
        negative = inPair(negative, Side.NEGATIVE, axis);
        if (world != null) {
            positive = MushroomFaces.stacked(positive, negative, positivePlaced, world, pos);
            negative = MushroomFaces.stacked(negative, positive, negativePlaced, world, pos);
            positive = ComponentReplacement.refreshEnvironment(positive, world, pos, true);
            negative = ComponentReplacement.refreshEnvironment(negative, world, pos, family == Family.VERTICAL);
        }
        if (world instanceof ServerWorld server) {
            BlockState outer = getCachedState();
            if (axis != null) outer = outer.with(DoubleVerticalSlabBlock.AXIS, axis);
            boolean changed = replaceSlabStates(server, positive, negative, SlabeeUtils.getAbstractState(positive, negative, outer));
            if (changed && hasAquaticHalf()) AquaticComponents.placed(server, pos, positivePlaced, negativePlaced);
            return changed;
        } else {
            positiveSlabState = positive;
            negativeSlabState = negative;
            pendingRead = null;
            redrawClient();
            return true;
        }
    }

    /** チャンクの描画を組み立てるときに、両側のハーフをモデルへ渡す（Fabric の RenderDataBlockEntity） */
    public Object getRenderData() {
        if (pendingRead != null && world instanceof ServerWorld) return null;
        return new DoubleSlabRenderData(this.positiveSlabState, this.negativeSlabState, this.isRenderDataX());
    }

    /** 描画データ用。縦のダブルハーフだけが上書きする */
    protected boolean isRenderDataX() {
        return false;
    }

    public BlockState getPositiveSlabState() {
        return this.positiveSlabState;
    }

    public BlockState getNegativeSlabState() {
        return this.negativeSlabState;
    }

    public int getPositiveRenderLayerType() {
        Block block = positiveSlabState.getBlock();
        return getRenderLayerType(block);
    }

    public int getNegativeRenderLayerType() {
        Block block = negativeSlabState.getBlock();
        return getRenderLayerType(block);
    }

    public int getRenderLayerType(Block block) {
        if (SlabeeUtils.isCutoutMippedSlabs(block)) {
            return 1;
        } else if (ModBlockMap.toSlab(block) == ModBlocks.GLASS_SLAB) {
            return 2;
        } else if (SlabeeUtils.isTranslucentSlabs(block)) {
            return 3;
        } else {
            return 0;
        }
    }

    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        NbtCompound nbt = new NbtCompound();
        writeSlabs(nbt, true);
        return nbt;
    }

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.writeNbt(nbt, registries);
        writeSlabs(nbt, false);
    }

    private void writeSlabs(NbtCompound nbt, boolean sync) {
        if (pendingRead != null) {
            if (!sync) {
                nbt.copyFrom(pendingRead.input);
                return;
            }
            // 欠損時は仮の両側を送らず、単体化または空気化の確定を待つ。
            if (pendingRead.decoded.outcome() != Outcome.DOUBLE) return;
        }
        writeCurrentSlabs(nbt, sync);
    }

    private void writeCurrentSlabs(NbtCompound nbt, boolean sync) {
        ComponentStateCodec.write(nbt, family, positiveSlabState, negativeSlabState, axis(), sync);
        if (family == Family.HORIZONTAL) {
            nbt.getCompound(ComponentStateCodec.LEGACY_POSITIVE_KEY).putString("facing", legacyPositiveFacing.getName());
            nbt.getCompound(ComponentStateCodec.LEGACY_NEGATIVE_KEY).putString("facing", legacyNegativeFacing.getName());
        }
    }

    @Override
    public void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        super.readNbt(nbt, registries);
        if (!ComponentStateCodec.hasSlotData(nbt)) return;

        Decoded decoded = ComponentStateCodec.read(nbt, family, registries.getWrapperOrThrow(RegistryKeys.BLOCK),
                Catalog.SLABEE, axis(), problem -> DIAGNOSTICS.report(problem.issue(), pos.toShortString() + " " + problem.detail()),
                world == null || world.isClient);
        if (family == Family.HORIZONTAL) {
            legacyPositiveFacing = legacyFacing(nbt.getCompound(ComponentStateCodec.LEGACY_POSITIVE_KEY));
            legacyNegativeFacing = legacyFacing(nbt.getCompound(ComponentStateCodec.LEGACY_NEGATIVE_KEY));
        }
        BlockState oldPositive = positiveSlabState;
        BlockState oldNegative = negativeSlabState;
        if (decoded.outcome() == Outcome.DOUBLE) {
            positiveSlabState = inPair(decoded.positive().orElseThrow(), Side.POSITIVE, decoded.axis());
            negativeSlabState = inPair(decoded.negative().orElseThrow(), Side.NEGATIVE, decoded.axis());
        }

        if (world != null && world.isClient) {
            pendingRead = null;
            redrawClient();
            return;
        }
        NbtCompound input = new NbtCompound();
        for (String key : List.of(ComponentStateCodec.COMPONENTS_KEY, ComponentStateCodec.LEGACY_POSITIVE_KEY,
                ComponentStateCodec.LEGACY_NEGATIVE_KEY, ComponentStateCodec.AXIS_KEY)) {
            if (nbt.contains(key)) input.put(key, nbt.get(key).copy());
        }
        boolean changed = positiveSlabState != oldPositive || negativeSlabState != oldNegative;
        boolean awaitingUpdate = pendingRead != null && (pendingRead.publish || pendingRead.decoded.outcome() != Outcome.DOUBLE);
        pendingRead = new PendingRead(decoded, input, world instanceof ServerWorld && (changed || awaitingUpdate),
                pendingRead != null && pendingRead.publish ? pendingRead.oldPositive : oldPositive.getBlock(),
                pendingRead != null && pendingRead.publish ? pendingRead.oldNegative : oldNegative.getBlock());
        if (installed && world instanceof ServerWorld server) DoubleSlabLoads.enqueue(server, this);
    }

    private static Direction legacyFacing(NbtCompound slot) {
        Direction facing = Direction.byName(slot.getString("facing"));
        return facing != null ? facing : Direction.SOUTH;
    }

    private void redrawClient() {
        if (world != null && world.isClient) world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
    }

    void refreshSnow(ServerWorld server, boolean snow) {
        if (pendingRead != null) return;
        BlockState positive = positiveSlabState.withIfExists(Properties.SNOWY, snow);
        BlockState negative = negativeSlabState.withIfExists(Properties.SNOWY, snow && family == Family.VERTICAL);
        if (positive == positiveSlabState && negative == negativeSlabState) return;
        BlockState outer = getCachedState();
        BlockState summary = SlabeeUtils.getAbstractState(positive, negative, outer);
        if (summary != outer) {
            replaceSlabStates(server, positive, negative, summary);
        } else {
            syncComponentProperties(server, positive, negative);
        }
    }

    /** Update component properties which have no effect on the outer state or neighboring blocks. */
    public boolean syncComponentProperties(ServerWorld server, BlockState positive, BlockState negative) {
        if (pendingRead != null) return false;
        positiveSlabState = positive;
        negativeSlabState = negative;
        server.markDirty(pos);
        server.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
        return true;
    }

    /** Valid normalized halves are available as soon as their NBT is decoded. */
    public boolean hasDecodedPair() {
        return pendingRead == null || pendingRead.decoded.outcome() == Outcome.DOUBLE;
    }

    void updateMushroomFaces(ServerWorld server, Direction face, BlockState neighbor, BlockPos neighborPos) {
        if (!hasDecodedPair()) return;
        BlockState positive = positiveSlabState;
        BlockState negative = negativeSlabState;
        if (MushroomFaces.isHalf(positive.getBlock())) {
            positive = MushroomFaces.contact(positive, face, neighbor, server, neighborPos);
        }
        if (MushroomFaces.isHalf(negative.getBlock())) {
            negative = MushroomFaces.contact(negative, face, neighbor, server, neighborPos);
        }
        if (positive == positiveSlabState && negative == negativeSlabState) return;
        BlockState oldOuter = getCachedState();
        VerticalSlabAxis split = restoreAxis();
        // A legacy axis must reach the outer state before a live edit becomes v1 data.
        if (split != axis() && !server.setBlockState(pos, oldOuter.with(DoubleVerticalSlabBlock.AXIS, split), Block.FORCE_STATE)) {
            return;
        }
        positiveSlabState = positive;
        negativeSlabState = negative;
        if (pendingRead != null) {
            // A live edit can arrive before load reconciliation (even in a non-ticking chunk).
            // Preserve it in both the pending transaction and any intervening disk save.
            var edited = new Decoded(family, Source.V1, Optional.of(positive), Optional.of(negative),
                    split, pendingRead.decoded.problems());
            var input = new NbtCompound();
            writeCurrentSlabs(input, false);
            pendingRead = new PendingRead(edited, input, pendingRead.publish, pendingRead.oldPositive, pendingRead.oldNegative);
        }
        server.markDirty(pos);
        server.updateListeners(pos, oldOuter, getCachedState(), Block.NOTIFY_LISTENERS);
    }

    /** 距離は環境値。両側と外側を一緒に同期し、次の更新は葉にだけ伝える。 */
    public void updateLeafDistance(ServerWorld world, int distance) {
        if (!hasLeafHalf()) return;
        var positive = LeafDistance.withDistance(positiveSlabState, distance);
        var negative = LeafDistance.withDistance(negativeSlabState, distance);
        if (positive == positiveSlabState && negative == negativeSlabState) return;
        var outer = SlabeeUtils.getAbstractState(positive, negative, getCachedState());
        if (replaceSlabStates(world, positive, negative, outer, false, null)) {
            LeafDistance.wakeNeighbors(world, pos, positive, negative);
        }
    }

    boolean hasLeafHalf() {
        return !hasPendingRead() && (LeafDistance.isHalf(positiveSlabState) || LeafDistance.isHalf(negativeSlabState));
    }

    boolean hasPowderHalf() {
        return pendingRead == null && (ConcretePowderHardening.isPowder(positiveSlabState.getBlock())
                || ConcretePowderHardening.isPowder(negativeSlabState.getBlock()));
    }

    void scheduleGravity(ServerWorld server) {
        if (pendingRead == null && (FallingTransfer.hasGravity(positiveSlabState.getBlock())
                || FallingTransfer.hasGravity(negativeSlabState.getBlock()))) {
            // A separate scheduler key keeps path, bubble and coral deadlines independent.
            FallingTransfer.schedule(server, pos, ModBlocks.SAND_SLAB);
        }
    }

    boolean hasAquaticHalf() {
        return pendingRead == null && (AquaticComponents.reactive(positiveSlabState.getBlock())
                || AquaticComponents.reactive(negativeSlabState.getBlock()));
    }

    public boolean hasPendingRead() {
        return pendingRead != null;
    }

    /** false は tick 可能なチャンクで再試行する。待機中は元の NBT を保存する。 */
    boolean finishLoading(ServerWorld server, boolean ticking) {
        BlockState outer = getCachedState();
        if (!installed || isRemoved() || world != server || !getType().supports(outer)) return true;
        PendingRead pending = pendingRead;
        if (pending == null) {
            // NBT がない設置直後のセルは、欠損として扱わない。
            BlockState summary = SlabeeUtils.getAbstractState(positiveSlabState, negativeSlabState, outer);
            return summary == outer || (ticking && replaceSlabStates(server, positiveSlabState, negativeSlabState, summary));
        }

        Decoded data = pending.decoded;
        VerticalSlabAxis axis = restoreAxis();
        if (data.outcome() != Outcome.DOUBLE) {
            if (!ticking) return false;
            BlockState single = data.singleizedState().orElseThrow();
            if (!single.isAir()) {
                Side side = data.positive().isPresent() ? Side.POSITIVE : Side.NEGATIVE;
                single = ComponentReplacement.refreshEnvironment(inSlot(single, side, axis), server, pos, true);
            }
            return AquaticComponents.installRemaining(server, pos, single);
        }

        BlockState positive = inPair(data.positive().orElseThrow(), Side.POSITIVE, axis);
        BlockState negative = inPair(data.negative().orElseThrow(), Side.NEGATIVE, axis);
        boolean positivePlaced = pending.positivePlaced(positive);
        boolean negativePlaced = pending.negativePlaced(negative);
        if (!ticking && (positivePlaced || negativePlaced)) return false;
        if (ticking) {
            positive = ComponentReplacement.refreshEnvironment(positive, server, pos, true);
            negative = ComponentReplacement.refreshEnvironment(negative, server, pos, family == Family.VERTICAL);
        } else if (readsNeighbors(positive) || readsNeighbors(negative)) {
            return false;
        }
        if (axis != null) outer = outer.with(DoubleVerticalSlabBlock.AXIS, axis);
        BlockState summary = SlabeeUtils.getAbstractState(positive, negative, outer);
        if (summary != getCachedState()) {
            if (!ticking) return false;
            // 旧ワールドにランダム tick 用の分類を加えたときは、隣の回路を動かさない。
            boolean notifyNeighbors = pending.publish || beforeRandomTicks(summary) != beforeRandomTicks(getCachedState());
            boolean committed = replaceSlabStates(server, positive, negative, summary, notifyNeighbors, null);
            if (committed && (positivePlaced || negativePlaced)) AquaticComponents.placed(server, pos, positivePlaced, negativePlaced);
            return committed;
        }

        boolean redraw = pending.publish || positive != positiveSlabState || negative != negativeSlabState;
        positiveSlabState = positive;
        negativeSlabState = negative;
        pendingRead = null;
        scheduleGravity(server);
        // 保存形式だけの移行は次の通常保存に任せる。外側が同じなら隣には通知しない。
        if (hasLeafHalf()) LeafDistance.scheduleDouble(server, pos);
        LeafDistance.wakeNeighbors(server, pos, positive, negative);
        if (pending.publish) LeafDistance.wakeNeighbors(server, pos, pending.oldPositive.getDefaultState(), pending.oldNegative.getDefaultState());
        if (pending.publish) server.markDirty(pos);
        if (redraw) server.updateListeners(pos, outer, outer, Block.NOTIFY_LISTENERS);
        if (pending.publish) AbstractDoubleSlabBlock.surfaceChanged(server, pos, outer, pending.oldPositive, pending.oldNegative, positive, negative);
        if (positivePlaced || negativePlaced) AquaticComponents.placed(server, pos, positivePlaced, negativePlaced);
        return true;
    }

    private static BlockState beforeRandomTicks(BlockState state) {
        for (var slot : List.of(AbstractDoubleSlabBlock.POSITIVE_SLAB, AbstractDoubleSlabBlock.NEGATIVE_SLAB)) {
            var variant = state.get(slot);
            if (variant == DoubleSlabVariant.DECAYING_LEAF || variant == DoubleSlabVariant.FARMLAND) {
                state = state.with(slot, DoubleSlabVariant.NON_OPAQUE);
            } else if (variant.hasRandomTicks()) {
                state = state.with(slot, DoubleSlabVariant.NORMAL);
            }
        }
        return state;
    }

    private static boolean readsNeighbors(BlockState state) {
        return state.contains(Properties.SNOWY) || state.contains(Properties.DISTANCE_1_7);
    }

    @Override
    public void setWorld(World world) {
        super.setWorld(world);
        if (world.isClient) pendingRead = null;
    }

    @Override
    public void setCachedState(BlockState state) {
        VerticalSlabAxis previous = axis();
        super.setCachedState(state);
        if (family == Family.VERTICAL && previous != axis()) {
            positiveSlabState = inPair(positiveSlabState, Side.POSITIVE, axis());
            negativeSlabState = inPair(negativeSlabState, Side.NEGATIVE, axis());
        }
    }

    /** 通知より先に両側と外側を揃える。外側が同じ場合も描画と隣の状態を更新する。 */
    public boolean replaceSlabStates(ServerWorld world, BlockState positive, BlockState negative, BlockState outer) {
        return replaceSlabStates(world, positive, negative, outer, true, null);
    }

    public boolean replaceSlabStates(ServerWorld world, BlockState positive, BlockState negative, BlockState outer,
                                     @Nullable Runnable beforeNotify) {
        return replaceSlabStates(world, positive, negative, outer, true, beforeNotify);
    }

    private boolean replaceSlabStates(ServerWorld world, BlockState positive, BlockState negative, BlockState outer,
                                      boolean notifyNeighbors, @Nullable Runnable beforeNotify) {
        BlockState oldOuter = getCachedState();
        BlockState oldPositive = positiveSlabState;
        BlockState oldNegative = negativeSlabState;
        positiveSlabState = positive;
        negativeSlabState = negative;
        boolean committed = outer == oldOuter;
        try {
            if (!committed) committed = world.setBlockState(pos, outer, Block.FORCE_STATE);
        } finally {
            if (!committed) {
                positiveSlabState = oldPositive;
                negativeSlabState = oldNegative;
                if (world.getBlockState(pos) == outer) world.setBlockState(pos, oldOuter, Block.FORCE_STATE);
            }
        }
        if (!committed) return false;
        PendingRead read = pendingRead;
        pendingRead = null;
        if ((read != null || notifyNeighbors) && hasLeafHalf()) LeafDistance.scheduleDouble(world, pos);
        if (read != null && !notifyNeighbors) LeafDistance.wakeNeighbors(world, pos, positive, negative);
        scheduleGravity(world);
        if (beforeNotify != null) beforeNotify.run();
        if (notifyNeighbors) {
            markDirty();
            world.updateListeners(pos, oldOuter, outer, Block.NOTIFY_ALL);
            world.updateNeighbors(pos, outer.getBlock());
            outer.updateNeighbors(world, pos, Block.NOTIFY_LISTENERS);
            Block previousPositive = read != null && read.publish ? read.oldPositive : oldPositive.getBlock();
            Block previousNegative = read != null && read.publish ? read.oldNegative : oldNegative.getBlock();
            AbstractDoubleSlabBlock.surfaceChanged(world, pos, outer, previousPositive, previousNegative, positive, negative);
        } else {
            world.markDirty(pos);
            world.updateListeners(pos, oldOuter, outer, Block.NOTIFY_LISTENERS);
        }
        return true;
    }

    public BlockState getBlockState() {
        return getCachedState();
    }

    public abstract VoxelShape getPositiveOutlineShape();
    public abstract VoxelShape getNegativeOutlineShape();

}
