package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FarmlandCrops;
import com.forestotzka.yurufu.slabee.component.GrassVegetation;
import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import com.forestotzka.yurufu.slabee.component.SoilVegetation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.*;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlantBlock.class)
abstract class PlantBlockMixin {
    @WrapOperation(method = "canPlaceAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/PlantBlock;canPlantOnTop(Lnet/minecraft/block/BlockState;Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean cropSupport(PlantBlock plant, BlockState floor, BlockView world, BlockPos below, Operation<Boolean> original) {
        return original.call(plant, floor, world, below)
                || (FarmlandCrops.supportsCrop(floor) && FarmlandCrops.crop(plant.getDefaultState()))
                || (SoilVegetation.patchPlant(plant.getDefaultState()) && SoilVegetation.exposed(world, below, floor,
                    material -> (material == Blocks.MOSS_BLOCK || SoilVegetation.nylium(material))
                        && original.call(plant, material.getDefaultState(), world, below)));
    }

    @Inject(method = "canPlantOnTop", at = @At("RETURN"), cancellable = true)
    private void grassSupport(BlockState floor, BlockView world, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (LoweredPlants.floor(floor)) {
            cir.setReturnValue(LoweredPlants.supported(world, pos.up(), ((Block)(Object)this).getDefaultState()));
            return;
        }
        if (cir.getReturnValueZ()) return;
        Block plant = (Block)(Object)this;
        if ((plant == Blocks.SHORT_GRASS || plant == Blocks.TALL_GRASS || plant.getDefaultState().isIn(BlockTags.FLOWERS))
                && GrassVegetation.onGrass(world, pos, floor)) cir.setReturnValue(true);
    }
}
