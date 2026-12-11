package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.IceMelting;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class IceVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<IceVerticalSlabBlock> CODEC = createCodec(IceVerticalSlabBlock::new);

    public IceVerticalSlabBlock(Settings settings) {
        super(settings.nonOpaque().ticksRandomly());
    }

    @Override
    public MapCodec<IceVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        IceMelting.tick(world, pos, state);
    }
}
