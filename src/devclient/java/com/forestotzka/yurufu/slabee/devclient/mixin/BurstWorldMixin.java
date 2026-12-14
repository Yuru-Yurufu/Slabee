package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Burst;
import net.minecraft.block.Block;
import net.minecraft.fluid.Fluid;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class BurstWorldMixin {
    @Inject(method = "tickBlock", at = @At("HEAD"))
    private void block(BlockPos pos, Block key, CallbackInfo ci) {
        B4Burst.tick((ServerWorld)(Object)this, pos, false);
    }
    @Inject(method = "tickFluid", at = @At("HEAD"))
    private void fluid(BlockPos pos, Fluid key, CallbackInfo ci) {
        B4Burst.tick((ServerWorld)(Object)this, pos, true);
    }
}
