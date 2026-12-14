package com.forestotzka.yurufu.slabee.devclient.mixin;

import com.forestotzka.yurufu.slabee.devclient.B4Burst;
import net.minecraft.world.tick.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldTickScheduler.class)
abstract class BurstQueueMixin {
    @Inject(method = "scheduleTick", at = @At("RETURN"))
    private void scheduled(OrderedTick<?> tick, CallbackInfo ci) {
        B4Burst.scheduled(this, tick.pos());
    }
}
