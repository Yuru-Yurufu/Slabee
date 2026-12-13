package com.forestotzka.yurufu.slabee.handler;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;

public interface PredictedPlantBreaks {
    record Pending(int sequence, BlockState block, double drop) {}

    double slabee$previousDrop(BlockPos pos, BlockState block);
}
