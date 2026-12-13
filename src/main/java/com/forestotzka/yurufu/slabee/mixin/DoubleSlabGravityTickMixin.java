package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.falling.FallingTransfer;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class DoubleSlabGravityTickMixin {
    @Inject(method = "tickBlock", at = @At("RETURN"))
    private void tickDoubleGravity(BlockPos pos, Block key, CallbackInfo ci, @Local BlockState scheduledState) {
        // Vanilla already compared this state with the key. A Double skips the Single's
        // scheduledTick, even if our transfer now leaves a sand slab at the same position.
        if (key == ModBlocks.SAND_SLAB && scheduledState.getBlock() instanceof AbstractDoubleSlabBlock) {
            FallingTransfer.gravityTick((ServerWorld)(Object)this, pos);
        }
    }
}
