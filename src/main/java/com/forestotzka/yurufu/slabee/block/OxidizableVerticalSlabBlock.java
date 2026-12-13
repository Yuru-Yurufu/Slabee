package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.CopperOxidation;
import com.mojang.serialization.MapCodec;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public class OxidizableVerticalSlabBlock extends VerticalSlabBlock {
    public static final MapCodec<OxidizableVerticalSlabBlock> CODEC = createCodec(OxidizableVerticalSlabBlock::new);

    public OxidizableVerticalSlabBlock(Settings settings) {
        super(settings.ticksRandomly());
    }

    @Override
    public MapCodec<OxidizableVerticalSlabBlock> getCodec() {
        return CODEC;
    }

    @Override
    protected boolean hasRandomTicks(BlockState state) {
        return !state.get(IS_DOUBLE);
    }

    @Override
    protected void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        CopperOxidation.tick(world, pos, random);
    }
}
