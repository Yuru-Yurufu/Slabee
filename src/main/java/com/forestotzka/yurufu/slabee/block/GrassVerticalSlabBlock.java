package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.mojang.serialization.MapCodec;

public class GrassVerticalSlabBlock extends SpreadableVerticalSlabBlock implements GrassVegetation {
    public static final MapCodec<GrassVerticalSlabBlock> CODEC = createCodec(GrassVerticalSlabBlock::new);

    public GrassVerticalSlabBlock(Settings settings) {
        super(settings);
    }

    @Override
    public MapCodec<? extends SpreadableVerticalSlabBlock> getCodec() {
        return CODEC;
    }
}
