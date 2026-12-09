package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.IceMelting;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.block.SlabBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class IceSlabBlock extends SlabBlock {
    public static final MapCodec<IceSlabBlock> CODEC = createCodec(IceSlabBlock::new);

    public IceSlabBlock(Settings settings) {
        super(settings.nonOpaque().ticksRandomly());
    }

    @Override
    public MapCodec<IceSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        IceMelting.tick(world, pos, state);
    }
}
