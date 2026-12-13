package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FarmlandCrops;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CropBlock.class)
abstract class CropBlockMixin {
    // Seed the per-soil-cell term in vanilla's 3x3 loop. Vanilla still handles full
    // farmland, the neighbor divisor and the same-crop crowding penalty.
    @WrapOperation(method = "getAvailableMoisture", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/BlockView;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/BlockState;"))
    private static BlockState slabSoil(BlockView world, BlockPos pos, Operation<BlockState> original,
                                       @Local(index = 7) LocalFloatRef contribution) {
        BlockState state = original.call(world, pos);
        float weight = FarmlandCrops.moisture(world, pos, state);
        if (weight != 0) contribution.set(weight);
        return state;
    }
}
