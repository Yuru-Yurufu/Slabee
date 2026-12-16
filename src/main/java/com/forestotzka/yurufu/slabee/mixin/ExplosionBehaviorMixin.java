package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ExplosionBehavior.class)
abstract class ExplosionBehaviorMixin {
    @ModifyExpressionValue(method = "getBlastResistance", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;getBlastResistance()F"))
    private float doubleSlabResistance(float resistance, Explosion explosion, BlockView world, BlockPos pos, BlockState state) {
        return VanillaDoubleSlabs.contains(state) ? ModBlocks.DOUBLE_SLAB_BLOCK.getBlastResistance() : resistance;
    }
}
