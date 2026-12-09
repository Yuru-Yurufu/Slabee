package com.forestotzka.yurufu.slabee.a1;

import com.forestotzka.yurufu.slabee.a1.mixin.ParticleAtlas;
import net.minecraft.client.MinecraftClient;
import net.minecraft.block.Blocks;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

public final class ColumnParticle extends SpriteBillboardParticle {
    private final BlockPos cell;

    private ColumnParticle(ClientWorld world, BlockPos cell, ColumnField.Trace trace) {
        super(world, cell.getX() + trace.x(), cell.getY() + trace.y(), cell.getZ() + trace.z());
        this.cell = cell.toImmutable();
        setSprite(((ParticleAtlas)MinecraftClient.getInstance().particleManager).a1$atlas()
                .getSprite(Identifier.ofVanilla("bubble")));
        velocityY = trace.step();
        scale = 0.035f;
        maxAge = ColumnField.Trace.LIFETIME;
    }

    public static void emit(ClientWorld world, BlockPos pos, ColumnField field, Random random) {
        for (int side = 0; side < 2; side++) {
            var trace = field.sample(side, random);
            if (trace != null) MinecraftClient.getInstance().particleManager.addParticle(new ColumnParticle(world, pos, trace));
        }
    }

    @Override
    public void tick() {
        prevPosY = y;
        if (++age >= maxAge || !world.getBlockState(cell).isOf(Blocks.BUBBLE_COLUMN)) {
            markDead();
            return;
        }
        var field = ColumnField.read(world, cell);
        if (field == null || field.direction(x - cell.getX(), z - cell.getZ()) * velocityY <= 0) markDead();
        else setPos(x, y + velocityY, z);
    }

    @Override
    public ParticleTextureSheet getType() {
        return ParticleTextureSheet.PARTICLE_SHEET_OPAQUE;
    }
}
