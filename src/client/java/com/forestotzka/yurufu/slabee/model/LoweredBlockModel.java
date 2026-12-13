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
        float drop = (float) LoweredBlocks.drop(world, pos, state);
        if (drop != 0) {
            context.pushTransform(quad -> {
                if (LoweredBlocks.cover(state)) quad.cullFace(null);
                for (int i = 0; i < 4; i++) quad.pos(i, quad.x(i), quad.y(i) - drop, quad.z(i));
                return true;
            });
        }
        try {
            wrapped.emitBlockQuads(world, state, pos, random, context);
        } finally {
            if (drop != 0) context.popTransform();
        }
    }
}
