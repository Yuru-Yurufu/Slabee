package com.forestotzka.yurufu.slabee.block;

import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.mojang.serialization.MapCodec;

public class GrassSlabBlock extends SpreadableSlabBlock implements GrassVegetation {
    public static final MapCodec<GrassSlabBlock> CODEC = createCodec(GrassSlabBlock::new);

    @Override
    public MapCodec<? extends SpreadableSlabBlock> getCodec() {
        return CODEC;
    }

    public GrassSlabBlock(Settings settings) {
        super(settings);
    }
}
