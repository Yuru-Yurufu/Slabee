package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.gametest.falling.*;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FallingBlockEntity.class)
abstract class FallingBlockPayloadMixin implements FallingCarrier {
    @Unique private FallingPayload slabee$payload;
    @Unique private NbtElement slabee$unreadable;
    @Unique private boolean slabee$held;

    @Override
    public void slabee$carry(FallingPayload payload) {
        slabee$payload = payload;
    }

    @Inject(method = "writeCustomDataToNbt", at = @At("TAIL"))
    private void write(NbtCompound nbt, CallbackInfo ci) {
        if (slabee$unreadable != null) nbt.put(FallingPayload.KEY, slabee$unreadable.copy());
        else if (slabee$payload != null) {
            var data = slabee$payload.write();
            if (slabee$held) data.putBoolean("held", true);
            nbt.put(FallingPayload.KEY, data);
        }
    }

    @Inject(method = "readCustomDataFromNbt", at = @At("TAIL"))
    private void read(NbtCompound nbt, CallbackInfo ci) {
        var entity = (FallingBlockEntity)(Object)this;
        var data = nbt.getCompound(FallingPayload.KEY);
        slabee$payload = FallingPayload.read(data, entity.getBlockState());
        slabee$unreadable = slabee$payload == null && nbt.contains(FallingPayload.KEY) ? nbt.get(FallingPayload.KEY).copy() : null;
        slabee$held = slabee$unreadable != null || (slabee$payload != null && data.getBoolean("held"));
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hold(CallbackInfo ci) {
        if (slabee$held) ci.cancel();
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/FallingBlockEntity;getBlockPos()Lnet/minecraft/util/math/BlockPos;"), cancellable = true)
    private void land(CallbackInfo ci) {
        var entity = (FallingBlockEntity)(Object)this;
        if (slabee$payload == null || !(entity.getWorld() instanceof ServerWorld world)) return;
        if (!entity.isAlive()) { ci.cancel(); return; }
        switch (FallingTransfer.afterMove(world, entity, slabee$payload)) {
            case FLYING -> { return; }
            case PLACED -> entity.discard();
            case HOLD -> {
                // Evidence escrow only. Release behavior for void/obstructions needs owner review.
                slabee$held = true;
                entity.setVelocity(Vec3d.ZERO);
            }
        }
        ci.cancel();
    }
}
