package com.forestotzka.yurufu.slabee.gametest.falling;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import com.forestotzka.yurufu.slabee.gametest.mixin.FallingBlockFactory;
import net.minecraft.block.*;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

import java.util.function.Predicate;

public final class FallingTransfer {
    private FallingTransfer() {}

    /** Re-read after a transfer: the other ref in the snapshot may now be a Single. */
    static void supportChanged(ServerWorld world, BlockPos pos) {
        var cell = ComponentLookup.resolve(world, pos);
        if (cell.isEmpty()) return;
        for (var ref : cell.get().components()) {
            if (start(world, ref, world::spawnEntity) && !ref.isSingle()) {
                ComponentLookup.get(world, pos, ComponentLocation.SINGLE).ifPresent(next -> start(world, next, world::spawnEntity));
                return;
            }
        }
    }

    public static boolean start(ServerWorld world, ComponentRef ref, Predicate<FallingBlockEntity> spawn) {
        if (!FallingPayload.accepts(ref.block()) || ComponentLookup.get(world, ref.pos(), ref.location()).filter(ref::equals).isEmpty()
                || supported(world, ref)) return false;
        var p = FallingPayload.from(ref);
        var at = ref.pos();
        var entity = FallingBlockFactory.slabee$create(world, at.getX() + .5, at.getY(), at.getZ() + .5, p.state());
        ((FallingCarrier) entity).slabee$carry(p);
        // spawnFromBlock clears the entire cell. Reserve a carrier first, then commit only the selected ref.
        if (!spawn.test(entity)) return false;
        if (entity.isAlive() && !supported(world, ref)
                && ComponentMutations.removeComponent(world, ref, MutationCause.fallingTransfer()).changed()) return true;
        entity.discard();
        return false;
    }

    private static boolean supported(ServerWorld world, ComponentRef ref) {
        if (!ref.isSingle() && ref.side() == Direction.UP) return true;
        var below = ref.pos().down();
        var halves = ComponentLookup.resolve(world, below);
        if (halves.isEmpty()) return !FallingBlock.canFallThrough(world.getBlockState(below));
        return halves.get().components().stream().anyMatch(other -> other.reachesCellFace(Direction.UP)
                && (ref.axis().isVertical() || ref.side().getOpposite() != other.side()));
    }

    public enum Step { FLYING, PLACED, HOLD }

    /** Called after vanilla gravity and collision movement, before vanilla's full-cell landing/drop. */
    public static Step afterMove(ServerWorld world, FallingBlockEntity entity, FallingPayload p) {
        BlockPos at = entity.getBlockPos();
        BlockState hardened = p.hardened();
        BlockPos water = hardened == p.state() ? null : enteredWater(world, entity);
        if (water != null) {
            at = water;
        } else if (at.getY() < world.getBottomY()) {
            entity.setPosition(entity.getX(), world.getBottomY(), entity.getZ());
            return Step.HOLD;
        } else if (!entity.isOnGround()) {
            return entity.timeFalling >= 600 ? Step.HOLD : Step.FLYING;
        }

        // The vanilla carrier is a full cell wide. Its feet stop above a complementing vertical half.
        var below = at.down();
        if (water == null && !p.axis().isVertical() && complementary(world, below, p)) at = below;
        var state = world.getFluidState(at).isIn(FluidTags.WATER) ? hardened : p.state();
        if (complementary(world, at, p)) return merge(world, at, state, p) ? Step.PLACED : Step.HOLD;
        var old = world.getBlockState(at);
        if (!old.isAir() && !old.isOf(Blocks.WATER)) return Step.HOLD;
        var single = state.with(Properties.WATERLOGGED, old.getFluidState().isStill() && old.getFluidState().isIn(FluidTags.WATER));
        return world.setBlockState(at, single, Block.NOTIFY_ALL) ? Step.PLACED : Step.HOLD;
    }

    private static BlockPos enteredWater(ServerWorld world, FallingBlockEntity entity) {
        if (entity.getVelocity().lengthSquared() > 1) {
            var from = new Vec3d(entity.prevX, entity.prevY, entity.prevZ);
            var hit = world.raycast(new RaycastContext(from, entity.getPos(), RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.SOURCE_ONLY, entity));
            if (hit.getType() != HitResult.Type.MISS && world.getFluidState(hit.getBlockPos()).isIn(FluidTags.WATER)) {
                return hit.getBlockPos();
            }
        }
        return world.getFluidState(entity.getBlockPos()).isIn(FluidTags.WATER) ? entity.getBlockPos() : null;
    }

    private static boolean complementary(ServerWorld world, BlockPos at, FallingPayload p) {
        return ComponentLookup.get(world, at, ComponentLocation.SINGLE)
                .filter(other -> other.side() == p.side().getOpposite()).isPresent();
    }

    private static boolean merge(ServerWorld world, BlockPos at, BlockState arriving, FallingPayload p) {
        BlockState current = world.getBlockState(at);
        // The spike has no adapter for storing a foreign destination half in a new Double.
        if (ModBlockMap.toOriginal(current.getBlock()) == null) return false;
        BlockState partner = ComponentGeometry.normalizeDoubleState(current, p.side().getOpposite());
        boolean positive = p.side().getDirection() == Direction.AxisDirection.POSITIVE;
        var first = positive ? arriving : partner;
        var second = positive ? partner : arriving;
        var outer = p.axis().isVertical() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                        p.axis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
        var summary = SlabeeUtils.getAbstractState(first, second, outer);
        if (!world.setBlockState(at, summary, Block.FORCE_STATE)) return false;
        if (world.getBlockEntity(at) instanceof AbstractDoubleSlabBlockEntity be && be.replaceSlabStates(world, first, second, summary)) return true;
        world.setBlockState(at, current, Block.NOTIFY_ALL);
        return false;
    }
}
