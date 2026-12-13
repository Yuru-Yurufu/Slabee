package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.enums.DoubleSlabVariant;
import com.forestotzka.yurufu.slabee.component.AquaticComponents;
import com.forestotzka.yurufu.slabee.component.BreakTargeting;
import com.forestotzka.yurufu.slabee.component.ComponentLocation;
import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.BubbleSource;
import com.forestotzka.yurufu.slabee.component.ComponentMutations;
import com.forestotzka.yurufu.slabee.component.ComponentReplacement;
import com.forestotzka.yurufu.slabee.component.CopperOxidation;
import com.forestotzka.yurufu.slabee.component.FarmlandComponents;
import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.forestotzka.yurufu.slabee.component.LeafDistance;
import com.forestotzka.yurufu.slabee.component.IceMelting;
import com.forestotzka.yurufu.slabee.component.MutationCause;
import com.forestotzka.yurufu.slabee.component.SpreadingSoil;
import com.forestotzka.yurufu.slabee.component.SupportContact;
import com.forestotzka.yurufu.slabee.falling.ConcretePowderHardening;
import com.forestotzka.yurufu.slabee.state.property.ModProperties;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.PiglinBrain;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.tick.ChunkTickScheduler;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.loot.context.LootContextParameterSet;

public abstract class AbstractDoubleSlabBlock extends BlockWithEntity implements BlockEntityProvider, GrassVegetation {
    public static final IntProperty LIGHT_LEVEL = ModProperties.LIGHT_LEVEL;
    public static final EnumProperty<DoubleSlabVariant> POSITIVE_SLAB = EnumProperty.of("positive_slab", DoubleSlabVariant.class);
    public static final EnumProperty<DoubleSlabVariant> NEGATIVE_SLAB = EnumProperty.of("negative_slab", DoubleSlabVariant.class);
    protected static final VoxelShape DIRT_PATH_COLLISION_SHAPE = Block.createCuboidShape(0.0, 0.0, 0.0, 16.0, 15.0, 16.0);

    protected enum ShapeType {
        FULL,
        POSITIVE,
        NEGATIVE,
        NONE
    }

    protected AbstractDoubleSlabBlock(Settings settings) {
        // 衝突形状は中身で変わるが、ダブルのセル自体は流体で置き換えられない固体。
        super(settings.dynamicBounds().solid());
        this.setDefaultState(this.getDefaultState()
                .with(LIGHT_LEVEL, 0)
                .with(POSITIVE_SLAB, DoubleSlabVariant.NORMAL)
                .with(NEGATIVE_SLAB, DoubleSlabVariant.NORMAL));
    }

    @Override
    protected abstract MapCodec<? extends AbstractDoubleSlabBlock> getCodec();

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(LIGHT_LEVEL).add(POSITIVE_SLAB).add(NEGATIVE_SLAB);
    }

    @Override
    public abstract @Nullable BlockEntity createBlockEntity(BlockPos pos, BlockState state);

    /** 外側の設置通知は、両側の状態が揃ってから1回だけ出す。 */
    public static @Nullable BlockState stack(World world, BlockPos pos, BlockState existing, BlockState added,
                                            boolean existingPositive, BlockState outer) {
        // Stacking displaces the single's water. Resolve contact while that fluid is still available.
        boolean water = existing.getFluidState().isIn(FluidTags.WATER);
        BlockState retained = ConcretePowderHardening.single(world, pos, existing, water);
        added = ConcretePowderHardening.single(world, pos, added, water);
        BlockState positive = existingPositive ? retained : added;
        BlockState negative = existingPositive ? added : retained;
        BlockState state = SlabeeUtils.getAbstractState(positive, negative, outer);
        if (!world.setBlockState(pos, state, Block.FORCE_STATE)) return null;
        if (world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity && entity.setSlabs(positive, negative, !existingPositive, existingPositive)) {
            if (world instanceof ServerWorld && negative.isOf(ModBlocks.FARMLAND_SLAB)) {
                world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(entity.getNegativeSlabState()));
            }
            return entity.getCachedState();
        }
        world.setBlockState(pos, existing, Block.FORCE_STATE);
        return null;
    }

    @Override
    public float calcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView view, BlockPos pos) {
        BlockEntity blockEntity = view.getBlockEntity(pos);
        if (!(blockEntity instanceof AbstractDoubleSlabBlockEntity entity)) {
            return 0.0F;
        }

        BlockState positiveState = entity.getPositiveSlabState();
        BlockState negativeState = entity.getNegativeSlabState();

        if (player.isSneaking()) {
            if (isLookingPositiveHalf(player, view, pos, state)) {
                return DoubleSlabUtils.getMiningSpeed(positiveState, positiveState, player, view, pos);
            } else {
                return DoubleSlabUtils.getMiningSpeed(negativeState, negativeState, player, view, pos);
            }
        } else {
            return DoubleSlabUtils.getMiningSpeed(positiveState, negativeState, player, view, pos);
        }
    }

    @Override
    public BlockState onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        if (state.isIn(BlockTags.GUARDED_BY_PIGLINS)) {
            PiglinBrain.onGuardedBlockInteracted(player, false);
        }

        world.emitGameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Emitter.of(player, state));
        return state;
    }

    /**
     * スニーク中に壊すハーフが POSITIVE 側（上・東・南）か。サーバーとクライアントで同じ計算をする（{@link BreakTargeting}）。
     */
    private static boolean isLookingPositiveHalf(PlayerEntity player, BlockView view, BlockPos pos, BlockState state) {
        return ComponentLookup.resolve(view, pos, state)
                .map(container -> BreakTargeting.select(player, container).location() == ComponentLocation.POSITIVE)
                .orElse(false);
    }

    @Override
    protected List<ItemStack> getDroppedStacks(BlockState state, LootContextParameterSet.Builder builder) {
        if (!(builder.getOptional(LootContextParameters.BLOCK_ENTITY) instanceof AbstractDoubleSlabBlockEntity entity)
                || !entity.hasDecodedPair()) return List.of();
        // 爆発半径・道具・破壊者は両側に渡し、コンテナの NBT は渡さない。
        builder.addOptional(LootContextParameters.BLOCK_ENTITY, null);
        try {
            var drops = new ArrayList<>(entity.getPositiveSlabState().getDroppedStacks(builder));
            drops.addAll(entity.getNegativeSlabState().getDroppedStacks(builder));
            return drops;
        } finally {
            builder.add(LootContextParameters.BLOCK_ENTITY, entity).add(LootContextParameters.BLOCK_STATE, state);
        }
    }

    @Override
    protected void onStacksDropped(BlockState state, ServerWorld world, BlockPos pos, ItemStack tool, boolean dropExperience) {
        if (dropExperience && world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity && entity.hasDecodedPair()) {
            entity.getPositiveSlabState().onStacksDropped(world, pos, tool, true);
            entity.getNegativeSlabState().onStacksDropped(world, pos, tool, true);
        }
    }

    @Override
    protected BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    protected boolean hasSidedTransparency(BlockState state) {
        return true;
    }

    @Override
    protected float getAmbientOcclusionLightLevel(BlockState state, BlockView world, BlockPos pos) {
        boolean positiveSeeThrough = DoubleSlabUtils.isPositiveSeeThrough(state);
        boolean negativeSeeThrough = DoubleSlabUtils.isNegativeSeeThrough(state);
        if (positiveSeeThrough || negativeSeeThrough) {
            return 1.0f;
        } else {
            float f = 0.0f;
            if (world.getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData entity) {
                if (ModBlockMap.toSlab(entity.getPositiveSlabState().getBlock()) == ModBlocks.SOUL_SAND_SLAB) f += 0.1f;
                if (ModBlockMap.toSlab(entity.getNegativeSlabState().getBlock()) == ModBlocks.SOUL_SAND_SLAB) f += 0.1f;
            }
            return f;
        }
    }

    protected ShapeType calcCullingShapeType(BlockState state) {
        boolean positiveSeeThrough = DoubleSlabUtils.isPositiveSeeThrough(state);
        boolean negativeSeeThrough = DoubleSlabUtils.isNegativeSeeThrough(state);
        if (positiveSeeThrough && negativeSeeThrough) {
            return ShapeType.NONE;
        } else if (positiveSeeThrough) {
            return ShapeType.NEGATIVE;
        } else if (negativeSeeThrough) {
            return ShapeType.POSITIVE;
        } else {
            return ShapeType.FULL;
        }
    }

    protected static ShapeType calcLightingShapeType(BlockState state) {
        boolean positiveOpaque = DoubleSlabUtils.isPositiveOpaque(state);
        boolean negativeOpaque = DoubleSlabUtils.isNegativeOpaque(state);
        if (positiveOpaque && negativeOpaque) {
            return ShapeType.FULL;
        } else if (positiveOpaque) {
            return ShapeType.POSITIVE;
        } else if (negativeOpaque) {
            return ShapeType.NEGATIVE;
        } else {
            return ShapeType.NONE;
        }
    }

    @Override
    public void onLandedUpon(World world, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
        if (world instanceof ServerWorld server && contains(state, DoubleSlabVariant.FARMLAND)) {
            FarmlandComponents.land(server, pos, state, entity, fallDistance);
        }
        super.onLandedUpon(world, state, pos, entity, fallDistance);
    }

    @Override
    public void onSteppedOn(World world, BlockPos pos, BlockState state, Entity entity) {
        SupportContact.stepOnMagma(world, pos, state, entity);
        super.onSteppedOn(world, pos, state, entity);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity halves
                ? halves.collisionShape(world, pos, context) : VoxelShapes.fullCube();
    }

    @Override
    protected boolean hasRandomTicks(BlockState state) {
        return state.get(POSITIVE_SLAB).hasRandomTicks() || state.get(NEGATIVE_SLAB).hasRandomTicks();
    }

    private static boolean contains(BlockState state, DoubleSlabVariant variant) {
        return state.get(POSITIVE_SLAB) == variant || state.get(NEGATIVE_SLAB) == variant;
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        if (contains(state, DoubleSlabVariant.ICE)) IceMelting.tick(world, pos, state);
        if (contains(state, DoubleSlabVariant.SPREADABLE)) SpreadingSoil.tick(world, pos, random);
        if (contains(state, DoubleSlabVariant.OXIDIZABLE)) CopperOxidation.tick(world, pos, random);
        if (contains(state, DoubleSlabVariant.DECAYING_LEAF)) LeafDistance.decay(world, pos);
        if (contains(state, DoubleSlabVariant.FARMLAND)) {
            // A partner (e.g. melting ice) can leave a waterlogged single in this tick.
            BlockState current = world.getBlockState(pos);
            if (FarmlandComponents.farmland(current) || (current.isOf(this) && contains(current, DoubleSlabVariant.FARMLAND))) {
                FarmlandComponents.randomTick(world, pos, current);
            }
        }
    }

    private static final int SCHEDULED_TICK_DELAY = 20;

    protected void scheduledTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        if (world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity slabs && slabs.hasPendingRead()) {
            if (!slabs.finishLoading(world, world.getChunkManager().isTickingFutureReady(ChunkPos.toLong(pos)))) return;
            state = world.getBlockState(pos);
            if (!state.isOf(this)) return;
        }
        List<ComponentReplacement> paths = blockedPaths(world, pos, state);
        if (!paths.isEmpty()) {
            var result = ComponentMutations.replaceComponents(world, pos, paths, MutationCause.natural());
            for (int i = 0; i < result.replaced().size(); i++) {
                pushEntitiesUpBeforeBlockChange(paths.get(i).ref().state(), result.replaced().get(i).state(), world, pos);
            }
        }
        BlockState above = world.getBlockState(pos.up());
        if (above.isOf(Blocks.BUBBLE_COLUMN) || (above.isOf(Blocks.WATER) && hasSource(world, pos))) {
            BubbleColumnBlock.update(world, pos.up(), world.getBlockState(pos));
        }
    }

    private static List<ComponentReplacement> blockedPaths(WorldAccess world, BlockPos pos, BlockState state) {
        if (!(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity)
                || !(isPath(entity.getPositiveSlabState()) || isPath(entity.getNegativeSlabState()))) {
            return List.of();
        }
        return ComponentLookup.resolve(world, pos, state).stream()
                .flatMap(container -> container.components().stream())
                .filter(ref -> isPath(ref.state()) && !ref.state().canPlaceAt(world, pos))
                .map(ref -> new ComponentReplacement(ref, Blocks.DIRT)).toList();
    }

    private static boolean isPath(BlockState state) {
        return state.isOf(ModBlocks.DIRT_PATH_SLAB) || state.isOf(ModBlocks.DIRT_PATH_VERTICAL_SLAB);
    }

    public void scheduledCoralTick(ServerWorld world, BlockPos pos) {
        if (world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity
                && (!entity.hasPendingRead() || entity.finishLoading(world, true)) && entity.hasAquaticHalf()) {
            AquaticComponents.coralTick(world, pos);
        }
    }

    @Override
    protected void neighborUpdate(BlockState state, World world, BlockPos pos, Block block, BlockPos from, boolean notify) {
        super.neighborUpdate(state, world, pos, block, from, notify);
        if (world instanceof ServerWorld server && world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity && entity.hasAquaticHalf()) {
            AquaticComponents.neighborChanged(server, pos);
        }
    }

    protected BlockState getStateForNeighborUpdate(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
        if (world instanceof ServerWorld server && world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity) {
            entity.updateMushroomFaces(server, direction, neighborState, neighborPos);
            if (entity.hasLeafHalf()) LeafDistance.scheduleDouble(server, pos);
            if (entity.hasAquaticHalf()) AquaticComponents.scheduleCoral(server, pos);
            if (direction != Direction.DOWN && neighborState.getFluidState().isIn(FluidTags.WATER) && entity.hasPowderHalf()) {
                ComponentLookup.resolve(world, pos).ifPresent(cell -> ConcretePowderHardening.harden(server, cell));
                state = world.getBlockState(pos);
            }
            if (direction == Direction.DOWN) entity.scheduleGravity(server);
            if (direction == Direction.UP) entity.refreshSnow(server, neighborState.isIn(BlockTags.SNOW));
        }
        if (direction == Direction.UP && world instanceof ServerWorld server && contains(state, DoubleSlabVariant.FARMLAND)) {
            FarmlandComponents.scheduleCoverCheck(server, pos, state);
        }
        if (direction == Direction.UP && world instanceof ServerWorld server
                && !blockedPaths(world, pos, state).isEmpty()) {
            // 同じ位置・ブロックの tick は重複登録できない。遅い泡の予定だけを前倒しする。
            if (server.getBlockTickScheduler().isQueued(pos, this)
                    && server.getWorldChunk(pos).getBlockTickScheduler() instanceof ChunkTickScheduler<Block> ticks) {
                ticks.removeTicksIf(t -> t.pos().equals(pos) && t.type() == this && t.triggerTick() > server.getTime() + 1);
            }
            world.scheduleBlockTick(pos, this, 1);
        } else if (direction == Direction.UP && neighborState.isOf(Blocks.WATER) && hasSource(world, pos)) {
            world.scheduleBlockTick(pos, this, SCHEDULED_TICK_DELAY);
        }

        return super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
    }

    private static boolean hasSource(WorldAccess world, BlockPos pos) {
        var field = BubbleSource.atBase(world, pos, world.getBlockState(pos));
        return field != null && field.active();
    }

    // 中身が確定してから、発生源のすぐ上の水だけに既存の更新を予約する。
    static void surfaceChanged(ServerWorld world, BlockPos pos, BlockState outer, Block oldTop, Block oldOther,
                               BlockState top, BlockState other) {
        if ((oldTop != top.getBlock() && FarmlandComponents.farmland(top))
                || (oldOther != other.getBlock() && FarmlandComponents.farmland(other))) {
            FarmlandComponents.scheduleCoverCheck(world, pos, outer);
        }
        boolean vertical = outer.getBlock() instanceof DoubleVerticalSlabBlock;
        if (((top.getBlock() != oldTop && isPath(top)) || (other.getBlock() != oldOther && isPath(other)))
                && !blockedPaths(world, pos, outer).isEmpty()) {
            world.scheduleBlockTick(pos, outer.getBlock(), 1);
        }
        if ((oldTop != top.getBlock() && (BubbleSource.isSourceHalf(oldTop) || BubbleSource.isSourceHalf(top.getBlock())))
                || (vertical && oldOther != other.getBlock() && (BubbleSource.isSourceHalf(oldOther) || BubbleSource.isSourceHalf(other.getBlock())))) {
            BlockState above = world.getBlockState(pos.up());
            if (above.isOf(Blocks.WATER) || above.isOf(Blocks.BUBBLE_COLUMN)) {
                world.scheduleBlockTick(pos, outer.getBlock(), SCHEDULED_TICK_DELAY);
            }
        }
    }

    protected VoxelShape getSidesShape(BlockState state, BlockView world, BlockPos pos) {
        return VoxelShapes.fullCube();
    }

    protected VoxelShape getCameraCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return VoxelShapes.fullCube();
    }

}
