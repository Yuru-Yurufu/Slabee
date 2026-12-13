package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.*;
import net.minecraft.util.math.*;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HangingRootsBlock.class)
abstract class HangingRootsMixin {
    @WrapOperation(method = "canPlaceAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;isSideSolidFullSquare(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Direction;)Z"))
    private boolean rootedSupport(BlockState state, BlockView world, BlockPos pos, Direction side, Operation<Boolean> original) {
        return original.call(state, world, pos, side) || ComponentLookup.resolve(world, pos, state).stream()
                .flatMap(cell -> cell.components().stream()).anyMatch(ref -> ref.sourceBlock() == Blocks.ROOTED_DIRT && ref.reachesCellFace(side));
    }
}
