package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FertilizableSoil;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NyliumBlock.class)
abstract class NyliumBlockMixin {
    @ModifyExpressionValue(method = "grow", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ServerWorld;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private BlockState selectedColor(BlockState real, ServerWorld world, Random random, BlockPos pos, BlockState source) {
        return real.getBlock() instanceof FertilizableSoil ? source : real;
    }
}
