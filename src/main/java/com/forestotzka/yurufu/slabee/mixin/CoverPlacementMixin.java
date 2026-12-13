package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.CollisionView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CollisionView.class)
interface CoverPlacementMixin {
    @ModifyExpressionValue(method = "canPlace", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;getCollisionShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/ShapeContext;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape coverPlacement(VoxelShape shape, BlockState state, BlockPos pos, ShapeContext context) {
        return LoweredBlocks.collision((CollisionView)this, pos, state, shape);
    }
}
