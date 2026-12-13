package com.forestotzka.yurufu.slabee.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.VineBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(VineBlock.class)
abstract class VineBlockMixin {
    // Vanilla rechecks the upper attachment against the far face of the ceiling.
    @WrapOperation(method = "getPlacementShape", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/VineBlock;shouldConnectTo(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/Direction;)Z"))
    private boolean ceilingContact(BlockView world, BlockPos ceiling, Direction direction, Operation<Boolean> original) {
        var support = world.getBlockState(ceiling);
        if (support.getBlock() instanceof SlabBlock && support.get(SlabBlock.TYPE) == SlabType.TOP) return false;
        return original.call(world, ceiling, direction);
    }
}
