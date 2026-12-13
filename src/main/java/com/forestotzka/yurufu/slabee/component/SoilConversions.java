package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.*;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public final class SoilConversions {
    private SoilConversions() {}

    public static boolean pour(ServerWorld world, ComponentRef half, MutationCause cause) {
        return half.sourceBlock() != null && half.sourceBlock().getDefaultState().isIn(BlockTags.CONVERTABLE_TO_MUD)
                && ComponentMutations.replaceComponent(world, half, Blocks.MUD, cause).changed();
    }

    /** Project the stalactite's actual horizontal offset through its ceiling onto the underside of the source cell. */
    public static @Nullable ComponentRef drainedMud(World world, BlockPos source, BlockState state) {
        var cell = ComponentLookup.resolve(world, source, state);
        if (cell.isEmpty() || world.getDimension().ultrawarm()) return null;
        BlockPos ceiling = source.down(), spike = ceiling.down();
        var offset = world.getBlockState(spike).getModelOffset(world, spike);
        var point = Vec3d.ofBottomCenter(source).add(offset.x, 0, offset.z);
        var half = cell.get().selectByPoint(point);
        if (half.sourceBlock() != Blocks.MUD || !half.reachesCellFace(Direction.DOWN)
                || !onFootprint(half.worldBox(), point)) return null;
        // A column through the ceiling must join both surfaces, including lowered mud and internal gaps.
        var support = world.getBlockState(ceiling).getCollisionShape(world, ceiling);
        var gaps = VoxelShapes.combineAndSimplify(VoxelShapes.fullCube(), support, BooleanBiFunction.ONLY_FIRST);
        var local = point.subtract(Vec3d.of(ceiling));
        for (Box gap : gaps.getBoundingBoxes()) {
            if (onFootprint(gap, local)) return null;
        }
        return half;
    }

    private static boolean onFootprint(Box box, Vec3d point) {
        return point.x >= box.minX && point.x <= box.maxX && point.z >= box.minZ && point.z <= box.maxZ;
    }
}
