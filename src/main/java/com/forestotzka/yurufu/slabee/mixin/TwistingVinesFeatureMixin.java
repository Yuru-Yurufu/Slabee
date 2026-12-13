package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.gen.feature.TwistingVinesFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TwistingVinesFeature.class)
abstract class TwistingVinesFeatureMixin {
    @ModifyReturnValue(method = "isNotSuitable", at = @At("RETURN"))
    private static boolean slabBed(boolean unsuitable, WorldAccess world, BlockPos pos) {
        if (!unsuitable || !world.isAir(pos)) return unsuitable;
        var floor = pos.down();
        return !SoilVegetation.exposed(world, floor, world.getBlockState(floor), SoilVegetation::vineSoil);
    }
}
