package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.FarmlandCrops;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockCollisionSpliterator;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockCollisionSpliterator.class)
abstract class LoweredCollisionMixin {
    @Shadow @Final private Box box;
    @Shadow @Final private BlockPos.Mutable pos;

    // The existing iterator already visits a one-block margin. Include overhanging owners
    // there, then let its normal intersection test discard shapes outside the query box.
    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;exceedsCube()Z"))
    private boolean includeOverhang(BlockState state, Operation<Boolean> original, @Local BlockView chunk) {
        if (original.call(state)) return true;
        if (pos.getY() < box.maxY) return false;
        return LoweredBlocks.cover(state) || (state.isOf(Blocks.PITCHER_CROP) && FarmlandCrops.lowered(chunk, pos, state));
    }

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;getCollisionShape(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/ShapeContext;)Lnet/minecraft/util/shape/VoxelShape;"))
    private VoxelShape coverAtSurface(BlockState state, BlockView world, BlockPos pos, ShapeContext context,
                                      Operation<VoxelShape> original) {
        var shape = original.call(state, world, pos, context);
        return LoweredBlocks.collision(world, pos, state, shape);
    }
}
