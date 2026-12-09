package com.forestotzka.yurufu.slabee.a1.mixin;

import com.forestotzka.yurufu.slabee.a1.ColumnField;
import com.forestotzka.yurufu.slabee.a1.SurfaceBoat;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BoatEntity.class)
abstract class BoatLaunch implements SurfaceBoat {
    @Shadow private boolean onBubbleColumnSurface;
    @Shadow protected abstract int getBubbleWobbleTicks();
    @Shadow protected abstract void setBubbleWobbleTicks(int ticks);
    @Unique private ColumnField.Weights weights;

    @Override
    public void a1$contact(ColumnField.Weights contact) {
        if (((BoatEntity)(Object)this).getWorld().isClient) return;
        onBubbleColumnSurface = true;
        if (getBubbleWobbleTicks() == 0) setBubbleWobbleTicks(60);
        weights = contact;
    }

    @Inject(method = "onBubbleColumnSurfaceCollision", at = @At("HEAD"))
    private void vanillaContact(boolean drag, CallbackInfo ci) {
        weights = null;
    }

    // 60 tick のカウントとクライアントの揺れはバニラのまま。
    @Inject(method = "handleBubbleColumn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/vehicle/BoatEntity;getVelocity()Lnet/minecraft/util/math/Vec3d;"), cancellable = true)
    private void launch(CallbackInfo ci) {
        if (weights == null) return;
        BoatEntity boat = (BoatEntity)(Object)this;
        Vec3d v = boat.getVelocity();
        double y = weights.boatLaunch(v.y, boat.hasPassenger(PlayerEntity.class::isInstance));
        boat.setVelocity(v.x, y, v.z);
        if (weights.down() > 0 && y < v.y) boat.removeAllPassengers();
        weights = null;
        onBubbleColumnSurface = false;
        ci.cancel();
    }

    @Inject(method = "handleBubbleColumn", at = @At("RETURN"))
    private void clearContact(CallbackInfo ci) {
        weights = null;
    }
}
