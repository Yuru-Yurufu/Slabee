package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.world.gen.feature.NetherForestVegetationFeature;
import net.minecraft.world.gen.feature.util.FeatureContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NetherForestVegetationFeature.class)
abstract class NetherVegetationMixin {
    @ModifyExpressionValue(method = "generate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isIn(Lnet/minecraft/registry/tag/TagKey;)Z"))
    private boolean onNylium(boolean vanilla, FeatureContext<?> context, @Local BlockState soil) {
        return vanilla || SoilVegetation.exposed(context.getWorld(), context.getOrigin().down(), soil, SoilVegetation::nylium);
    }
}
