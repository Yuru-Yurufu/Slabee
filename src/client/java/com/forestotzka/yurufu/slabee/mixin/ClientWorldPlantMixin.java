package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import com.forestotzka.yurufu.slabee.handler.PredictedPlantBreaks;
import net.minecraft.block.BlockState;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.Map;

@Mixin(ClientWorld.class)
abstract class ClientWorldPlantMixin implements PredictedPlantBreaks {
    @Shadow @Final private PendingUpdateManager pendingUpdateManager;
    @Unique private final Map<BlockPos, Pending> pendingPlantParticles = new HashMap<>();

    // 床を先読みで壊した本人には、花の破壊イベントが床の消えた後に届く。
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void rememberPlantHeight(BlockPos pos, BlockState next, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        if (!pendingUpdateManager.hasPendingSequence()) return;
        ClientWorld world = (ClientWorld)(Object)this;
        BlockState prev = world.getBlockState(pos);
        if (prev == next || !LoweredPlants.mayContainPlantAbove(prev)) return;
        BlockPos owner = pos.up();
        BlockState plant = world.getBlockState(owner);
        if (!LoweredPlants.lowered(world, owner, plant)) return;
        int sequence = pendingUpdateManager.getSequence();
        pendingPlantParticles.put(owner, new Pending(sequence, plant));
        if (LoweredPlants.mayContainPlantAbove(plant)) {
            BlockPos upper = owner.up();
            BlockState crown = world.getBlockState(upper);
            if (LoweredPlants.lowered(world, upper, crown)) pendingPlantParticles.put(upper, new Pending(sequence, crown));
        }
    }

    @Inject(method = "handlePlayerActionResponse", at = @At("RETURN"))
    private void forgetPlantHeight(int sequence, CallbackInfo ci) {
        pendingPlantParticles.values().removeIf(entry -> entry.sequence() <= sequence);
    }

    @Override
    public boolean slabee$wasLowered(BlockPos pos, BlockState plant) {
        var pending = pendingPlantParticles.get(pos);
        return pending != null && pending.plant() == plant;
    }
}
