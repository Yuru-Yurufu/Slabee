package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.FertilizableSoil;
import com.forestotzka.yurufu.slabee.component.SpreadingSoil;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class SoilVerticalSlabBlock extends VerticalSlabBlock implements FertilizableSoil {
    private static final MapCodec<SoilVerticalSlabBlock> CODEC = createCodec(SoilVerticalSlabBlock::new);
    public SoilVerticalSlabBlock(Settings settings) { super(settings); }
    @Override public MapCodec<? extends VerticalSlabBlock> getCodec() { return CODEC; }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        SpreadingSoil.tick(world, pos, random);
    }
}
