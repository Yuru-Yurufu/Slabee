package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldAccess;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.gen.feature.TwistingVinesFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TwistingVinesFeature.class)
abstract class TwistingVinesFeatureMixin {
    // A bottom bed can seed the patch, but the feature writes individual columns without checking canPlaceAt.
    @Inject(method = "generateVineColumn", at = @At("HEAD"), cancellable = true)
    private static void requireContact(WorldAccess world, Random random, BlockPos.Mutable pos, int height, int minAge,
                                       int maxAge, CallbackInfo ci) {
        if (FireComponents.bottomSlab(world.getBlockState(pos.down()))) ci.cancel();
    }

    @ModifyReturnValue(method = "isNotSuitable", at = @At("RETURN"))
    private static boolean slabBed(boolean unsuitable, WorldAccess world, BlockPos pos) {
        if (!unsuitable || !world.isAir(pos)) return unsuitable;
        var floor = pos.down();
        return !SoilVegetation.exposed(world, floor, world.getBlockState(floor), SoilVegetation::vineSoil);
    }
}
