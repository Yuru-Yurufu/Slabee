package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.LeafDistance;
import net.minecraft.block.Block;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class LeafTickMixin {
    @Inject(method = "tickBlock", at = @At("HEAD"))
    private void tickDoubleLeaves(BlockPos pos, Block key, CallbackInfo ci) {
        if (key != ModBlocks.OAK_LEAF_SLAB) return;
        var world = (ServerWorld)(Object)this;
        if (SlabeeUtils.isDoubleSlab(world.getBlockState(pos))) LeafDistance.update(world, pos);
    }
}
