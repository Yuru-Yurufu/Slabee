package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.falling.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FallingBlockEntity.class)
abstract class FallingBlockPayloadMixin implements FallingCarrier {
    @Unique private FallingPayload slabee$payload;
    @Unique private NbtElement slabee$unreadable;
    @Shadow private boolean destroyedOnLanding;

    @Override
    public void slabee$carry(FallingPayload payload) {
        slabee$payload = payload;
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void write(NbtCompound nbt, CallbackInfo ci) {
        if (slabee$unreadable != null) nbt.put(FallingPayload.KEY, slabee$unreadable.copy());
        else if (slabee$payload != null) nbt.put(FallingPayload.KEY, slabee$payload.write());
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void read(NbtCompound nbt, CallbackInfo ci) {
        var entity = (FallingBlockEntity)(Object)this;
        var tag = nbt.get(FallingPayload.KEY);
        slabee$payload = tag instanceof NbtCompound data ? FallingPayload.read(data, entity.getBlockState()) : null;
        slabee$unreadable = tag != null && slabee$payload == null ? tag.copy() : null;
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hold(CallbackInfo ci) {
        if (slabee$unreadable != null) ci.cancel();
    }

    // After 100 ticks vanilla times out at y <= bottomY. A half can still land in that last
    // buildable cell. Let it finish the descent there before afterMove consumes a void fall.
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getBottomY()I"))
    private int slabee$lastLandingCell(int bottomY) {
        return slabee$payload == null ? bottomY : bottomY - 1;
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/FallingBlockEntity;getBlockPos()Lnet/minecraft/util/math/BlockPos;", ordinal = 0), cancellable = true)
    private void land(CallbackInfo ci) {
        var entity = (FallingBlockEntity)(Object)this;
        if (slabee$payload == null || !(entity.getWorld() instanceof ServerWorld world)) return;
        if (!entity.isAlive()) {
            ci.cancel();
            return;
        }
        if (destroyedOnLanding && entity.isOnGround()) return;
        if (FallingTransfer.afterMove(world, entity, slabee$payload)) ci.cancel();
    }
}
