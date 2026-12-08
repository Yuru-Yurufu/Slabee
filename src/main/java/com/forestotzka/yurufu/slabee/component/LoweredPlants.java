package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SaplingBlock;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.block.enums.SlabType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

/** 草花の座標はバニラのまま、下付き草ハーフに載るときだけ表示と選択位置を下げる。 */
public final class LoweredPlants {
    public static final double DROP = 0.5;

    private LoweredPlants() {}

    public static boolean floor(BlockState state) {
        return state.isOf(ModBlocks.GRASS_SLAB) && state.get(Properties.SLAB_TYPE) == SlabType.BOTTOM;
    }

    public static boolean candidate(BlockState state) {
        return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS) || state.isOf(Blocks.PINK_PETALS)
                || (state.isIn(BlockTags.FLOWERS) && (state.isIn(BlockTags.SMALL_FLOWERS) || state.isIn(BlockTags.TALL_FLOWERS)
                || !Registries.BLOCK.getId(state.getBlock()).getNamespace().equals("minecraft")));
    }

    public static boolean upper(BlockState state) {
        return state.getOrEmpty(Properties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER;
    }

    public static boolean supported(BlockView world, BlockPos pos, BlockState state) {
        if (!candidate(state) || state.getBlock() instanceof SaplingBlock || state.isIn(BlockTags.SAPLINGS)
                || state.getOrEmpty(Properties.HANGING).orElse(false) || !state.getCollisionShape(world, pos).isEmpty()) return false;
        // 下半分を置く時点で、これから生える上半分にも衝突がないことを確かめる。
        return !state.contains(Properties.DOUBLE_BLOCK_HALF) || upper(state)
                || state.with(Properties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER).getCollisionShape(world, pos.up()).isEmpty();
    }

    public static boolean lowered(BlockView world, BlockPos pos, BlockState state) {
        if (!candidate(state)) return false;
        BlockPos below = pos.down();
        BlockState support = world.getBlockState(below);
        if (upper(state)) {
            if (!support.isOf(state.getBlock()) || upper(support) || !floor(world.getBlockState(below.down()))
                    || !supported(world, below, support)) return false;
        } else if (!floor(support)) {
            return false;
        }
        return supported(world, pos, state);
    }

    public static VoxelShape outline(BlockView world, BlockPos pos, BlockState state, VoxelShape shape) {
        return lowered(world, pos, state) ? shape.offset(0, -DROP, 0) : shape;
    }

    /** このセルにはみ出す可能性があるのは、床の上の株か、背の高い植物の上半分だけ。 */
    public static boolean mayContainPlantAbove(BlockState state) {
        return floor(state) || (state.contains(Properties.DOUBLE_BLOCK_HALF) && !upper(state) && candidate(state));
    }

    /** 床だけが入れ替わったとき、その上で焼き直す植物の高さ。 */
    public static int redrawHeight(BlockView world, BlockPos pos, BlockState before, BlockState after) {
        if (floor(before) == floor(after)) return 0;
        BlockPos root = pos.up();
        BlockState plant = world.getBlockState(root);
        if (upper(plant) || !supported(world, root, plant)) return 0;
        if (plant.contains(Properties.DOUBLE_BLOCK_HALF)) {
            BlockState crown = world.getBlockState(root.up());
            if (crown.isOf(plant.getBlock()) && upper(crown)) return 2;
        }
        return 1;
    }

    public static @Nullable BlockHitResult raycast(BlockView world, RaycastContext ray, BlockPos pos, BlockState state,
                                                   @Nullable BlockHitResult vanilla) {
        BlockHitResult hit = vanilla;
        if (lowered(world, pos, state)) hit = hitInCell(world, ray, pos, pos, state);
        if (!mayContainPlantAbove(state)) return hit;
        BlockPos above = pos.up();
        BlockState plant = world.getBlockState(above);
        if (!lowered(world, above, plant)) return hit;
        BlockHitResult other = hitInCell(world, ray, pos, above, plant);
        return other != null && (hit == null || ray.getStart().squaredDistanceTo(other.getPos())
                < ray.getStart().squaredDistanceTo(hit.getPos())) ? other : hit;
    }

    private static @Nullable BlockHitResult hitInCell(BlockView world, RaycastContext ray, BlockPos cell, BlockPos owner, BlockState plant) {
        Vec3d start = ray.getStart().add(0, DROP, 0);
        Vec3d end = ray.getEnd().add(0, DROP, 0);
        BlockHitResult hit = world.raycastBlock(start, end, owner, ray.getBlockShape(plant, world, owner), plant);
        if (hit == null) return null;
        Vec3d point = hit.getPos().subtract(0, DROP, 0);
        // 次の高さのセルで先に床や別の花に当たる場合は、そのセルの走査に任せる。
        if (point.y < cell.getY() - 1e-7 || point.y > cell.getY() + 1 + 1e-7) return null;
        return new BlockHitResult(point, hit.getSide(), owner.toImmutable(), hit.isInsideBlock());
    }
}
