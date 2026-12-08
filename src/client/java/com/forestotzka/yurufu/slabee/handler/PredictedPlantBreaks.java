package com.forestotzka.yurufu.slabee.handler;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;

public interface PredictedPlantBreaks {
    record Pending(int sequence, BlockState plant) {}

    boolean slabee$wasLowered(BlockPos pos, BlockState plant);
}
