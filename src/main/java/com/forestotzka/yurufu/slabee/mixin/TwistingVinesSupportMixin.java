package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractPlantPartBlock.class)
abstract class TwistingVinesSupportMixin {
    @ModifyReturnValue(method = "canPlaceAt", at = @At("RETURN"))
    private boolean vineSoil(boolean vanilla, BlockState state, WorldView world, BlockPos pos) {
        if (vanilla || !(state.isOf(Blocks.TWISTING_VINES) || state.isOf(Blocks.TWISTING_VINES_PLANT))) return vanilla;
        var floor = pos.down();
        var bed = world.getBlockState(floor);
        return !FireComponents.bottomSlab(bed) && SoilVegetation.exposed(world, floor, bed, SoilVegetation::vineSoil);
    }
}
