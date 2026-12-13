package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.block.SoulFireBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoulFireBlock.class)
abstract class SoulFireBlockMixin {
    @WrapOperation(method = "canPlaceAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/SoulFireBlock;isSoulBase(Lnet/minecraft/block/BlockState;)Z"))
    private boolean soulContact(BlockState floor, Operation<Boolean> original, BlockState fire, WorldView world, BlockPos pos) {
        return original.call(floor) || FireComponents.soulBase(world, pos, floor);
    }
}
