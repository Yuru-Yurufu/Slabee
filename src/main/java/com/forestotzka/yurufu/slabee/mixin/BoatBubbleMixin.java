package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.BubbleBoat;
import net.minecraft.entity.vehicle.BoatEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BoatEntity.class)
abstract class BoatBubbleMixin implements BubbleBoat {
    @Unique private double slabee$bubbleStrength = 1;
    @Shadow public abstract void onBubbleColumnSurfaceCollision(boolean drag);

    @Override
    public void slabee$surface(double strength) {
        onBubbleColumnSurfaceCollision(strength < 0);
        slabee$bubbleStrength = Math.abs(strength);
    }

    @Inject(method = "onBubbleColumnSurfaceCollision", at = @At("HEAD"))
    private void vanillaContact(boolean drag, CallbackInfo ci) {
        slabee$bubbleStrength = 1;
    }

    // 揺れ、60 tick の待ち、速度同期、降船はバニラに任せ、速度定数だけを変える。
    @ModifyConstant(method = "handleBubbleColumn", constant = {
            @Constant(doubleValue = -0.7), @Constant(doubleValue = 2.7), @Constant(doubleValue = 0.6)}, require = 3)
    private double scaleLaunch(double impulse) {
        return impulse * slabee$bubbleStrength;
    }
}
