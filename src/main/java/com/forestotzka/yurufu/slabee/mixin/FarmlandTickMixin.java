package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.FarmlandComponents;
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
abstract class FarmlandTickMixin {
    @Inject(method = "tickBlock", at = @At("RETURN"))
    private void checkDoubleFarmland(BlockPos pos, Block key, CallbackInfo ci, @Local BlockState scheduledState) {
        if (key == ModBlocks.FARMLAND_SLAB && scheduledState.getBlock() instanceof AbstractDoubleSlabBlock) {
            FarmlandComponents.checkCover((ServerWorld)(Object)this, pos, scheduledState);
        }
    }
}
