package com.forestotzka.yurufu.slabee.a1;

import net.minecraft.block.Blocks;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** バニラの衝突走査の各高さで、隣り合う柱の寄与を同じ初速から一度だけ加える。 */
public final class ColumnContact {
    private static final ColumnField UP = new ColumnField(true, 1, 1);
    private static final ColumnField DOWN = new ColumnField(true, -1, -1);
    private static final ColumnField.Weights NONE = new ColumnField.Weights(0, 0);

    private ColumnContact() {}

    public static boolean apply(World world, BlockPos pos, Entity entity) {
        Box box = entity.getBoundingBox();
        int minX = MathHelper.floor(box.minX + 1e-7), maxX = MathHelper.floor(box.maxX - 1e-7);
        int minZ = MathHelper.floor(box.minZ + 1e-7), maxZ = MathHelper.floor(box.maxZ - 1e-7);
        if (minX == maxX && minZ == maxZ) {
            var field = ColumnField.read(world, pos);
            if (field == null) return false;
            var weights = field.weights(pos, box);
            boolean surface = world.getBlockState(pos.up()).isAir();
            accelerate(entity, surface ? NONE : weights, surface ? weights : NONE);
            return true;
        }

        boolean split = false;
        BlockPos first = null;
        var inside = NONE;
        var surface = NONE;
        var cell = new BlockPos.Mutable();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                cell.set(x, pos.getY(), z);
                // 通常の衝突走査は領域が読み込み済みのときだけここに来る。
                if (!world.isChunkLoaded(cell)) continue;
                var state = world.getBlockState(cell);
                if (!state.isOf(Blocks.BUBBLE_COLUMN)) continue;
                if (first == null) first = cell.toImmutable();
                var field = ColumnField.read(world, cell);
                if (field == null) field = state.get(BubbleColumnBlock.DRAG) ? DOWN : UP;
                else split = true;
                if (!pos.equals(first)) continue;
                var w = field.weights(cell, box);
                if (world.getBlockState(cell.up()).isAir()) surface = surface.plus(w);
                else inside = inside.plus(w);
            }
        }
        if (split && pos.equals(first)) accelerate(entity, inside, surface);
        return split;
    }

    private static void accelerate(Entity entity, ColumnField.Weights inside, ColumnField.Weights surface) {
        Vec3d v = entity.getVelocity();
        double delta = inside.delta(v.y, false);
        if (entity instanceof SurfaceBoat boat && surface.up() + surface.down() > 0) boat.a1$contact(surface);
        else delta += surface.delta(v.y, true);
        if (Math.abs(delta) >= ColumnField.EPSILON) entity.setVelocity(v.x, v.y + delta, v.z);
        if (inside.up() + inside.down() > 0) entity.onLanding();
    }
}
