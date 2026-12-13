package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FarmlandCrops;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.block.StemBlock;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(StemBlock.class)
abstract class StemBlockMixin {
    @ModifyExpressionValue(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isIn(Lnet/minecraft/registry/tag/TagKey;)Z"))
    private boolean fruitSoil(boolean vanilla, @Local(argsOnly = true) ServerWorld world,
                              @Local(ordinal = 1) BlockPos fruitPos, @Local(ordinal = 1) BlockState floor) {
        return vanilla || FarmlandCrops.supportsFruit(world, fruitPos.down(), floor);
    }
}
