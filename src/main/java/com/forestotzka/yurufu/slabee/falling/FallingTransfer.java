package com.forestotzka.yurufu.slabee.falling;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.block.enums.VerticalSlabAxis;
import com.forestotzka.yurufu.slabee.component.*;
import com.forestotzka.yurufu.slabee.mixin.FallingBlockFactory;
import net.minecraft.block.*;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.item.AutomaticItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.*;
import net.minecraft.world.GameRules;

import java.util.Optional;
import java.util.function.Predicate;

public final class FallingTransfer {
    // A falling entity can stop precisely on an integer or half-block boundary.
    private static final double CONTACT_EPSILON = 1.0E-6;

    private FallingTransfer() {}

    /** Re-read after a transfer: the other ref in the snapshot may now be a Single. */
    public static void supportChanged(ServerWorld world, BlockPos pos) {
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

    /** Vanilla has already moved the entity. Return true only when this transfer owns the end of the tick. */
    public static boolean afterMove(ServerWorld world, FallingBlockEntity entity, FallingPayload payload) {
        BlockPos at = entity.getBlockPos();
        if (at.getY() < world.getBottomY()) {
            entity.discard();
            return true;
        }
        if (!entity.isOnGround() || world.getBlockState(at).isOf(Blocks.MOVING_PISTON)) return false;

        boolean placed = land(world, entity, at, payload);
        entity.discard();
        if (!placed && entity.dropItem && world.getGameRules().getBoolean(GameRules.DO_ENTITY_DROPS)) {
            entity.dropItem(payload.state().getBlock());
        }
        return true;
    }

    private static boolean land(ServerWorld world, FallingBlockEntity entity, BlockPos at, FallingPayload payload) {
        Direction side = payload.side();
        var partner = landingPartner(world, entity, at, side);
        if (partner.isPresent()) return merge(world, partner.get(), payload.state());

        // Ordinary placement uses the cell where vanilla's full-width carrier stopped.
        var current = world.getBlockState(at);
        var placement = new AutomaticItemPlacementContext(world, at, Direction.DOWN, ItemStack.EMPTY, Direction.UP);
        var single = ComponentGeometry.normalizeDoubleState(payload.state(), side.getAxis().isVertical() ? Direction.DOWN : side);
        if (!current.canReplace(placement) || !single.canPlaceAt(world, at)
                || FallingBlock.canFallThrough(world.getBlockState(at.down()))) return false;
        var fluid = current.getFluidState();
        return world.setBlockState(at, single.with(Properties.WATERLOGGED, fluid.isStill() && fluid.isIn(FluidTags.WATER)), Block.NOTIFY_ALL);
    }

    private static Optional<ComponentRef> landingPartner(ServerWorld world, FallingBlockEntity entity, BlockPos at, Direction side) {
        if (side.getAxis().isVertical()) {
            return ComponentLookup.get(world, at, ComponentLocation.SINGLE)
                    .filter(other -> other.side() == Direction.DOWN && other.sourceBlock() != null);
        }

        var feet = contactBox(entity);
        var below = at.down();
        var support = world.getBlockState(below);
        if (restsOn(world, below, support, feet)) {
            var lower = verticalPartner(world, entity, below, feet, side);
            if (lower.isPresent()) return lower;
        }
        // Two halves can reach the same cell in one tick. The first arrival has already
        // installed the partner when the second stops on the floor in its free slot.
        return verticalPartner(world, entity, at, feet, side)
                .filter(other -> restsOn(world, at, other.state(), feet) || restsOn(world, below, support, feet));
    }

    private static Optional<ComponentRef> verticalPartner(ServerWorld world, FallingBlockEntity entity,
                                                          BlockPos target, Box feet, Direction side) {
        return ComponentLookup.get(world, target, ComponentLocation.SINGLE)
                .filter(other -> other.side() == side.getOpposite() && other.sourceBlock() != null)
                .filter(other -> verticalHalfFits(world, entity, target, feet, side));
    }

    private static Box contactBox(FallingBlockEntity entity) {
        var box = entity.getBoundingBox();
        return new Box(box.minX, box.minY - CONTACT_EPSILON, box.minZ, box.maxX, box.minY + CONTACT_EPSILON, box.maxZ);
    }

    private static boolean restsOn(ServerWorld world, BlockPos pos, BlockState state, Box feet) {
        return state.getCollisionShape(world, pos).getBoundingBoxes().stream().map(box -> box.offset(pos))
                .anyMatch(box -> box.maxY <= feet.maxY && box.intersects(feet));
    }

    private static boolean verticalHalfFits(ServerWorld world, FallingBlockEntity entity, BlockPos target, Box feet, Direction side) {
        var halfFeet = feet.shrink(-side.getOffsetX() * feet.getLengthX() / 2, 0, -side.getOffsetZ() * feet.getLengthZ() / 2);
        // Check the depth of the destination slot as well as its lip when falling diagonally.
        var slot = new Box(halfFeet.minX, target.getY() + CONTACT_EPSILON, halfFeet.minZ,
                halfFeet.maxX, target.getY() + 1 - CONTACT_EPSILON, halfFeet.maxZ);
        return !world.getBlockCollisions(entity, slot).iterator().hasNext();
    }

    private static boolean merge(ServerWorld world, ComponentRef other, BlockState state) {
        var at = other.pos();
        var current = other.state();
        Direction side = other.side().getOpposite();
        BlockState partner = ComponentGeometry.normalizeDoubleState(current, other.side());
        BlockState arriving = ComponentGeometry.normalizeDoubleState(state, side);
        boolean positive = side.getDirection() == Direction.AxisDirection.POSITIVE;
        var first = positive ? arriving : partner;
        var second = positive ? partner : arriving;
        var outer = side.getAxis().isVertical() ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState()
                : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK.getDefaultState().with(DoubleVerticalSlabBlock.AXIS,
                        side.getAxis() == Direction.Axis.X ? VerticalSlabAxis.X : VerticalSlabAxis.Z);
        var summary = SlabeeUtils.getAbstractState(first, second, outer);
        if (!world.setBlockState(at, summary, Block.FORCE_STATE)) return false;
        if (world.getBlockEntity(at) instanceof AbstractDoubleSlabBlockEntity be && be.replaceSlabStates(world, first, second, summary)) return true;
        if (world.getBlockState(at) == summary) world.setBlockState(at, current, Block.NOTIFY_ALL);
        return false;
    }
}
