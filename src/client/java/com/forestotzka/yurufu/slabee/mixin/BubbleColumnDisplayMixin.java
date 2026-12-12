package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.BubbleSource;
import com.forestotzka.yurufu.slabee.handler.HalfBubbleParticle;
import net.minecraft.block.BlockState;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BubbleColumnBlock.class)
abstract class BubbleColumnDisplayMixin {
    @Inject(method = "randomDisplayTick", at = @At("HEAD"), cancellable = true)
    private void display(BlockState state, World world, BlockPos pos, Random random, CallbackInfo ci) {
        BubbleSource field = BubbleSource.read(world, pos);
        if (field == null) return;
        ci.cancel();
        HalfBubbleParticle.emit((ClientWorld)world, pos, field, random);
    }
}
