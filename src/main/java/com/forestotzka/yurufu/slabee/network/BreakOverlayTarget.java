package com.forestotzka.yurufu.slabee.network;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** Identity of the pair that an active crack overlay belongs to. */
public record BreakOverlayTarget(World world, BlockPos pos, BlockState outer,
                                 @Nullable AbstractDoubleSlabBlockEntity entity, @Nullable Object states) {
    public static @Nullable BreakOverlayTarget capture(World world, BlockPos pos, BlockState state) {
        if (VanillaDoubleSlabs.contains(state)) return new BreakOverlayTarget(world, pos.toImmutable(), state, null, null);
        if (!state.hasBlockEntity() || !(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity entity)) return null;
        var data = entity.getRenderData();
        return data == null ? null : new BreakOverlayTarget(world, pos.toImmutable(), state, entity, data);
    }

    public boolean valid() {
        if (entity == null) return world.getBlockState(pos) == outer;
        return !entity.isRemoved() && entity.getCachedState() == outer && states.equals(entity.getRenderData());
    }
}
