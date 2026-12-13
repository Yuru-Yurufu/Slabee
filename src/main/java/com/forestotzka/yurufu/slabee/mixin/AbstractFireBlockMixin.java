package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractFireBlock.class)
abstract class AbstractFireBlockMixin {
    @WrapOperation(method = "getState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/SoulFireBlock;isSoulBase(Lnet/minecraft/block/BlockState;)Z"))
    private static boolean soulContact(BlockState floor, Operation<Boolean> original, BlockView world, BlockPos pos) {
        return original.call(floor) || FireComponents.soulBase(world, pos, floor);
    }
}
