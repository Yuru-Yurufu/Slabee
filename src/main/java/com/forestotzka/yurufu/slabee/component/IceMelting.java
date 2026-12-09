package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.*;
import net.minecraft.fluid.Fluids;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;

public final class IceMelting {
    private IceMelting() {}

    public static void tick(ServerWorld world, BlockPos pos, BlockState state) {
        if (world.getBlockState(pos) != state) return;
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock) && !state.isOf(ModBlocks.ICE_SLAB)
                && !state.isOf(ModBlocks.ICE_VERTICAL_SLAB)) return;
        if (world.getLightLevel(LightType.BLOCK, pos) <= 11 - Blocks.ICE.getDefaultState().getOpacity(world, pos)) return;
        BlockState result = world.getDimension().ultrawarm() ? Blocks.AIR.getDefaultState() : Blocks.WATER.getDefaultState();
        if (state.getBlock() instanceof AbstractDoubleSlabBlock) {
            if (!(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity be) || be.hasPendingRead()) return;
            var cell = ComponentLookup.resolve(world, pos, state);
            if (cell.isEmpty()) return;
            var halves = cell.get().components();
            boolean positive = halves.getFirst().sourceBlock() == Blocks.ICE;
            boolean negative = halves.getLast().sourceBlock() == Blocks.ICE;
            if (!positive && !negative) return;
            if (positive != negative) {
                result = ComponentMutations.stateAfterRemoval(world, cell.get(), halves.get(positive ? 0 : 1));
                if (result.contains(Properties.WATERLOGGED) && result.getBlock() instanceof Waterloggable fillable
                        && fillable.canFillWithFluid(null, world, pos, result, Fluids.WATER)) {
                    result = result.with(Properties.WATERLOGGED, true);
                }
            }
        }
        // 一度の書き換えで確定し、水はこのセルから通常の流体 tick で流れる。
        if (AquaticComponents.installRemaining(world, pos, result) && !result.getFluidState().isEmpty()) {
            world.scheduleFluidTick(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
        }
    }
}
