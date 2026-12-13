package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CarpetBlock;
import net.minecraft.block.SnowBlock;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

/** 上のセルに保存し、下付きハーフの高さに表示するブロック。 */
public final class LoweredBlocks {
    public static final double DROP = .5;

    private LoweredBlocks() {}

    public static boolean fire(BlockState state) {
        return state.isOf(Blocks.FIRE) || state.isOf(Blocks.SOUL_FIRE);
    }

    public static boolean candidate(BlockState state) {
        return cover(state) || fire(state) || FarmlandCrops.crop(state) || LoweredPlants.candidate(state);
    }

    public static boolean lowered(BlockView world, BlockPos pos, BlockState state) {
        return drop(world, pos, state) != 0;
    }

    public static boolean cover(BlockState state) {
        return state.isOf(Blocks.SNOW) || state.getBlock() instanceof CarpetBlock;
    }

    public static boolean fullSnow(BlockState state) {
        return state.isOf(Blocks.SNOW) && state.get(SnowBlock.LAYERS) == 8;
    }

    /** Distance from the stored block's base to its visible support surface. */
    public static double drop(BlockView world, BlockPos pos, BlockState state) {
        if (!cover(state)) return loweredContact(world, pos, state) ? DROP : 0;
        BlockPos floor = pos.down();
        return supportDrop(world, floor, world.getBlockState(floor));
    }

    private static double supportDrop(BlockView world, BlockPos floor, BlockState support) {
        // A layer placed on eight layers (or a carpet on that stack) inherits the same offset.
        if (fullSnow(support)) {
            var cursor = floor.mutableCopy();
            do {
                support = world.getBlockState(cursor.move(Direction.DOWN));
            } while (fullSnow(support));
            floor = cursor;
        }
        if (support.getBlock() instanceof AbstractDoubleSlabBlock) {
            if (!(world.getBlockEntityRenderData(floor) instanceof DoubleSlabRenderData halves) || !halves.exposesMud()) return 0;
            double top = Math.max(halves.positive().getOutlineShape(world, floor).getMax(Direction.Axis.Y),
                    halves.negative().getOutlineShape(world, floor).getMax(Direction.Axis.Y));
            return 1 - top;
        }
        if (!FireComponents.bottomSlab(support) && !mud(support)) return 0;
        var surface = support.getOutlineShape(world, floor);
        return surface.isEmpty() ? 0 : Math.max(0, 1 - surface.getMax(Direction.Axis.Y));
    }

    // Fire and plants have contact effects separate from solid walking surfaces.
    public static boolean loweredContact(BlockView world, BlockPos pos, BlockState state) {
        if (fire(state)) return FireComponents.bottomSlab(world.getBlockState(pos.down()));
        return FarmlandCrops.lowered(world, pos, state) || LoweredPlants.lowered(world, pos, state);
    }

    public static boolean mayContainContactAbove(BlockState state) {
        return FireComponents.bottomSlab(state) || LoweredPlants.mayContainPlantAbove(state)
                || (state.isOf(Blocks.PITCHER_CROP) && !LoweredPlants.upper(state));
    }

    private static boolean mud(BlockState state) {
        return state.isOf(ModBlocks.MUD_SLAB) || state.isOf(ModBlocks.MUD_VERTICAL_SLAB);
    }

    public static boolean mayContainAbove(BlockState state) {
        return fullSnow(state) || mayContainContactAbove(state) || mud(state) || state.getBlock() instanceof AbstractDoubleSlabBlock;
    }

    public static int redrawHeight(BlockView world, BlockPos pos, BlockState before, BlockState after) {
        // A component packet can change the floor height while the Double's outer state stays identical.
        boolean pair = before.getBlock() instanceof AbstractDoubleSlabBlock || after.getBlock() instanceof AbstractDoubleSlabBlock;
        if (before == after && !pair) return 0;
        if (pair || mud(before) || mud(after) || FireComponents.bottomSlab(before) || FireComponents.bottomSlab(after)
                || fullSnow(before) != fullSnow(after)) {
            int height = 0;
            BlockPos.Mutable above = pos.mutableCopy().move(Direction.UP);
            BlockState next = world.getBlockState(above);
            if (cover(next) && (pair || supportDrop(world, pos, before) != supportDrop(world, pos, after))) {
                while (fullSnow(next)) {
                    height++;
                    next = world.getBlockState(above.move(Direction.UP));
                }
                return cover(next) ? height + 1 : height;
            }
        }
        if (FireComponents.bottomSlab(before) != FireComponents.bottomSlab(after) && fire(world.getBlockState(pos.up()))) return 1;
        if (FarmlandCrops.bottomBed(before) != FarmlandCrops.bottomBed(after)) {
            BlockState root = world.getBlockState(pos.up());
            if (FarmlandCrops.crop(root) && !LoweredPlants.upper(root)) {
                BlockState crown = world.getBlockState(pos.up(2));
                return crown.isOf(root.getBlock()) && LoweredPlants.upper(crown) ? 2 : 1;
            }
        }
        return LoweredPlants.redrawHeight(world, pos, before, after);
    }

    public static VoxelShape outline(BlockView world, BlockPos pos, BlockState state, VoxelShape shape) {
        double drop = drop(world, pos, state);
        return drop == 0 ? shape : shape.offset(0, -drop, 0);
    }

    /** Only blocks with a walking surface need to enter the collision iterator's margin. */
    public static boolean collisionCandidate(BlockState state) {
        return cover(state) || state.isOf(Blocks.PITCHER_CROP);
    }

    public static VoxelShape collision(BlockView world, BlockPos pos, BlockState state, VoxelShape shape) {
        return collisionCandidate(state) && !shape.isEmpty() ? outline(world, pos, state, shape) : shape;
    }

    public static @Nullable BlockHitResult raycast(BlockView world, RaycastContext ray, BlockPos pos, BlockState state,
                                                   @Nullable BlockHitResult vanilla) {
        BlockHitResult hit = vanilla;
        double drop = drop(world, pos, state);
        if (drop != 0) hit = hitInCell(world, ray, pos, pos, state, drop);
        if (!mayContainAbove(state)) return hit;
        BlockPos above = pos.up();
        BlockState stateAbove = world.getBlockState(above);
        double aboveDrop = drop(world, above, stateAbove);
        if (aboveDrop == 0) return hit;
        BlockHitResult other = hitInCell(world, ray, pos, above, stateAbove, aboveDrop);
        return other != null && (hit == null || ray.getStart().squaredDistanceTo(other.getPos())
                < ray.getStart().squaredDistanceTo(hit.getPos())) ? other : hit;
    }

    private static @Nullable BlockHitResult hitInCell(BlockView world, RaycastContext ray, BlockPos cell, BlockPos owner, BlockState ownerState, double drop) {
        Vec3d start = ray.getStart().add(0, drop, 0);
        Vec3d end = ray.getEnd().add(0, drop, 0);
        BlockHitResult hit = world.raycastBlock(start, end, owner, ray.getBlockShape(ownerState, world, owner), ownerState);
        if (hit == null) return null;
        Vec3d point = hit.getPos().subtract(0, drop, 0);
        // 次の高さのセルで先に別のブロックに当たる場合は、そのセルの走査に任せる。
        if (point.y < cell.getY() - 1e-7 || point.y > cell.getY() + 1 + 1e-7) return null;
        return new BlockHitResult(point, hit.getSide(), owner.toImmutable(), hit.isInsideBlock());
    }
}
