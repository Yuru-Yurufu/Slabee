package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.SpreadingSoil;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class SpreadableVerticalSlabBlock extends SnowyVerticalSlabBlock {
    public static final MapCodec<SpreadableVerticalSlabBlock> CODEC = createCodec(SpreadableVerticalSlabBlock::new);

    public SpreadableVerticalSlabBlock(Settings settings) {
        super(settings.ticksRandomly());
    }

    @Override
    public MapCodec<? extends SpreadableVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        SpreadingSoil.tick(world, pos, random);
    }
}
