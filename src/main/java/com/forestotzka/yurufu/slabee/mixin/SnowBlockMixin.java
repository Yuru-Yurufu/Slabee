package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.forestotzka.yurufu.slabee.component.SoilSurface;
import net.minecraft.block.BlockState;
import net.minecraft.block.SnowBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SnowBlock.class)
abstract class SnowBlockMixin {
    @Inject(method = "canPlaceAt", at = @At("HEAD"), cancellable = true)
    private void checkHalfSupport(BlockState state, WorldView world, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        ComponentLookup.resolve(world, pos.down()).ifPresent(floor -> cir.setReturnValue(SoilSurface.supportsSnow(world, floor)));
    }
}
