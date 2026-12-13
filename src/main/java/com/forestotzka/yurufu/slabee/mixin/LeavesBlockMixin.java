package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.LeafDistance;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.block.LeavesBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LeavesBlock.class)
abstract class LeavesBlockMixin {
    @WrapOperation(method = "updateDistanceFromLogs", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/LeavesBlock;getDistanceFromLog(Lnet/minecraft/block/BlockState;)I"))
    private static int fromNeighbor(BlockState neighbor, Operation<Integer> original, BlockState state, WorldAccess world,
                                    BlockPos pos, @Local BlockPos.Mutable adjacent, @Local Direction direction) {
        int distance = LeafDistance.neighborOfVanilla(world, adjacent, neighbor, direction.getOpposite(), state.get(LeavesBlock.DISTANCE));
        return distance < 0 ? original.call(neighbor) : distance;
    }

    @WrapOperation(method = "getStateForNeighborUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/LeavesBlock;getDistanceFromLog(Lnet/minecraft/block/BlockState;)I"))
    private int changedNeighbor(BlockState neighbor, Operation<Integer> original, BlockState state, Direction dir,
                                BlockState changed, WorldAccess world, BlockPos pos, BlockPos adjacent) {
        int distance = LeafDistance.neighborOfVanilla(world, adjacent, neighbor, dir.getOpposite(), state.get(LeavesBlock.DISTANCE));
        return distance < 0 ? original.call(neighbor) : distance;
    }
}
