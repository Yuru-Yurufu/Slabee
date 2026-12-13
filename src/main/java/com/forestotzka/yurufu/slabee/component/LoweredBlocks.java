package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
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
        return fire(state) || LoweredPlants.candidate(state);
    }

    public static boolean lowered(BlockView world, BlockPos pos, BlockState state) {
        return fire(state) ? FireComponents.bottomSlab(world.getBlockState(pos.down())) : LoweredPlants.lowered(world, pos, state);
    }

    public static boolean mayContainAbove(BlockState state) {
        return FireComponents.bottomSlab(state) || LoweredPlants.mayContainPlantAbove(state);
    }

    public static int redrawHeight(BlockView world, BlockPos pos, BlockState before, BlockState after) {
        if (FireComponents.bottomSlab(before) != FireComponents.bottomSlab(after) && fire(world.getBlockState(pos.up()))) return 1;
        return LoweredPlants.redrawHeight(world, pos, before, after);
    }

    public static VoxelShape outline(BlockView world, BlockPos pos, BlockState state, VoxelShape shape) {
        return lowered(world, pos, state) ? shape.offset(0, -DROP, 0) : shape;
    }

    public static @Nullable BlockHitResult raycast(BlockView world, RaycastContext ray, BlockPos pos, BlockState state,
                                                   @Nullable BlockHitResult vanilla) {
        BlockHitResult hit = vanilla;
        if (lowered(world, pos, state)) hit = hitInCell(world, ray, pos, pos, state);
        if (!mayContainAbove(state)) return hit;
        BlockPos above = pos.up();
        BlockState stateAbove = world.getBlockState(above);
        if (!lowered(world, above, stateAbove)) return hit;
        BlockHitResult other = hitInCell(world, ray, pos, above, stateAbove);
        return other != null && (hit == null || ray.getStart().squaredDistanceTo(other.getPos())
                < ray.getStart().squaredDistanceTo(hit.getPos())) ? other : hit;
    }

    private static @Nullable BlockHitResult hitInCell(BlockView world, RaycastContext ray, BlockPos cell, BlockPos owner, BlockState ownerState) {
        Vec3d start = ray.getStart().add(0, DROP, 0);
        Vec3d end = ray.getEnd().add(0, DROP, 0);
        BlockHitResult hit = world.raycastBlock(start, end, owner, ray.getBlockShape(ownerState, world, owner), ownerState);
        if (hit == null) return null;
        Vec3d point = hit.getPos().subtract(0, DROP, 0);
        // 次の高さのセルで先に別のブロックに当たる場合は、そのセルの走査に任せる。
        if (point.y < cell.getY() - 1e-7 || point.y > cell.getY() + 1 + 1e-7) return null;
        return new BlockHitResult(point, hit.getSide(), owner.toImmutable(), hit.isInsideBlock());
    }
}
