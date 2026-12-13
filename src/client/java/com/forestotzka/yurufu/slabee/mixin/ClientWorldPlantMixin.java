package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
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
    @Unique private final Map<BlockPos, Pending> pendingParticles = new HashMap<>();

    // 床を先読みで壊した本人には、上のブロックの破壊イベントが床の消えた後に届く。
    @Inject(method = "setBlockState", at = @At("HEAD"))
    private void rememberPlantHeight(BlockPos pos, BlockState next, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        if (!pendingUpdateManager.hasPendingSequence()) return;
        ClientWorld world = (ClientWorld)(Object)this;
        BlockState prev = world.getBlockState(pos);
        if (prev == next || !LoweredBlocks.mayContainAbove(prev)) return;
        BlockPos owner = pos.up();
        BlockState block = world.getBlockState(owner);
        double drop = LoweredBlocks.drop(world, owner, block);
        while (drop != 0) {
            pendingParticles.put(owner, new Pending(pendingUpdateManager.getSequence(), block, drop));
            if (!LoweredBlocks.mayContainAbove(block)) break;
            boolean snowStack = LoweredBlocks.fullSnow(block);
            owner = owner.up();
            block = world.getBlockState(owner);
            // Every cover above eight layers inherits the offset already found for the stack.
            if (!(snowStack && LoweredBlocks.cover(block))) drop = LoweredBlocks.drop(world, owner, block);
        }
    }

    @Inject(method = "handlePlayerActionResponse", at = @At("RETURN"))
    private void forgetPlantHeight(int sequence, CallbackInfo ci) {
        pendingParticles.values().removeIf(entry -> entry.sequence() <= sequence);
    }

    @Override
    public double slabee$previousDrop(BlockPos pos, BlockState block) {
        var pending = pendingParticles.get(pos);
        return pending != null && pending.block() == block ? pending.drop() : 0;
    }
}
