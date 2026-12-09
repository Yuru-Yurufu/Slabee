package com.forestotzka.yurufu.slabee.a1.mixin;

import com.forestotzka.yurufu.slabee.a1.ColumnContact;
import net.minecraft.block.BlockState;
import net.minecraft.block.BubbleColumnBlock;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BubbleColumnBlock.class)
abstract class ColumnCollision {
    @Inject(method = "onEntityCollision", at = @At("HEAD"), cancellable = true)
    private void split(BlockState state, World world, BlockPos pos, Entity entity, CallbackInfo ci) {
        if (ColumnContact.apply(world, pos, entity)) ci.cancel();
    }
}
