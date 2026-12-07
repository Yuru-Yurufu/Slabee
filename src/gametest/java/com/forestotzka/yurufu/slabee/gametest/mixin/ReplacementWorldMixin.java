package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.gametest.ReplacementProbe;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(World.class)
abstract class ReplacementWorldMixin {
    @Inject(method = "markDirty", at = @At("HEAD"))
    private void onDirty(BlockPos pos, CallbackInfo ci) {
        var probe = ReplacementProbe.at((World)(Object)this, pos);
        if (probe != null) probe.dirty++;
    }

    @Inject(method = "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void onWrite(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        var probe = ReplacementProbe.at((World)(Object)this, pos);
        if (probe != null) {
            probe.writes++;
            if (probe.rejectWrite) cir.setReturnValue(false);
        }
    }
}
