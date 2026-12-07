package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.*;
import net.minecraft.block.Block;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class CoralTickMixin {
    @Inject(method = "tickBlock", at = @At("HEAD"))
    private void tickCoralHalves(BlockPos pos, Block key, CallbackInfo ci) {
        if (key != ModBlocks.DEAD_TUBE_CORAL_SLAB && key != ModBlocks.DEAD_TUBE_CORAL_VERTICAL_SLAB) return;
        var world = (ServerWorld)(Object)this;
        var container = key == ModBlocks.DEAD_TUBE_CORAL_SLAB ? ModBlocks.DOUBLE_SLAB_BLOCK : ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK;
        if (world.getBlockState(pos).isOf(container)) ((AbstractDoubleSlabBlock)container).scheduledCoralTick(world, pos);
    }
}
