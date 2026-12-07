package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.gametest.ReplacementProbe;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class ReplacementServerWorldMixin {
    @Inject(method = "updateListeners", at = @At("HEAD"))
    private void onListeners(BlockPos pos, BlockState oldState, BlockState state, int flags, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, pos);
        if (probe != null) probe.observeListener();
    }

    @Inject(method = "updateNeighborsAlways", at = @At("HEAD"))
    private void onNeighbors(BlockPos pos, Block block, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, pos);
        if (probe != null) probe.observeNeighbor();
    }
}
