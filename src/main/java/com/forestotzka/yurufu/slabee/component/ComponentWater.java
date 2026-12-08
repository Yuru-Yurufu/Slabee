package com.forestotzka.yurufu.slabee.component;

import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/** 水はセル単位。隣の水は、対象ハーフがその境界に届くときだけ接触する。 */
final class ComponentWater {
    private ComponentWater() {}

    static boolean holdsWater(ComponentRef ref) {
        return ref.isSingle() && ref.state().getFluidState().isIn(FluidTags.WATER);
    }

    static boolean touches(ServerWorld world, ComponentRef ref) {
        if (holdsWater(ref)) return true;
        for (Direction dir : Direction.values()) {
            if (!ref.reachesCellFace(dir)) continue;
            BlockPos adjacent = ref.pos().offset(dir);
            if (world.isChunkLoaded(adjacent) && world.getFluidState(adjacent).isIn(FluidTags.WATER)) return true;
        }
        return false;
    }
}
