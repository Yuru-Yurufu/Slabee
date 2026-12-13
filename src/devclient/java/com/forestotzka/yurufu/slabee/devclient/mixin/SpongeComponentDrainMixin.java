package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.component.AquaticComponents;
import com.forestotzka.yurufu.slabee.devclient.B4Sponge;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AquaticComponents.class)
abstract class SpongeComponentDrainMixin {
    // Count even a second attempt on a cell the first attempt already emptied.
    @Inject(method = "drain", at = @At("HEAD"), remap = false)
    private static void countDrain(ServerWorld world, BlockPos pos, CallbackInfo ci) {
        B4Sponge.drain(pos, false);
    }
}
