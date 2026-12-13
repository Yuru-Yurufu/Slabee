package com.forestotzka.yurufu.slabee.model;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;

import java.util.function.Supplier;

public final class LoweredBlockModel extends ForwardingBakedModel {
    public LoweredBlockModel(BakedModel original) {
        this.wrapped = original;
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockRenderView world, BlockState state, BlockPos pos, Supplier<Random> random, RenderContext context) {
        boolean lowered = LoweredBlocks.lowered(world, pos, state);
        if (lowered) {
            context.pushTransform(quad -> {
                for (int i = 0; i < 4; i++) quad.pos(i, quad.x(i), quad.y(i) - (float) LoweredBlocks.DROP, quad.z(i));
                return true;
            });
        }
        try {
            wrapped.emitBlockQuads(world, state, pos, random, context);
        } finally {
            if (lowered) context.popTransform();
        }
    }
}
