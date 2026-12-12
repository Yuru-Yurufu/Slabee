package com.forestotzka.yurufu.slabee.handler;

import com.forestotzka.yurufu.slabee.component.BubbleSource;
import com.forestotzka.yurufu.slabee.mixin.ParticleAtlasAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.block.Blocks;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public final class HalfBubbleParticle extends SpriteBillboardParticle {
    private final BlockPos cell;

    private HalfBubbleParticle(ClientWorld world, BlockPos cell, BubbleSource.Trace trace) {
        super(world, cell.getX() + trace.x(), cell.getY() + trace.y(), cell.getZ() + trace.z());
        this.cell = cell.toImmutable();
        setSprite(((ParticleAtlasAccessor)MinecraftClient.getInstance().particleManager).slabee$atlas()
                .getSprite(Identifier.ofVanilla("bubble")));
        velocityY = trace.step();
        scale = 0.035f;
        maxAge = BubbleSource.Trace.LIFETIME;
    }

    public static void emit(ClientWorld world, BlockPos pos, BubbleSource field, Random random) {
        for (int side = 0; side < 2; side++) {
            var trace = field.sample(side, random);
            if (trace != null) MinecraftClient.getInstance().particleManager.addParticle(new HalfBubbleParticle(world, pos, trace));
        }
    }

    @Override
    public void tick() {
        prevPosY = y;
        if (++age >= maxAge || !world.getBlockState(cell).isOf(Blocks.BUBBLE_COLUMN)) {
            markDead();
            return;
        }
        var field = BubbleSource.read(world, cell);
        if (field == null || field.strengthAt(x - cell.getX(), z - cell.getZ()) * BubbleSource.Trace.FULL_STEP != velocityY) markDead();
        else setPos(x, y + velocityY, z);
    }

    @Override
    public ParticleTextureSheet getType() {
        return ParticleTextureSheet.PARTICLE_SHEET_OPAQUE;
    }
}
