package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredPlants;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockView.class)
interface BlockViewMixin {
    @ModifyExpressionValue(method = "method_17743", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/BlockView;raycastBlock(Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/shape/VoxelShape;Lnet/minecraft/block/BlockState;)Lnet/minecraft/util/hit/BlockHitResult;"))
    private BlockHitResult loweredPlantHit(BlockHitResult hit, RaycastContext ray, BlockPos pos, @Local BlockState state) {
        if (state.isAir()) return hit;
        RaycastContextAccessor settings = (RaycastContextAccessor) ray;
        if (settings.slabee$shapeType() != RaycastContext.ShapeType.OUTLINE || settings.slabee$fluid() != RaycastContext.FluidHandling.NONE) return hit;
        return LoweredPlants.raycast((BlockView) this, ray, pos, state, hit);
    }
}
